/*
    Licensed to the Apache Software Foundation (ASF) under one
    or more contributor license agreements.  See the NOTICE file
    distributed with this work for additional information
    regarding copyright ownership.  The ASF licenses this file
    to you under the Apache License, Version 2.0 (the
    "License"); you may not use this file except in compliance
    with the License.  You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing,
    software distributed under the License is distributed on an
    "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
    KIND, either express or implied.  See the License for the
    specific language governing permissions and limitations
    under the License.
 */
package org.apache.wiki.auth.token;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.wiki.api.core.Engine;
import org.apache.wiki.api.core.Session;
import org.apache.wiki.api.exceptions.WikiException;
import org.apache.wiki.api.spi.Wiki;
import org.apache.wiki.auth.AuthenticationManager;
import org.apache.wiki.auth.NoSuchPrincipalException;
import org.apache.wiki.auth.PasswordExpiry;
import org.apache.wiki.auth.UserManager;
import org.apache.wiki.auth.WikiSecurityException;
import org.apache.wiki.auth.user.UserDatabase;
import org.apache.wiki.auth.user.UserProfile;
import org.apache.wiki.util.TextUtil;
import org.apache.wiki.util.TimedCounterList;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

/**
 * Keeps the API tokens in one JSON file in the work directory of the wiki, loaded at start and rewritten on every change. Only the
 * SHA-256 hash of each secret is kept. A token is checked on every use, so a change of the user database takes effect at once, and
 * the session of a token is kept only until the next check fails.
 *
 * @since 3.0.4
 */
public class DefaultApiTokenManager implements ApiTokenManager {

    private static final Logger LOG = LogManager.getLogger( DefaultApiTokenManager.class );

    /** Name of the file in the work directory. */
    static final String FILE_NAME = "apitokens.json";

    private static final int VERSION = 1;
    private static final long DAY_MS = TimeUnit.DAYS.toMillis( 1 );
    /** How often the last use of the tokens is written, which is not on every request. */
    private static final long FLUSH_INTERVAL_MS = TimeUnit.MINUTES.toMillis( 10 );
    /** How long a failed password counts against the owner of the token. */
    private static final long FAILURE_MEMORY_MS = TimeUnit.MINUTES.toMillis( 10 );
    private static final long MAX_FAILURE_DELAY_MS = 20_000L;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final LongSupplier clock;
    private final Map< String, StoredToken > tokens = new HashMap<>();
    private final Map< String, Session > sessions = new ConcurrentHashMap<>();
    /** Revocations in effect that the file does not have yet, by token id, with the login name of the owner. */
    private final Map< String, String > unsaved = new HashMap<>();
    private final TimedCounterList< String > failures = new TimedCounterList<>();
    private Engine engine;
    private boolean enabled;
    private int maxLifetimeDays = DEFAULT_MAX_LIFETIME_DAYS;
    private PasswordExpiry expiry = new PasswordExpiry( new Properties() );
    private Path file;
    private long lastFlush;

    /** Creates the manager that the engine configures. */
    public DefaultApiTokenManager() {
        this( System::currentTimeMillis );
    }

    /**
     * Creates the manager with its own clock, for the tests.
     *
     * @param clock the source of the current time, in milliseconds
     */
    DefaultApiTokenManager( final LongSupplier clock ) {
        this.clock = clock;
    }

    /** {@inheritDoc} */
    @Override
    public void initialize( final Engine engine, final Properties props ) throws WikiException {
        this.engine = engine;
        enabled = TextUtil.getBooleanProperty( props, PROP_ENABLED, false );
        maxLifetimeDays = TextUtil.getIntegerProperty( props, PROP_MAX_LIFETIME_DAYS, DEFAULT_MAX_LIFETIME_DAYS );
        if( maxLifetimeDays < 1 ) {
            throw new WikiException( PROP_MAX_LIFETIME_DAYS + " must be at least 1" );
        }
        expiry = new PasswordExpiry( props );
        if( enabled ) {
            file = new File( engine.getWorkDir(), FILE_NAME ).toPath();
            load();
            lastFlush = clock.getAsLong();
        }
    }

    /** {@inheritDoc} */
    @Override
    public boolean isEnabled() {
        return enabled;
    }

    /** {@inheritDoc} */
    @Override
    public int maxLifetimeDays() {
        return maxLifetimeDays;
    }

    /** {@inheritDoc} */
    @Override
    public IssuedToken issue( final Session owner, final String password, final String label, final ApiToken.Scope scope, final int days )
        throws ApiTokenException {
        if( !enabled ) {
            throw new IllegalStateException( "API tokens are disabled" );
        }
        if( days < 1 || days > maxLifetimeDays ) {
            throw new IllegalArgumentException( "The lifetime must be between 1 and " + maxLifetimeDays + " days" );
        }
        final String loginName = owner.getLoginPrincipal().getName();
        // Outside the lock, so that a delay for one user does not hold up the checks of the others
        delayAfterFailures( loginName );

        final UserDatabase database = engine.getManager( UserManager.class ).getUserDatabase();
        final UserProfile profile;
        try {
            profile = database.findByLoginName( loginName );
        } catch( final NoSuchPrincipalException e ) {
            throw new ApiTokenException( ApiTokenException.Reason.NO_PROFILE, "No profile for " + loginName, e );
        }
        if( !database.validatePassword( loginName, password ) ) {
            failures.add( loginName );
            throw new ApiTokenException( ApiTokenException.Reason.WRONG_PASSWORD, "Wrong password for " + loginName );
        }
        if( profile.isLocked() ) {
            throw new ApiTokenException( ApiTokenException.Reason.LOCKED, "The profile of " + loginName + " is locked" );
        }
        // Read again, because a successful check can hash the stored password again with the current settings
        final String passwordHash;
        try {
            passwordHash = database.findByLoginName( loginName ).getPassword();
        } catch( final NoSuchPrincipalException e ) {
            throw new ApiTokenException( ApiTokenException.Reason.NO_PROFILE, "No profile for " + loginName, e );
        }

        synchronized( this ) {
            final long now = clock.getAsLong();
            purgeExpired( now );
            // A token of an older password never works again, so it does not count against the limit
            tokens.values().removeIf( stored -> {
                final boolean stale = stored.loginName().equals( loginName ) && !issuedWith( stored, passwordHash );
                if( stale ) {
                    sessions.remove( stored.id() );
                }
                return stale;
            } );
            if( live( loginName, now ) >= MAX_LIVE_TOKENS ) {
                throw new ApiTokenException( ApiTokenException.Reason.TOO_MANY, loginName + " has " + MAX_LIVE_TOKENS + " tokens" );
            }
            final String id = ApiTokenFormat.newId();
            final String secret = ApiTokenFormat.newSecret();
            final StoredToken stored = new StoredToken( id, loginName, label, scope.value(), now, now + days * DAY_MS, null,
                                                        ApiTokenFormat.toHex( ApiTokenFormat.hash( secret ) ),
                                                        ApiTokenFormat.toHex( fingerprint( id, passwordHash ) ) );
            tokens.put( id, stored );
            try {
                persist();
            } catch( final IOException e ) {
                tokens.remove( id );
                throw new ApiTokenException( ApiTokenException.Reason.STORAGE, "The tokens could not be saved", e );
            }
            return new IssuedToken( toToken( stored ), ApiTokenFormat.format( id, secret ) );
        }
    }

    /** {@inheritDoc} */
    @Override
    public synchronized List< ApiToken > list( final String loginName ) {
        final String passwordHash;
        try {
            passwordHash = engine.getManager( UserManager.class ).getUserDatabase().findByLoginName( loginName ).getPassword();
        } catch( final NoSuchPrincipalException e ) {
            return List.of();
        }
        final long now = clock.getAsLong();
        return tokens.values().stream()
                     .filter( stored -> stored.loginName().equals( loginName ) && now < stored.expires() && issuedWith( stored, passwordHash ) )
                     .sorted( Comparator.comparingLong( StoredToken::created ).reversed() )
                     .map( DefaultApiTokenManager::toToken )
                     .collect( Collectors.toList() );
    }

    /** {@inheritDoc} */
    @Override
    public synchronized boolean revoke( final String loginName, final String id ) throws ApiTokenException {
        final StoredToken stored = tokens.get( id );
        final boolean retry = stored == null && loginName.equals( unsaved.get( id ) );
        if( !retry && ( stored == null || !stored.loginName().equals( loginName ) ) ) {
            return false;
        }
        // Removed in memory first, so the token stops working even if the file cannot be written
        tokens.remove( id );
        sessions.remove( id );
        unsaved.put( id, loginName );
        try {
            persist();
        } catch( final IOException e ) {
            LOG.error( "The revocation of the API token {} of {} is not saved, and the token works again if the wiki restarts: {}",
                       id, loginName, e.getMessage(), e );
            throw new ApiTokenException( ApiTokenException.Reason.STORAGE, "The tokens could not be saved", e );
        }
        return true;
    }

    /** {@inheritDoc} */
    @Override
    public ApiToken verify( final String rawToken ) {
        final String[] parts = ApiTokenFormat.split( rawToken );
        return parts == null ? null : verify( parts[ 0 ], parts[ 1 ] );
    }

    /** {@inheritDoc} */
    @Override
    public synchronized ApiToken verify( final String id, final String secret ) {
        final StoredToken stored = tokens.get( id );
        if( stored == null ) {
            sessions.remove( id );
            return null;
        }
        final long now = clock.getAsLong();
        // Any failure drops the cached session, so the next request of this token logs in again
        if( secret == null || !MessageDigest.isEqual( ApiTokenFormat.fromHex( stored.secretHash() ), ApiTokenFormat.hash( secret ) )
            || !isCurrent( stored, now ) ) {
            sessions.remove( id );
            return null;
        }
        final StoredToken used = new StoredToken( stored.id(), stored.loginName(), stored.label(), stored.scope(), stored.created(),
                                                  stored.expires(), now, stored.secretHash(), stored.passwordFingerprint() );
        tokens.put( id, used );
        flushIfDue( now );
        return toToken( used );
    }

    /** {@inheritDoc} */
    @Override
    public Session session( final ApiToken token, final String rawToken ) throws WikiSecurityException {
        final Session cached = sessions.get( token.id() );
        if( cached != null ) {
            return cached;
        }
        final Session session = Wiki.session().guest( engine );
        if( !engine.getManager( AuthenticationManager.class ).login( session, rawToken ) ) {
            return null;
        }
        final Session existing = sessions.putIfAbsent( token.id(), session );
        return existing != null ? existing : session;
    }

    /**
     * Tells whether the owner of the token may still use it: the token has not expired, the profile exists and is not locked, its
     * password has not expired, and it is the password the token was issued with. The stored password is compared, so a change is
     * seen also where the date of the change is not recorded, and a date that is only filled in later does not revoke anything. A
     * user database that does not give the stored password is checked on the date of the change instead, in whole seconds because
     * some keep it in seconds, so a change in the same second as the issue revokes the token.
     */
    private boolean isCurrent( final StoredToken stored, final long now ) {
        if( now >= stored.expires() ) {
            return false;
        }
        try {
            final UserProfile profile = engine.getManager( UserManager.class ).getUserDatabase().findByLoginName( stored.loginName() );
            if( profile.isLocked() || expiry.isExpired( profile, new Date( now ) ) ) {
                return false;
            }
            if( profile.getPassword() != null || stored.passwordFingerprint() == null ) {
                return issuedWith( stored, profile.getPassword() );
            }
            final Date changed = profile.getPasswordChanged();
            return changed == null || changed.getTime() / 1000L < stored.created() / 1000L;
        } catch( final NoSuchPrincipalException e ) {
            return false;
        }
    }

    /** Tells whether the token was issued while the owner had this stored password. */
    private static boolean issuedWith( final StoredToken stored, final String passwordHash ) {
        return stored.passwordFingerprint() != null
               && MessageDigest.isEqual( ApiTokenFormat.fromHex( stored.passwordFingerprint() ), fingerprint( stored.id(), passwordHash ) );
    }

    /** Returns the hash of the stored password of the owner, salted with the id of the token so that it differs between tokens. */
    private static byte[] fingerprint( final String id, final String passwordHash ) {
        return ApiTokenFormat.hash( id + ":" + Objects.toString( passwordHash, "" ) );
    }

    /** Counts the tokens of the user that have not expired. Must be called with the lock held. */
    private int live( final String loginName, final long now ) {
        return ( int )tokens.values().stream().filter( stored -> stored.loginName().equals( loginName ) && now < stored.expires() ).count();
    }

    /** Drops the expired tokens and their sessions. Must be called with the lock held. */
    private void purgeExpired( final long now ) {
        tokens.values().removeIf( stored -> {
            final boolean expired = now >= stored.expires();
            if( expired ) {
                sessions.remove( stored.id() );
            }
            return expired;
        } );
    }

    /** Doubles the delay for each failed password of the user in the last few minutes, as the login does. */
    private void delayAfterFailures( final String loginName ) {
        failures.cleanup( FAILURE_MEMORY_MS );
        final int count = failures.count( loginName );
        if( count > 0 ) {
            final long delay = Math.min( 1L << Math.min( count, 20 ), MAX_FAILURE_DELAY_MS );
            try {
                Thread.sleep( delay );
            } catch( final InterruptedException e ) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Writes the last use to the file when the last write is old enough. Must be called with the lock held. */
    private void flushIfDue( final long now ) {
        if( now - lastFlush < FLUSH_INTERVAL_MS ) {
            return;
        }
        lastFlush = now;
        try {
            persist();
        } catch( final IOException e ) {
            LOG.error( "The last use of the API tokens could not be saved: {}", e.getMessage(), e );
        }
    }

    private void load() throws WikiException {
        if( !Files.exists( file ) ) {
            return;
        }
        try {
            final Store store = JSON.readValue( Files.readAllBytes( file ), Store.class );
            if( store.version() != VERSION ) {
                throw new WikiException( "The API tokens of " + file + " have version " + store.version() + ", not " + VERSION );
            }
            for( final StoredToken stored : store.tokens() ) {
                tokens.put( stored.id(), stored );
            }
        } catch( final IOException | JacksonException e ) {
            // Stops the start: an empty store would revoke every token, and the next write would erase the file
            throw new WikiException( "The API tokens of " + file + " cannot be read; fix or remove the file", e );
        }
    }

    /**
     * Writes the tokens to a file in the same directory, and moves it over the old one, so that a reader sees the old file or the new
     * one and never a part of either. Must be called with the lock held.
     */
    private void persist() throws IOException {
        final Path directory = file.toAbsolutePath().getParent();
        final Path temporary = Files.createTempFile( directory, FILE_NAME, ".tmp" );
        try {
            final String json = JSON.writeValueAsString( new Store( VERSION, List.copyOf( tokens.values() ) ) );
            Files.writeString( temporary, json, StandardCharsets.UTF_8 );
            if( temporary.getFileSystem().supportedFileAttributeViews().contains( "posix" ) ) {
                Files.setPosixFilePermissions( temporary, PosixFilePermissions.fromString( "rw-------" ) );
            }
            Files.move( temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING );
            unsaved.clear();
        } catch( final JacksonException e ) {
            throw new IOException( e );
        } finally {
            Files.deleteIfExists( temporary );
        }
    }

    private static ApiToken toToken( final StoredToken stored ) {
        return new ApiToken( stored.id(), stored.loginName(), stored.label(), ApiToken.Scope.of( stored.scope() ),
                             Instant.ofEpochMilli( stored.created() ), Instant.ofEpochMilli( stored.expires() ),
                             stored.lastUsed() == null ? null : Instant.ofEpochMilli( stored.lastUsed() ) );
    }

    /**
     * A token as the file keeps it. The secret is not in it, only its hash.
     *
     * @param id the public id
     * @param loginName the owner
     * @param label the label
     * @param scope the scope, as the REST API names it
     * @param created when the token was issued, in milliseconds
     * @param expires when the token stops working, in milliseconds
     * @param lastUsed when the token last authenticated a request, in milliseconds, or null
     * @param secretHash the SHA-256 hash of the secret, in hex
     * @param passwordFingerprint the hash of the stored password of the owner when the token was issued, with the id, in hex
     */
    record StoredToken( String id, String loginName, String label, String scope, long created, long expires, Long lastUsed,
                        String secretHash, String passwordFingerprint ) {
    }

    /**
     * The file of the tokens.
     *
     * @param version the version of the format
     * @param tokens the tokens
     */
    record Store( int version, List< StoredToken > tokens ) {
    }

}
