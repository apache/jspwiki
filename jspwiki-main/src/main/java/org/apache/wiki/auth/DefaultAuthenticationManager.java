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
package org.apache.wiki.auth;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.wiki.api.core.Engine;
import org.apache.wiki.api.core.Session;
import org.apache.wiki.api.exceptions.WikiException;
import org.apache.wiki.api.spi.Wiki;
import org.apache.wiki.auth.authorize.WebAuthorizer;
import org.apache.wiki.auth.authorize.WebContainerAuthorizer;
import org.apache.wiki.auth.login.AnonymousLoginModule;
import org.apache.wiki.auth.login.ApiTokenLoginModule;
import org.apache.wiki.auth.login.CookieAssertionLoginModule;
import org.apache.wiki.auth.login.CookieAuthenticationLoginModule;
import org.apache.wiki.auth.login.UserDatabaseLoginModule;
import org.apache.wiki.auth.login.WebContainerCallbackHandler;
import org.apache.wiki.auth.login.WebContainerLoginModule;
import org.apache.wiki.auth.login.WikiCallbackHandler;
import org.apache.wiki.event.WikiEventListener;
import org.apache.wiki.event.WikiEventManager;
import org.apache.wiki.event.WikiSecurityEvent;
import org.apache.wiki.i18n.InternationalizationManager;
import org.apache.wiki.util.ClassUtil;
import org.apache.wiki.util.Synchronizer;
import org.apache.wiki.util.TextUtil;
import org.apache.wiki.util.TimedCounterList;

import javax.security.auth.Subject;
import javax.security.auth.callback.CallbackHandler;
import javax.security.auth.login.AccountLockedException;
import javax.security.auth.login.LoginException;
import javax.security.auth.spi.LoginModule;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.security.Principal;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.wiki.WikiContext;
import org.apache.wiki.WikiSession;
import org.apache.wiki.auth.token.ApiTokenFormat;
import org.apache.wiki.auth.user.UserDatabase;
import org.apache.wiki.auth.user.UserProfile;
import java.util.concurrent.locks.ReentrantLock;


/**
 * Default implementation for {@link AuthenticationManager}
 *
 * {@inheritDoc}
 * 
 * @since 2.3
 */
public class DefaultAuthenticationManager implements AuthenticationManager {

    /** How many milliseconds the logins are stored before they're cleaned away. */
    private static final long LASTLOGINS_CLEANUP_TIME = 10 * 60 * 1_000L; // Ten minutes

    private static final long MAX_LOGIN_DELAY = 20 * 1_000L; // 20 seconds

    private static final Logger LOG = LogManager.getLogger( DefaultAuthenticationManager.class );

    /** Empty Map passed to JAAS {@link #doJAASLogin(Class, CallbackHandler, Map)} method. */
    protected static final Map< String, String > EMPTY_MAP = Collections.unmodifiableMap( new HashMap<>() );

    /** Class (of type LoginModule) to use for custom authentication. */
    protected Class< ? extends LoginModule > m_loginModuleClass = UserDatabaseLoginModule.class;

    /** Options passed to {@link LoginModule#initialize(Subject, CallbackHandler, Map, Map)};
     * initialized by {@link #initialize(Engine, Properties)}. */
    protected final Map< String, String > m_loginModuleOptions = new HashMap<>();

    /** The default {@link LoginModule} class name to use for custom authentication. */
    private static final String DEFAULT_LOGIN_MODULE = "org.apache.wiki.auth.login.UserDatabaseLoginModule";

    /** Empty principal set. */
    private static final Set<Principal> NO_PRINCIPALS = new HashSet<>();

    /** Static Boolean for lazily-initializing the "allows assertions" flag */
    private boolean m_allowsCookieAssertions = true;

    private boolean m_throttleLogins = true;

    private PasswordExpiry m_passwordExpiry = new PasswordExpiry( new Properties() );

    /** Static Boolean for lazily-initializing the "allows cookie authentication" flag */
    private boolean m_allowsCookieAuthentication;

    private Engine m_engine;

    /** If true, logs the IP address of the editor */
    private boolean m_storeIPAddress = true;

    /** Keeps a list of the usernames who have attempted a login recently. */
    private final TimedCounterList< String > m_lastLoginAttempts = new TimedCounterList<>();

    /**
     * A lock used to ensure thread safety when accessing shared resources.
     * This lock provides more flexibility and capabilities than the intrinsic locking mechanism,
     * such as the ability to attempt to acquire a lock with a timeout, or to interrupt a thread
     * waiting to acquire a lock.
     *
     * @see java.util.concurrent.locks.ReentrantLock
     */
    private final ReentrantLock lock = new ReentrantLock();

    /**
     * {@inheritDoc}
     */
    @Override
    public void initialize( final Engine engine, final Properties props ) throws WikiException {
        m_engine = engine;
        m_storeIPAddress = TextUtil.getBooleanProperty( props, PROP_STOREIPADDRESS, m_storeIPAddress );

        // Should we allow cookies for assertions? (default: yes)
        m_allowsCookieAssertions = TextUtil.getBooleanProperty( props, PROP_ALLOW_COOKIE_ASSERTIONS,true );

        // Should we allow cookies for authentication? (default: no)
        m_allowsCookieAuthentication = TextUtil.getBooleanProperty( props, PROP_ALLOW_COOKIE_AUTH, false );

        // Should we throttle logins? (default: yes)
        m_throttleLogins = TextUtil.getBooleanProperty( props, PROP_LOGIN_THROTTLING, true );

        // Should passwords expire? (default: no)
        m_passwordExpiry = new PasswordExpiry( props );

        // Look up the LoginModule class
        final String loginModuleClassName = TextUtil.getStringProperty( props, PROP_LOGIN_MODULE, DEFAULT_LOGIN_MODULE );
        try {
            m_loginModuleClass = ClassUtil.findClass( "", loginModuleClassName );
        } catch( final ClassNotFoundException e ) {
            LOG.error( e.getMessage(), e );
            throw new WikiException( "Could not instantiate LoginModule class.", e );
        }

        // Initialize the LoginModule options
        initLoginModuleOptions( props );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isContainerAuthenticated() {
        try {
            final Authorizer authorizer = m_engine.getManager( AuthorizationManager.class ).getAuthorizer();
            if ( authorizer instanceof WebContainerAuthorizer ) {
                 return ( ( WebContainerAuthorizer )authorizer ).isContainerAuthorized();
            }
        } catch ( final WikiException e ) {
            LOG.debug(e.getMessage(), e);
            // It's probably ok to fail silently...
        }
        return false;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean login( final HttpServletRequest request ) throws WikiSecurityException {
        final HttpSession httpSession = request.getSession();
        final Session session = SessionMonitor.getInstance( m_engine ).find( httpSession );
        final AuthenticationManager authenticationMgr = m_engine.getManager( AuthenticationManager.class );
        final AuthorizationManager authorizationMgr = m_engine.getManager( AuthorizationManager.class );
        CallbackHandler handler = null;
        final Map< String, String > options = EMPTY_MAP;

        // If user not authenticated, check if container logged them in, or if there's an authentication cookie
        if ( !session.isAuthenticated() ) {
            // Create a callback handler
            handler = new WebContainerCallbackHandler( m_engine, request );

            // Execute the container login module, then (if that fails) the cookie auth module
            Set< Principal > principals = authenticationMgr.doJAASLogin( WebContainerLoginModule.class, handler, options );
            if (principals.isEmpty() && authenticationMgr.allowsCookieAuthentication() ) {
                principals = authenticationMgr.doJAASLogin( CookieAuthenticationLoginModule.class, handler, options );
            }

            // If the container logged the user in successfully, tell the Session (and add all the Principals)
            if (!principals.isEmpty()) {
                rotateSessionAfterAuthentication( request, session );
                fireEvent( WikiSecurityEvent.LOGIN_AUTHENTICATED, getLoginPrincipal( principals ), session, request );
                for( final Principal principal : principals ) {
                    fireEvent( WikiSecurityEvent.PRINCIPAL_ADD, principal, session, request );
                }

                // Add all appropriate Authorizer roles
                injectAuthorizerRoles( session, authorizationMgr.getAuthorizer(), request );
            }
        }

        // If user still not authenticated, check if assertion cookie was supplied
        if ( !session.isAuthenticated() && authenticationMgr.allowsCookieAssertions() ) {
            // Execute the cookie assertion login module
            final Set< Principal > principals = authenticationMgr.doJAASLogin( CookieAssertionLoginModule.class, handler, options );
            if (!principals.isEmpty()) {
                fireEvent( WikiSecurityEvent.LOGIN_ASSERTED, getLoginPrincipal( principals ), session, request);
            }
        }
        
        if (!session.isAnonymous()) {
            final SessionMonitor monitor = SessionMonitor.getInstance(m_engine);
            List<Session> sessions = monitor.findOtherSessionsByUsername(session.getLoginPrincipal().getName());
            StringBuilder sb = new StringBuilder();
            for (Session s : sessions) {
                if (s.getRemoteAddress() != null && !s.getRemoteAddress().equals(request.getRemoteAddr())) {
                    sb.append(request.getRemoteAddr()).append(",");
                }
            }
            if (sb.length() > 0) {
                sb.append(request.getRemoteAddr());
                LOG.warn("AUDIT - New login for login '" + session.getLoginPrincipal().getName() + "' from " + request.getRemoteAddr()
                        + " however there are already concurrent logins from the following addresses " + sb.toString());
                fireEvent(WikiSecurityEvent.LOGIN_ALERT, session.getLoginPrincipal(), session, request);
            }
        }

        // If user still anonymous, use the remote address
        if( session.isAnonymous() ) {
            final Set< Principal > principals = authenticationMgr.doJAASLogin( AnonymousLoginModule.class, handler, options );
            if(!principals.isEmpty()) {
                fireEvent( WikiSecurityEvent.LOGIN_ANONYMOUS, getLoginPrincipal( principals ), session, request );
                return true;
            }
        } else {
            //attempt to get the user profile
           
            try {
                UserManager mgr = m_engine.getManager(UserManager.class);
                UserProfile profile = mgr.getUserDatabase().findByLoginName(session.getLoginPrincipal().getName());
                if (request.getSession().getAttribute("LOGINTIMESTAMPSET") == null) {
                    request.getSession().setAttribute("LOGINTIMESTAMPSET", true);
                    Long lastLoginAt = (Long) profile.getAttributes().get(UserProfile.ATTR_CURRENT_LOGIN_TIMESTAMP);
                    String oldIp = (String) profile.getAttributes().get(UserProfile.ATTR_CURRENT_LOGIN_IP);
                    if (lastLoginAt != null) {
                        profile.getAttributes().put(UserProfile.ATTR_PREVIOUS_LOGIN_TIMESTAMP, lastLoginAt);
                    }
                    if (oldIp != null) {
                        profile.getAttributes().put(UserProfile.ATTR_PREVIOUS_LOGIN_IP, oldIp);
                    }
                    profile.getAttributes().put(UserProfile.ATTR_CURRENT_LOGIN_IP, request.getRemoteAddr());
                    profile.getAttributes().put(UserProfile.ATTR_CURRENT_LOGIN_TIMESTAMP, System.currentTimeMillis());
                    mgr.setUserProfile(Wiki.context().create(m_engine, request, ""), profile);
                }
            } catch (Exception ex) {
                LOG.debug(ex.getMessage(), ex);
            }
        }
        // If by some unusual turn of events the Anonymous login module doesn't work, login failed!
        return false;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean login( final Session session, final HttpServletRequest request, final String username, final String password ) throws WikiSecurityException {
        if ( session == null ) {
            LOG.error( "No wiki session provided, cannot log in." );
            return false;
        }

        // Protect against brute-force password guessing if configured to do so
        if ( m_throttleLogins ) {
            delayLogin( username );
        }

        final CallbackHandler handler = new WikiCallbackHandler( m_engine, null, username, password );

        // Execute the user's specified login module
        final AtomicReference< LoginException > failure = new AtomicReference<>();
        final Set< Principal > principals = doJAASLogin( m_loginModuleClass, handler, m_loginModuleOptions, failure );
        if(!principals.isEmpty()) {
            if( passwordExpired( session, principals ) ) {
                return false;
            }
            rotateSessionAfterAuthentication( request, session );
            establish( session, principals, request );
            return true;
        }
        // The login module only says that the account is locked to someone who knew the password
        if( failure.get() instanceof AccountLockedException ) {
            LOG.info( "Login denied for {}: the account is locked", username );
            final ResourceBundle rb = m_engine.getManager( InternationalizationManager.class )
                                              .getBundle( InternationalizationManager.CORE_BUNDLE, session.getLocale() );
            session.addMessage( "login", rb.getString( "login.error.accountLocked" ) );
        }
        return false;
    }

    /**
     * {@inheritDoc}
     *
     * Leaves the HTTP session alone, as a token request has none of its own.
     */
    @Override
    public boolean login( final Session session, final String apiToken ) throws WikiSecurityException {
        final String[] parts = ApiTokenFormat.split( apiToken );
        if( session == null || parts == null ) {
            return false;
        }
        final CallbackHandler handler = new WikiCallbackHandler( m_engine, null, parts[ 0 ], parts[ 1 ] );
        final Set< Principal > principals = doJAASLogin( ApiTokenLoginModule.class, handler, EMPTY_MAP );
        if( principals.isEmpty() ) {
            return false;
        }
        establish( session, principals, null );
        return true;
    }

    /**
     * Makes the session authenticated as the principals of a successful login: the login principal, the roles of the authorizer and
     * the principals of the user and its groups follow from the events.
     *
     * @param session the session that logs in
     * @param principals the principals the login module committed
     * @param request the request of the login, or {@code null}
     * @throws WikiSecurityException if the authorizer cannot be obtained
     */
    private void establish( final Session session, final Set< Principal > principals, final HttpServletRequest request )
        throws WikiSecurityException {
        fireEvent( WikiSecurityEvent.LOGIN_AUTHENTICATED, getLoginPrincipal( principals ), session, request );
        for( final Principal principal : principals ) {
            fireEvent( WikiSecurityEvent.PRINCIPAL_ADD, principal, session, request );
        }

        // Add all appropriate Authorizer roles
        injectAuthorizerRoles( session, m_engine.getManager( AuthorizationManager.class ).getAuthorizer(), null );
    }

    /**
     * Tells if the password of a user who has just authenticated with the wiki's user database has expired, and tells the user so. The
     * password of a profile that does not have the date it was changed yet is given it now, so that it expires once it is as old as
     * the limit. Nothing is checked if passwords do not expire, or if the users are not authenticated with the user database.
     *
     * @param session the wiki session of the user
     * @param principals the principals the user authenticated as
     * @return {@code true} if the password has expired
     */
    private boolean passwordExpired( final Session session, final Set< Principal > principals ) {
        if( !m_passwordExpiry.isEnabled() || !UserDatabaseLoginModule.class.isAssignableFrom( m_loginModuleClass ) ) {
            return false;
        }

        final String loginName = getLoginPrincipal( principals ).getName();
        final UserDatabase db = m_engine.getManager( UserManager.class ).getUserDatabase();
        try {
            final UserProfile profile = db.findByLoginName( loginName );
            final Date now = new Date();
            if( profile.getPasswordChanged() == null ) {
                profile.setPasswordChanged( now );
                db.save( profile );
            } else if( m_passwordExpiry.isExpired( profile, now ) ) {
                LOG.info( "Login denied for {}: the password has expired", loginName );
                final ResourceBundle rb = m_engine.getManager( InternationalizationManager.class )
                                                  .getBundle( InternationalizationManager.CORE_BUNDLE, session.getLocale() );
                session.addMessage( "login", rb.getString( "login.error.passwordExpired" ) );
                return true;
            }
        } catch( final NoSuchPrincipalException e ) {
            LOG.debug( "No profile for {} in the user database, so its password cannot expire", loginName, e );
        } catch( final WikiSecurityException e ) {
            LOG.error( "Could not record the date of the password of {}: {}", loginName, e.getMessage(), e );
        }
        return false;
    }

    /**
     * Session-fixation defense: the pre-authentication HTTP session id and anti-CSRF token must not survive the
     * upgrade to an authenticated session. Rotates the servlet session id, re-keys the {@link SessionMonitor} entry
     * so the wiki session attaches to the new id, and regenerates the wiki session's anti-CSRF token so a token
     * observed before login cannot be replayed against the authenticated session.
     *
     * @param request the servlet request, may be <code>null</code> (e.g. embedded use); nothing to rotate then
     * @param session the wiki session being upgraded
     */
    private void rotateSessionAfterAuthentication( final HttpServletRequest request, final Session session ) {
        if( request != null ) {
            final HttpSession httpSession = request.getSession( false );
            if( httpSession != null ) {
                final SessionMonitor monitor = SessionMonitor.getInstance( m_engine );
                monitor.remove( httpSession );
                try {
                    request.changeSessionId();
                } catch( final IllegalStateException e ) {
                    LOG.debug( "Unable to rotate the http session id: {}", e.getMessage() );
                }
                monitor.register( httpSession, session );
            }
        }
        session.regenerateAntiCsrfToken();
        
    }

    /**
     *  This method builds a database of login names that are being attempted, and will try to delay if there are too many requests coming
     *  in for the same username.
     *  <p>
     *  The current algorithm uses 2^loginattempts as the delay in milliseconds, i.e. at 10 login attempts it'll add 1.024 seconds to the login.
     *
     *  @param username The username that is being logged in
     */
    private void delayLogin( final String username ) {
        try {
            m_lastLoginAttempts.cleanup( LASTLOGINS_CLEANUP_TIME );
            final int count = m_lastLoginAttempts.count( username );

            final long delay = Math.min( 1L << count, MAX_LOGIN_DELAY );
            LOG.debug( "Sleeping for " + delay + " ms to allow login." );
            Thread.sleep( delay );

            m_lastLoginAttempts.add( username );
        } catch( final InterruptedException e ) {
            // FALLTHROUGH is fine
            LOG.debug(e.getMessage(), e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void logout( final HttpServletRequest request ) {
        if( request == null ) {
            LOG.error( "No HTTP reqest provided; cannot log out." );
            return;
        }

        final HttpSession session = request.getSession();
        final String sid = ( session == null ) ? "(null)" : session.getId();
        LOG.debug( "Invalidating Session for session ID= {}", sid );
        // Retrieve the associated Session and clear the Principal set
        final Session wikiSession = Wiki.session().find( m_engine, request );
        final Principal originalPrincipal = wikiSession.getLoginPrincipal();
        wikiSession.invalidate();

        // Remove the wikiSession from the WikiSession cache
        Wiki.session().remove( m_engine, request );

        // We need to flush the HTTP session too
        if( session != null ) {
            session.invalidate();
        }

        // Log the event
        fireEvent( WikiSecurityEvent.LOGOUT, originalPrincipal, null, request );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean allowsCookieAssertions() {
        return m_allowsCookieAssertions;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean allowsCookieAuthentication() {
        return m_allowsCookieAuthentication;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Set< Principal > doJAASLogin( final Class< ? extends LoginModule > clazz,
                                         final CallbackHandler handler,
                                         final Map< String, String > options ) throws WikiSecurityException {
        return doJAASLogin( clazz, handler, options, new AtomicReference<>() );
    }

    /**
     * Same as {@link #doJAASLogin(Class, CallbackHandler, Map)}, and tells why the login failed, if it did.
     *
     * @param failure receives the exception thrown by the login module when the login fails
     */
    private Set< Principal > doJAASLogin( final Class< ? extends LoginModule > clazz,
                                          final CallbackHandler handler,
                                          final Map< String, String > options,
                                          final AtomicReference< LoginException > failure ) throws WikiSecurityException {
        // Instantiate the login module
        final LoginModule loginModule;
        try {
            loginModule = ClassUtil.buildInstance( clazz );
        } catch( final ReflectiveOperationException e ) {
            throw new WikiSecurityException( e.getMessage(), e );
        }

        // Initialize the LoginModule
        final Subject subject = new Subject();
        loginModule.initialize( subject, handler, EMPTY_MAP, options );

        // Try to log in:
        boolean loginSucceeded = false;
        boolean commitSucceeded = false;
        try {
            loginSucceeded = loginModule.login();
            if( loginSucceeded ) {
                commitSucceeded = loginModule.commit();
            }
        } catch( final LoginException e ) {
            LOG.debug(e.getMessage(), e);
            failure.set( e );
            // Login or commit failed! No principal for you!
        }

        // If we successfully logged in & committed, return all the principals
        if( loginSucceeded && commitSucceeded ) {
            return subject.getPrincipals();
        }
        return NO_PRINCIPALS;
    }

    // events processing .......................................................

    /**
     * {@inheritDoc}
     */
    @Override
    public void addWikiEventListener( final WikiEventListener listener ) {
        Synchronizer.synchronize(lock, () -> {
            WikiEventManager.addWikiEventListener( this, listener );
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void removeWikiEventListener( final WikiEventListener listener ) {
        Synchronizer.synchronize(lock, () -> {
            WikiEventManager.removeWikiEventListener( this, listener );
        });
    }

    /**
     * Initializes the options Map supplied to the configured LoginModule every time it is invoked. The properties and values extracted from
     * <code>jspwiki.properties</code> are of the form <code>jspwiki.loginModule.options.<var>param</var> = <var>value</var>, where
     * <var>param</var> is the key name, and <var>value</var> is the value.
     *
     * @param props the properties used to initialize JSPWiki
     * @throws IllegalArgumentException if any of the keys are duplicated
     */
    private void initLoginModuleOptions( final Properties props ) {
        for( final Object key : props.keySet() ) {
            final String propName = key.toString();
            if( propName.startsWith( PREFIX_LOGIN_MODULE_OPTIONS ) ) {
                // Extract the option name and value
                final String optionKey = propName.substring( PREFIX_LOGIN_MODULE_OPTIONS.length() ).trim();
                if( !optionKey.isEmpty() ) {
                    final String optionValue = props.getProperty( propName );

                    // Make sure the key is unique before stashing the key/value pair
                    if ( m_loginModuleOptions.containsKey( optionKey ) ) {
                        throw new IllegalArgumentException( "JAAS LoginModule key " + propName + " cannot be specified twice!" );
                    }
                    m_loginModuleOptions.put( optionKey, optionValue );
                }
            }
        }
    }

    /**
     * After successful login, this method is called to inject authorized role Principals into the Session. To determine which roles
     * should be injected, the configured Authorizer is queried for the roles it knows about by calling  {@link Authorizer#getRoles()}.
     * Then, each role returned by the authorizer is tested by calling {@link Authorizer#isUserInRole(Session, Principal)}. If this
     * check fails, and the Authorizer is of type WebAuthorizer, the role is checked again by calling
     * {@link WebAuthorizer#isUserInRole(HttpServletRequest, Principal)}). Any roles that pass the test are injected into the Subject by
     * firing appropriate authentication events.
     *
     * @param session the user's current Session
     * @param authorizer the Engine's configured Authorizer
     * @param request the user's HTTP session, which may be <code>null</code>
     */
    private void injectAuthorizerRoles( final Session session, final Authorizer authorizer, final HttpServletRequest request ) {
        // Test each role the authorizer knows about
        for( final Principal role : authorizer.getRoles() ) {
            // Test the Authorizer
            if( authorizer.isUserInRole( session, role ) ) {
                fireEvent( WikiSecurityEvent.PRINCIPAL_ADD, role, session, request );
                LOG.debug( "Added authorizer role {}.", role.getName() );
            // If web authorizer, test the request.isInRole() method also
            } else if ( request != null && authorizer instanceof WebAuthorizer ) {
                final WebAuthorizer wa = ( WebAuthorizer )authorizer;
                addRoles( request, "jspwiki.role.admin", "Admin",session);
                addRoles( request, "jspwiki.role.authenticated", "Authenticated",session);
                addRoles( request, "jspwiki.role.extraRoles", null,session);
                if ( wa.isUserInRole( request, role ) ) {
                    fireEvent( WikiSecurityEvent.PRINCIPAL_ADD, role, session, request );
                    LOG.debug( "Added container role {}.",role.getName() );
                }
            }
        }
    }
    
    private void addRoles(HttpServletRequest request, String configProp, String jspWikiRole, Session session) {
        if (m_engine.getWikiProperties().containsKey(configProp)) {
            String roles = m_engine.getWikiProperties().getProperty(configProp);
            if (roles != null) {
                String[] parts = roles.split("\\,");
                for (String s : parts) {
                    if (request.isUserInRole(s)) {
                        WikiPrincipal wikiPrincipal = new WikiPrincipal(s);
                        fireEvent( WikiSecurityEvent.PRINCIPAL_ADD, wikiPrincipal, session );
                        if (jspWikiRole != null) {
                            WikiPrincipal wikiPrincipal1 = new WikiPrincipal(jspWikiRole);
                            fireEvent( WikiSecurityEvent.PRINCIPAL_ADD, wikiPrincipal1, session );
                        }
                    }
                }
            }

        }
    }

}
