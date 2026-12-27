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
package org.apache.wiki.rest;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.lucene.queryparser.classic.ParseException;
import org.apache.wiki.WikiSession;
import org.apache.wiki.api.core.Attachment;
import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.ContextEnum;
import org.apache.wiki.api.core.Engine;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.api.core.Session;
import org.apache.wiki.api.exceptions.FilterException;
import org.apache.wiki.api.exceptions.ProviderException;
import org.apache.wiki.api.exceptions.WikiException;
import org.apache.wiki.api.plugin.Plugin;
import org.apache.wiki.api.providers.WikiProvider;
import org.apache.wiki.api.search.SearchResult;
import org.apache.wiki.api.spi.Wiki;
import org.apache.wiki.auth.AuthenticationManager;
import org.apache.wiki.auth.AuthorizationManager;
import org.apache.wiki.auth.WikiSecurityException;
import org.apache.wiki.attachment.AttachmentManager;
import org.apache.wiki.attachment.AttachmentServlet;
import org.apache.wiki.auth.login.CookieAssertionLoginModule;
import org.apache.wiki.auth.login.CookieAuthenticationLoginModule;
import org.apache.wiki.auth.token.ApiToken;
import org.apache.wiki.auth.token.ApiTokenException;
import org.apache.wiki.auth.token.ApiTokenManager;
import org.apache.wiki.auth.permissions.PagePermission;
import org.apache.wiki.auth.permissions.PermissionFactory;
import org.apache.wiki.auth.permissions.WikiPermission;
import org.apache.wiki.diff.DifferenceManager;
import org.apache.wiki.http.filter.CsrfProtectionFilter;
import org.apache.wiki.pages.PageManager;
import org.apache.wiki.parser.MarkupParser;
import org.apache.wiki.plugin.PluginManager;
import org.apache.wiki.references.ReferenceManager;
import org.apache.wiki.render.RenderingManager;
import org.apache.wiki.search.SearchManager;
import org.apache.wiki.ui.CommandResolver;
import org.apache.wiki.ui.PageCommand;
import org.apache.wiki.util.TextUtil;
import org.apache.wiki.workflow.DecisionRequiredException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.Principal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Version 1 of the REST API of the wiki, described by {@code openapi.yaml} in this package. It answers with JSON, also when it fails.
 * A caller that is not allowed to read gets 401 if it is anonymous and 403 if it is logged in.
 *
 * @since 3.0.1
 */
public class ApiV1Servlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = LogManager.getLogger( ApiV1Servlet.class );
    /** Leaves out the fields without a value, as the page that has no author. */
    private static final JsonMapper JSON = JsonMapper.builder()
        .changeDefaultPropertyInclusion( value -> value.withValueInclusion( JsonInclude.Include.NON_NULL ) )
        .build();

    /** Number of entries returned when the request does not say how many it wants. */
    static final int DEFAULT_MAX = 20;

    /** Largest body of a request that is not a page, in bytes. */
    private static final int MAX_SMALL_BODY = 64 * 1024;
    /** Largest body of a save, in bytes. */
    private static final int MAX_BODY = 2 * 1024 * 1024;
    private static final int MAX_CHANGE_NOTE = 200;
    private static final Set< String > CHANGE_FIELDS = Set.of( "text", "baseVersion", "changeNote" );

    private static final String PAGES = "/pages/";
    private static final String HISTORY = "/history";
    private static final String ATTACHMENTS = "/attachments";
    private static final String REFERENCES = "/references";
    private static final String HTML = "/html";
    private static final String DIFF = "/diff";
    private static final String TOKENS = "/tokens";
    private static final String AUTHORIZATION = "Authorization";
    /** An Authorization header of the bearer scheme. Another scheme, such as the Basic of the container, is not for this servlet. */
    private static final Pattern BEARER = Pattern.compile( "(?i)bearer(?:\\s+(.*))?" );
    private static final Pattern TOKEN_ID = Pattern.compile( "[0-9a-f]{16}" );
    private static final Set< String > TOKEN_FIELDS = Set.of( "label", "password", "scope", "expiresInDays" );
    private static final int MAX_LABEL = 100;
    /** Lifetime of a token that does not say how long it lasts, in days. */
    private static final int DEFAULT_TOKEN_DAYS = 90;

    private transient Engine engine;

    /** {@inheritDoc} */
    @Override
    public void init( final ServletConfig config ) throws ServletException {
        super.init( config );
        engine = Wiki.engine().find( config );
    }

    /**
     * Authenticates a request that carries an API token before it is served. A request with a token that is not valid is refused, and
     * is never served as the anonymous caller. While the tokens are disabled the Authorization header is not read, as it then belongs
     * to the container or to a proxy in front of it.
     */
    @Override
    protected void service( final HttpServletRequest req, final HttpServletResponse resp ) throws ServletException, IOException {
        final String raw = engine.getManager( ApiTokenManager.class ).isEnabled() ? bearerToken( req ) : null;
        if( raw != null && !authenticateByToken( req, resp, raw ) ) {
            return;
        }
        super.service( req, resp );
    }

    /**
     * Resolves the token of the request to its owner and binds the session of the owner to the request. Answers 401 or 403, and returns
     * false, when the token does not authenticate the request.
     */
    private boolean authenticateByToken( final HttpServletRequest req, final HttpServletResponse resp, final String raw ) throws IOException {
        final ApiTokenManager tokens = engine.getManager( ApiTokenManager.class );
        final ApiToken token = tokens.verify( raw );
        if( token == null ) {
            resp.setHeader( "WWW-Authenticate", "Bearer error=\"invalid_token\"" );
            error( resp, HttpServletResponse.SC_UNAUTHORIZED, "The API token is not valid." );
            return false;
        }
        if( token.scope() == ApiToken.Scope.READ && !"GET".equals( req.getMethod() ) && !"HEAD".equals( req.getMethod() ) ) {
            error( resp, HttpServletResponse.SC_FORBIDDEN, "The token has the read scope, so it cannot change anything." );
            return false;
        }
        try {
            final Session session = tokens.session( token, raw );
            if( session == null ) {
                resp.setHeader( "WWW-Authenticate", "Bearer error=\"invalid_token\"" );
                error( resp, HttpServletResponse.SC_UNAUTHORIZED, "The API token is not valid." );
                return false;
            }
            WikiSession.bind( req, session );
            return true;
        } catch( final WikiSecurityException e ) {
            LOG.error( "The login with an API token of the REST API failed", e );
            error( resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "The login failed." );
            return false;
        }
    }

    /**
     * Returns the token of the Authorization header, empty when the header is of the bearer scheme without a token, and null when there
     * is no such header or it is of another scheme.
     */
    private static String bearerToken( final HttpServletRequest req ) {
        final Matcher matcher = BEARER.matcher( Objects.toString( req.getHeader( AUTHORIZATION ), "" ).trim() );
        return matcher.matches() ? Objects.toString( matcher.group( 1 ), "" ).trim() : null;
    }

    /** {@inheritDoc} */
    @Override
    protected void doGet( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        final String path = req.getPathInfo();
        if( "/search".equals( path ) ) {
            search( req, resp );
        } else if( "/search/suggestions".equals( path ) ) {
            suggestions( req, resp );
        } else if( "/plugins".equals( path ) ) {
            plugins( req, resp );
        } else if( "/pages".equals( path ) ) {
            list( req, resp );
        } else if( path != null && path.startsWith( PAGES ) ) {
            pages( req, resp, path.substring( PAGES.length() ) );
        } else if( "/session".equals( path ) ) {
            json( resp, HttpServletResponse.SC_OK, new SessionInfo( Wiki.session().find( engine, req ) ) );
        } else if( TOKENS.equals( path ) ) {
            listTokens( req, resp );
        } else {
            error( resp, HttpServletResponse.SC_NOT_FOUND, "No such resource." );
        }
    }

    /** {@inheritDoc} */
    @Override
    protected void doPost( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        final String path = req.getPathInfo();
        if( "/login".equals( path ) ) {
            login( req, resp );
        } else if( "/logout".equals( path ) ) {
            logout( req, resp );
        } else if( TOKENS.equals( path ) ) {
            createToken( req, resp );
        } else {
            error( resp, HttpServletResponse.SC_NOT_FOUND, "No such resource." );
        }
    }

    /** {@inheritDoc} */
    @Override
    protected void doDelete( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        final String path = req.getPathInfo();
        final String id = path != null && path.startsWith( TOKENS + "/" ) ? path.substring( TOKENS.length() + 1 ) : "";
        if( TOKEN_ID.matcher( id ).matches() ) {
            revokeToken( req, resp, id );
        } else {
            error( resp, HttpServletResponse.SC_NOT_FOUND, "No such resource." );
        }
    }

    /** {@inheritDoc} */
    @Override
    protected void doPut( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        final String path = req.getPathInfo();
        if( path != null && path.startsWith( PAGES ) ) {
            save( req, resp, path.substring( PAGES.length() ) );
        } else {
            error( resp, HttpServletResponse.SC_NOT_FOUND, "No such resource." );
        }
    }

    /**
     * Creates the page or saves a new version of it, as Edit.jsp does. The base version of the body says which version the change
     * is made on, and a change on another version is a conflict.
     */
    private void save( final HttpServletRequest req, final HttpServletResponse resp, final String name ) throws IOException {
        if( name.isEmpty() ) {
            error( resp, HttpServletResponse.SC_NOT_FOUND, "No such resource." );
            return;
        }
        if( !plausible( name ) ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The name of the page is not valid." );
            return;
        }
        final Session session = Wiki.session().find( engine, req );
        if( !csrf( req, resp, session ) ) {
            return;
        }
        // The API takes no anonymous writes whatever the policy grants, so this check only narrows what the policy allows
        if( !session.isAuthenticated() ) {
            error( resp, HttpServletResponse.SC_UNAUTHORIZED, "Authentication is required." );
            return;
        }
        if( !isJson( req ) ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The content type must be application/json." );
            return;
        }
        final Change change = change( req, resp );
        if( change == null ) {
            return;
        }

        try {
            final PageManager pages = engine.getManager( PageManager.class );
            final Page current = pages.getPageInfo( name, WikiProvider.LATEST_VERSION );
            final int currentVersion = current == null ? 0 : number( current.getVersion() );
            final Page target = current != null ? current : Wiki.contents().page( engine, name );
            final Context context = Wiki.context().create( engine, req, PageCommand.EDIT.targetedCommand( target ) );
            if( !engine.getManager( AuthorizationManager.class ).hasAccess( context, resp, false ) ) {
                error( resp, HttpServletResponse.SC_FORBIDDEN, "The permission to edit is missing." );
                return;
            }
            if( change.baseVersion() != currentVersion ) {
                error( resp, HttpServletResponse.SC_CONFLICT, "The current version of the page is " + currentVersion + "." );
                return;
            }
            if( currentVersion == 0 && !creatable( resp, session, name, change.text() ) ) {
                return;
            }

            final Page modified = ( Page )context.getPage().clone();
            modified.setAuthor( session.getUserPrincipal().getName() );
            if( StringUtils.isNotBlank( change.changeNote() ) ) {
                modified.setAttribute( Page.CHANGENOTE, TextUtil.replaceEntities( change.changeNote() ) );
            } else {
                modified.removeAttribute( Page.CHANGENOTE );
            }
            context.setPage( modified );
            pages.saveText( context, change.text() );

            final Page saved = pages.getPageInfo( name, WikiProvider.LATEST_VERSION );
            if( saved == null ) {
                error( resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "The page could not be read after the save." );
                return;
            }
            final String text = pages.getPageText( name, saved.getVersion() );
            if( currentVersion == 0 ) {
                resp.setHeader( "Location", req.getRequestURL().toString() );
                json( resp, HttpServletResponse.SC_CREATED, new PageContent( saved, text ) );
            } else {
                json( resp, HttpServletResponse.SC_OK, new PageContent( saved, text ) );
            }
        } catch( final DecisionRequiredException e ) {
            json( resp, HttpServletResponse.SC_ACCEPTED, new Pending( HttpServletResponse.SC_ACCEPTED,
                  "The change waits for the approval of the workflow of the wiki and is not visible yet." ) );
        } catch( final FilterException e ) {
            // The message of a filter can say what it found, so it stays in the log
            LOG.info( "A page filter rejected the save of the page {} of the REST API: {}", name, e.getMessage() );
            error( resp, 422, "A page filter of the wiki rejected the change." );
        } catch( final WikiException e ) {
            LOG.error( "The save of the page {} of the REST API failed", name, e );
            error( resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "The page could not be saved." );
        }
    }

    /**
     * Checks what only a new page needs: a clean name that is not a special page, the permission to create pages, and text when the
     * wiki does not allow empty pages. Answers the failure and returns false when a check fails.
     */
    private boolean creatable( final HttpServletResponse resp, final Session session, final String name,
                               final String text ) throws IOException {
        if( !MarkupParser.cleanLink( name ).equals( name ) ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The name of the page is not valid." );
            return false;
        }
        if( engine.getManager( CommandResolver.class ).getSpecialPageReference( name ) != null ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The name is the name of a special page." );
            return false;
        }
        if( !engine.getManager( AuthorizationManager.class ).checkPermission( session,
                new WikiPermission( engine.getApplicationName(), WikiPermission.CREATE_PAGES_ACTION ) ) ) {
            error( resp, HttpServletResponse.SC_FORBIDDEN, "The permission to create pages is missing." );
            return false;
        }
        // PageManager.saveText answers an empty new page with nothing, which would look like a success here
        final boolean allowEmpty = TextUtil.getBooleanProperty( engine.getWikiProperties(), Engine.PROP_ALLOW_CREATION_OF_EMPTY_PAGES, false );
        if( !allowEmpty && text.trim().isEmpty() ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The text of a new page must not be empty." );
            return false;
        }
        return true;
    }

    /** Logs in with the user name and password of the body, as Login.jsp does. The session cookie changes with the answer. */
    private void login( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        final Session session = Wiki.session().find( engine, req );
        if( !csrf( req, resp, session ) ) {
            return;
        }
        if( !isJson( req ) ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The content type must be application/json." );
            return;
        }
        final AuthenticationManager authentication = engine.getManager( AuthenticationManager.class );
        if( authentication.isContainerAuthenticated() ) {
            error( resp, HttpServletResponse.SC_CONFLICT, "The container authenticates the caller, so there is no login to do." );
            return;
        }
        if( session.isAuthenticated() ) {
            error( resp, HttpServletResponse.SC_CONFLICT, "The caller is already logged in." );
            return;
        }
        if( !engine.getManager( AuthorizationManager.class ).checkPermission( session,
                new WikiPermission( engine.getApplicationName(), WikiPermission.LOGIN_ACTION ) ) ) {
            error( resp, HttpServletResponse.SC_FORBIDDEN, "The permission to log in is missing." );
            return;
        }
        final byte[] bytes = bytes( req, resp, MAX_SMALL_BODY );
        if( bytes == null ) {
            return;
        }
        final JsonNode body = body( bytes );
        final String username = text( body, "username" );
        final String password = text( body, "password" );
        if( username == null || password == null ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The body must have the non-empty strings username and password." );
            return;
        }

        try {
            if( authentication.login( session, req, username, password ) ) {
                LOG.info( "Successfully authenticated user {} (custom auth)", username );
                json( resp, HttpServletResponse.SC_OK, new SessionInfo( session ) );
                return;
            }
            LOG.info( "Failed to authenticate user {}", username );
            // The login says why it failed when the password was right, for instance that it has expired
            final String[] messages = session.getMessages( "login" );
            if( messages.length > 0 ) {
                session.clearMessages( "login" );
                error( resp, HttpServletResponse.SC_UNAUTHORIZED, String.join( " ", messages ) );
            } else {
                error( resp, HttpServletResponse.SC_UNAUTHORIZED, "The user name or the password is not valid." );
            }
        } catch( final WikiSecurityException e ) {
            LOG.error( "The login of the REST API failed", e );
            error( resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "The login failed." );
        }
    }

    /** Ends the session of the caller, as Logout.jsp does. */
    private void logout( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        // A token has no session to end: AuthenticationManager.logout would end the HTTP session, which a token does not have
        if( WikiSession.isBound( req ) ) {
            error( resp, HttpServletResponse.SC_CONFLICT, "An API token is not a session. Revoke it with DELETE /tokens/{id}." );
            return;
        }
        if( !csrf( req, resp, Wiki.session().find( engine, req ) ) ) {
            return;
        }
        engine.getManager( AuthenticationManager.class ).logout( req );
        CookieAssertionLoginModule.clearUserCookie( resp );
        CookieAuthenticationLoginModule.clearLoginCookie( engine, req, resp );
        resp.setStatus( HttpServletResponse.SC_NO_CONTENT );
    }

    /**
     * Returns true if the header carries the anti-CSRF token of the session. Otherwise answers 403 and returns false. The token
     * comes in a header because a JSON body cannot carry the form parameter that CsrfProtectionFilter reads.
     */
    private static boolean csrf( final HttpServletRequest req, final HttpServletResponse resp, final Session session ) throws IOException {
        // A bearer token is sent by the code of the client and never attached by the browser, so no cross-site request carries it
        if( WikiSession.isBound( req ) ) {
            return true;
        }
        final String token = req.getHeader( CsrfProtectionFilter.ANTICSRF_PARAM );
        // Constant time, so that the token cannot be guessed from the time of the answer
        if( token != null && MessageDigest.isEqual( token.getBytes( StandardCharsets.UTF_8 ),
                                                    session.antiCsrfToken().getBytes( StandardCharsets.UTF_8 ) ) ) {
            return true;
        }
        error( resp, HttpServletResponse.SC_FORBIDDEN, "The anti-CSRF token is missing or not valid." );
        return false;
    }

    /** Lists the tokens of the caller, newest first. */
    private void listTokens( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        final ApiTokenManager tokens = enabledTokens( resp );
        final Session session = tokens == null ? null : managing( req, resp );
        if( session != null ) {
            json( resp, HttpServletResponse.SC_OK, tokens.list( session.getLoginPrincipal().getName() ).stream().map( TokenEntry::new )
                                                       .collect( Collectors.toList() ) );
        }
    }

    /** Issues a token for the caller, with the password of the caller, and answers with its text, which is never sent again. */
    private void createToken( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        final ApiTokenManager tokens = enabledTokens( resp );
        final Session session = tokens == null ? null : managing( req, resp );
        if( session == null || !csrf( req, resp, session ) ) {
            return;
        }
        if( !isJson( req ) ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The content type must be application/json." );
            return;
        }
        final byte[] bytes = bytes( req, resp, MAX_SMALL_BODY );
        if( bytes == null ) {
            return;
        }
        final JsonNode body = body( bytes );
        if( body == null || !knownFields( body ) ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The body must have the label and the password, and may have the scope and the expiresInDays." );
            return;
        }
        final String label = text( body, "label" );
        final String password = text( body, "password" );
        if( label == null || label.codePointCount( 0, label.length() ) > MAX_LABEL || label.chars().anyMatch( Character::isISOControl ) ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The label must be between 1 and 100 characters and have no control character." );
            return;
        }
        if( password == null ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The body needs the password of the caller." );
            return;
        }
        final ApiToken.Scope scope = scope( body );
        if( scope == null ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The scope must be read or write." );
            return;
        }
        final int days = days( body, tokens );
        if( days == 0 ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The expiresInDays must be a whole number from 1 to " + tokens.maxLifetimeDays() + "." );
            return;
        }

        try {
            json( resp, HttpServletResponse.SC_CREATED, new IssuedTokenEntry( tokens.issue( session, password, label, scope, days ) ) );
        } catch( final ApiTokenException e ) {
            switch( e.getReason() ) {
                case WRONG_PASSWORD -> {
                    LOG.info( "Token refused for {}: the password is not valid", session.getLoginPrincipal().getName() );
                    error( resp, HttpServletResponse.SC_UNAUTHORIZED, "The password is not valid." );
                }
                case LOCKED -> error( resp, HttpServletResponse.SC_FORBIDDEN, "The profile is locked." );
                case NO_PROFILE -> error( resp, HttpServletResponse.SC_CONFLICT, "The caller has no profile in the user database, so it has no tokens." );
                case TOO_MANY -> error( resp, HttpServletResponse.SC_CONFLICT, "The caller has " + ApiTokenManager.MAX_LIVE_TOKENS + " tokens already." );
                default -> {
                    LOG.error( "The token of the REST API could not be issued", e );
                    error( resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "The token could not be saved." );
                }
            }
        }
    }

    /** Revokes a token of the caller. A token of someone else is not found, as a token that does not exist is not found. */
    private void revokeToken( final HttpServletRequest req, final HttpServletResponse resp, final String id ) throws IOException {
        final ApiTokenManager tokens = enabledTokens( resp );
        final Session session = tokens == null ? null : managing( req, resp );
        if( session == null || !csrf( req, resp, session ) ) {
            return;
        }
        try {
            if( tokens.revoke( session.getLoginPrincipal().getName(), id ) ) {
                resp.setStatus( HttpServletResponse.SC_NO_CONTENT );
            } else {
                error( resp, HttpServletResponse.SC_NOT_FOUND, "The token does not exist." );
            }
        } catch( final ApiTokenException e ) {
            LOG.error( "The token of the REST API could not be revoked", e );
            error( resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                   "The token no longer works, but its revocation could not be saved and is lost if the wiki restarts. Send the request again." );
        }
    }

    /** Returns the token manager when the tokens are enabled, and answers 404 and returns null when they are not. */
    private ApiTokenManager enabledTokens( final HttpServletResponse resp ) throws IOException {
        final ApiTokenManager tokens = engine.getManager( ApiTokenManager.class );
        if( !tokens.isEnabled() ) {
            error( resp, HttpServletResponse.SC_NOT_FOUND, "No such resource." );
            return null;
        }
        return tokens;
    }

    /**
     * Returns the session of the caller that may manage its tokens. Only the session cookie may do that, so a token that leaks cannot mint
     * or revoke tokens. Answers 403 or 401 and returns null otherwise.
     */
    private Session managing( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        if( WikiSession.isBound( req ) ) {
            error( resp, HttpServletResponse.SC_FORBIDDEN, "A token cannot manage tokens." );
            return null;
        }
        final Session session = Wiki.session().find( engine, req );
        if( !session.isAuthenticated() ) {
            error( resp, HttpServletResponse.SC_UNAUTHORIZED, "Authentication is required." );
            return null;
        }
        return session;
    }

    private static boolean knownFields( final JsonNode body ) {
        for( final String field : body.propertyNames() ) {
            if( !TOKEN_FIELDS.contains( field ) ) {
                return false;
            }
        }
        return true;
    }

    /** Returns the scope of the body, read when it is absent, and null when it is neither read nor write. */
    private static ApiToken.Scope scope( final JsonNode body ) {
        final JsonNode value = body.get( "scope" );
        if( value == null ) {
            return ApiToken.Scope.READ;
        }
        final String name = value.isString() ? value.asString() : "";
        return ApiToken.Scope.READ.value().equals( name ) ? ApiToken.Scope.READ
             : ApiToken.Scope.WRITE.value().equals( name ) ? ApiToken.Scope.WRITE : null;
    }

    /** Returns the lifetime of the body in days, and 0 when it is not a whole number from 1 to the longest lifetime allowed. */
    private static int days( final JsonNode body, final ApiTokenManager tokens ) {
        final JsonNode value = body.get( "expiresInDays" );
        if( value == null ) {
            return Math.min( DEFAULT_TOKEN_DAYS, tokens.maxLifetimeDays() );
        }
        final boolean whole = value.isIntegralNumber() && value.canConvertToInt();
        return whole && value.asInt() >= 1 && value.asInt() <= tokens.maxLifetimeDays() ? value.asInt() : 0;
    }

    private static boolean isJson( final HttpServletRequest req ) {
        final String type = req.getContentType();
        return type != null && type.split( ";", 2 )[ 0 ].trim().equalsIgnoreCase( "application/json" );
    }

    /** Reads the body, of at most max bytes. Answers 413 and returns null when it is larger. */
    private static byte[] bytes( final HttpServletRequest req, final HttpServletResponse resp, final int max ) throws IOException {
        if( req.getContentLengthLong() <= max ) {
            // The length is read from the stream as well, because a request can lack or misstate its Content-Length
            final byte[] bytes;
            try( InputStream in = req.getInputStream() ) {
                bytes = in.readNBytes( max + 1 );
            }
            if( bytes.length <= max ) {
                return bytes;
            }
        }
        error( resp, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "The body is too large." );
        return null;
    }

    /** Returns the body as a JSON object, or null when it is not one. */
    private static JsonNode body( final byte[] bytes ) {
        try {
            final JsonNode body = JSON.readTree( bytes );
            return body != null && body.isObject() ? body : null;
        } catch( final JacksonException e ) {
            return null;
        }
    }

    /** Returns the non-empty string of the field, or null when the body has no such field. */
    private static String text( final JsonNode body, final String field ) {
        final JsonNode value = body == null ? null : body.get( field );
        return value != null && value.isString() && !value.asString().isEmpty() ? value.asString() : null;
    }

    /**
     * Reads the body of a save, of at most 2 MiB. Answers 413 when it is larger, and 400 when it is not a JSON object with the
     * fields of a change, and returns null then.
     */
    private static Change change( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        final byte[] bytes = bytes( req, resp, MAX_BODY );
        if( bytes == null ) {
            return null;
        }
        final JsonNode body;
        try {
            body = JSON.readTree( bytes );
        } catch( final JacksonException e ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The body must be a JSON object." );
            return null;
        }
        if( body == null || !body.isObject() ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The body must be a JSON object." );
            return null;
        }
        for( final String field : body.propertyNames() ) {
            if( !CHANGE_FIELDS.contains( field ) ) {
                error( resp, HttpServletResponse.SC_BAD_REQUEST, "The body has a field that is not known." );
                return null;
            }
        }
        final JsonNode text = body.get( "text" );
        final JsonNode baseVersion = body.get( "baseVersion" );
        final JsonNode changeNote = body.get( "changeNote" );
        if( text == null || !text.isString() || baseVersion == null || !baseVersion.isIntegralNumber() || !baseVersion.canConvertToInt()
            || baseVersion.asInt() < 0 || changeNote != null && !changeNote.isString() ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The body needs the text, the integer baseVersion and an optional changeNote." );
            return null;
        }
        if( changeNote != null && changeNote.asString().codePointCount( 0, changeNote.asString().length() ) > MAX_CHANGE_NOTE ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The changeNote is longer than 200 characters." );
            return null;
        }
        if( text.asString().chars().anyMatch( c -> c < ' ' && c != '\t' && c != '\r' && c != '\n' ) ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The text has a control character." );
            return null;
        }
        return new Change( text.asString(), baseVersion.asInt(), changeNote == null ? null : changeNote.asString() );
    }

    private void search( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        final Session session = authorized( req, resp );
        final String query = session == null ? null : query( req, resp );
        final int max = query == null ? 0 : max( req, resp );
        if( max < 1 ) {
            return;
        }

        final Context context = Wiki.context().create( engine, req, ContextEnum.PAGE_VIEW.getRequestContext() );
        try {
            final Collection< SearchResult > found = engine.getManager( SearchManager.class ).findPages( query, context );
            if( found == null ) {
                // The Lucene provider logs a failure of its index, for instance before it is first built, and returns null
                error( resp, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "The search index is not available." );
                return;
            }
            final List< Hit > hits = new ArrayList<>();
            for( final SearchResult result : found ) {
                if( hits.size() == max ) {
                    break;
                }
                hits.add( new Hit( result.getPage().getName(), result.getScore() ) );
            }
            json( resp, HttpServletResponse.SC_OK, hits );
        } catch( final ProviderException e ) {
            if( e.getCause() instanceof ParseException ) {
                error( resp, HttpServletResponse.SC_BAD_REQUEST, "The parameter query is not a valid query." );
            } else {
                LOG.error( "The search for the REST API failed", e );
                error( resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "The search failed." );
            }
        } catch( final IOException e ) {
            LOG.error( "The search for the REST API failed", e );
            error( resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "The search failed." );
        }
    }

    private void suggestions( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        final Session session = authorized( req, resp );
        final String query = session == null ? null : query( req, resp );
        final int max = query == null ? 0 : max( req, resp );
        if( max > 0 ) {
            json( resp, HttpServletResponse.SC_OK, engine.getManager( SearchManager.class ).suggestPages( query, max, session ) );
        }
    }

    private void plugins( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        if( authorized( req, resp ) == null ) {
            return;
        }
        final Locale locale = req.getLocale() != null ? req.getLocale() : Locale.getDefault();
        final List< Plugin > discovered = new ArrayList<>( engine.getManager( PluginManager.class ).getDiscoveredPlugins() );
        discovered.sort( Comparator.comparing( plugin -> plugin.getDisplayName( locale ) ) );
        final List< PluginEntry > entries = new ArrayList<>();
        for( final Plugin plugin : discovered ) {
            entries.add( new PluginEntry( plugin.getDisplayName( locale ), plugin.getSnipExample() ) );
        }
        json( resp, HttpServletResponse.SC_OK, entries );
    }

    /**
     * Serves a page, its history, its attachments or the content of one attachment. The part of the path before the optional suffix is
     * the page name, and the file name of an attachment follows the last {@code /attachments/}.
     */
    private void pages( final HttpServletRequest req, final HttpServletResponse resp, final String rest ) throws IOException {
        final int download = rest.lastIndexOf( ATTACHMENTS + "/" );
        final String file = download > 0 ? rest.substring( download + ATTACHMENTS.length() + 1 ) : "";
        final boolean content = !file.isEmpty() && file.indexOf( '/' ) < 0;
        final String suffix = content ? ATTACHMENTS : rest.endsWith( HISTORY ) ? HISTORY : rest.endsWith( ATTACHMENTS ) ? ATTACHMENTS
                            : rest.endsWith( REFERENCES ) ? REFERENCES : rest.endsWith( HTML ) ? HTML : rest.endsWith( DIFF ) ? DIFF : "";
        final String name = content ? rest.substring( 0, download ) : rest.substring( 0, rest.length() - suffix.length() );
        if( name.isEmpty() ) {
            error( resp, HttpServletResponse.SC_NOT_FOUND, "No such resource." );
            return;
        }
        if( !plausible( name ) || content && !plausible( file ) ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The name of the page is not valid." );
            return;
        }
        final Session session = authorized( req, resp );
        if( session == null ) {
            return;
        }
        // The permission is checked before the existence of the page, so that the answer does not depend on whether a page is there
        if( !engine.getManager( AuthorizationManager.class ).checkPermission( session, PermissionFactory.getPagePermission( Wiki.contents().page( engine, name ), PagePermission.VIEW_ACTION ) ) ) {
            denied( resp, session );
            return;
        }
        // The version parameter is the one of the page, except for the content of an attachment, where it is the one of the attachment
        final int version = suffix.isEmpty() || HTML.equals( suffix ) || content ? version( req, resp ) : WikiProvider.LATEST_VERSION;
        if( version == 0 ) {
            return;
        }

        try {
            final Page page = engine.getManager( PageManager.class ).getPageInfo( name, content ? WikiProvider.LATEST_VERSION : version );
            if( page == null ) {
                error( resp, HttpServletResponse.SC_NOT_FOUND, "The page does not exist." );
            } else if( content ) {
                content( req, resp, session, page, file, version );
            } else if( HISTORY.equals( suffix ) ) {
                history( resp, page );
            } else if( ATTACHMENTS.equals( suffix ) ) {
                attachments( resp, page );
            } else if( REFERENCES.equals( suffix ) ) {
                references( req, resp, page );
            } else if( DIFF.equals( suffix ) ) {
                diff( req, resp, page );
            } else if( HTML.equals( suffix ) ) {
                final Context context = Wiki.context().create( engine, req, page );
                json( resp, HttpServletResponse.SC_OK, new Rendered( page, engine.getManager( RenderingManager.class ).getHTML( context, page ) ) );
            } else {
                final String text = engine.getManager( PageManager.class ).getPageText( name, page.getVersion() );
                json( resp, HttpServletResponse.SC_OK, new PageContent( page, text ) );
            }
        } catch( final ProviderException e ) {
            LOG.error( "The request for the page {} of the REST API failed", name, e );
            error( resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "The page could not be read." );
        }
    }

    /** Lists the names of the pages the caller may view, sorted by name, from the position given by offset. */
    private void list( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        final Session session = authorized( req, resp );
        final int max = session == null ? 0 : max( req, resp );
        final int offset = max < 1 ? -1 : offset( req, resp );
        if( offset < 0 ) {
            return;
        }
        try {
            final AuthorizationManager mgr = engine.getManager( AuthorizationManager.class );
            final List< String > names = new ArrayList<>();
            for( final Page page : engine.getManager( PageManager.class ).getAllPages() ) {
                if( mgr.checkPermission( session, PermissionFactory.getPagePermission( page, PagePermission.VIEW_ACTION ) ) ) {
                    names.add( page.getName() );
                }
            }
            names.sort( engine.getManager( PageManager.class ).getPageSorter() );
            json( resp, HttpServletResponse.SC_OK, names.subList( Math.min( offset, names.size() ), ( int )Math.min( offset + ( long )max, names.size() ) ) );
        } catch( final ProviderException e ) {
            LOG.error( "The list of pages for the REST API failed", e );
            error( resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "The pages could not be listed." );
        }
    }

    /** Answers with the pages that link to the page and the pages it links to, leaving out the ones the caller may not view. */
    private void references( final HttpServletRequest req, final HttpServletResponse resp, final Page page ) throws IOException {
        final Session session = Wiki.session().find( engine, req );
        final ReferenceManager references = engine.getManager( ReferenceManager.class );
        json( resp, HttpServletResponse.SC_OK, new References( viewable( session, references.findReferrers( page.getName() ) ),
                                                               viewable( session, references.findRefersTo( page.getName() ) ) ) );
    }

    /** Returns the names the session may view, sorted. A name without a page, such as a link to a page not yet written, is kept. */
    private List< String > viewable( final Session session, final Collection< String > names ) {
        final List< String > viewable = new ArrayList<>();
        if( names != null ) {
            final AuthorizationManager mgr = engine.getManager( AuthorizationManager.class );
            for( final String name : names ) {
                if( mgr.checkPermission( session, PermissionFactory.getPagePermission( Wiki.contents().page( engine, name ), PagePermission.VIEW_ACTION ) ) ) {
                    viewable.add( name );
                }
            }
        }
        viewable.sort( engine.getManager( PageManager.class ).getPageSorter() );
        return viewable;
    }

    /** Returns the offset parameter, zero when it is absent, and -1 after answering 400 when it is not an integer of zero or more. */
    private static int offset( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        final String value = req.getParameter( "offset" );
        if( value == null ) {
            return 0;
        }
        try {
            final int offset = Integer.parseInt( value.trim() );
            if( offset >= 0 ) {
                return offset;
            }
        } catch( final NumberFormatException e ) {
            // answered below
        }
        error( resp, HttpServletResponse.SC_BAD_REQUEST, "The parameter offset must be an integer of zero or more." );
        return -1;
    }

    private void history( final HttpServletResponse resp, final Page page ) throws IOException {
        final List< Page > versions = engine.getManager( PageManager.class ).getVersionHistory( page.getName() );
        if( versions == null ) {
            error( resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "The history of the page could not be read." );
            return;
        }
        final List< Revision > revisions = new ArrayList<>();
        for( final Page version : versions ) {
            revisions.add( new Revision( version ) );
        }
        if( revisions.isEmpty() ) {
            // A page that was put in the page directory by hand has no history, but it still has its current version
            revisions.add( new Revision( page ) );
        }
        revisions.sort( Comparator.comparingInt( ( Revision revision ) -> revision.version() ).reversed() );
        json( resp, HttpServletResponse.SC_OK, revisions );
    }

    /** Sends the difference between two versions of a page, as the wiki shows it. The parameter to is the latest version when absent. */
    private void diff( final HttpServletRequest req, final HttpServletResponse resp, final Page page ) throws ProviderException, IOException {
        if( req.getParameter( "from" ) == null ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The parameter from is required." );
            return;
        }
        final int from = version( req, resp, "from" );
        final int to = from == 0 ? 0 : version( req, resp, "to" );
        if( to == 0 ) {
            return;
        }
        final PageManager manager = engine.getManager( PageManager.class );
        final Page first = manager.getPageInfo( page.getName(), from );
        final Page second = manager.getPageInfo( page.getName(), to );
        // A provider that keeps no old versions answers with the current page whatever the version asked for
        if( first == null || second == null || number( first.getVersion() ) != from || to != WikiProvider.LATEST_VERSION && number( second.getVersion() ) != to ) {
            error( resp, HttpServletResponse.SC_NOT_FOUND, "The version of the page does not exist." );
            return;
        }
        final String html = engine.getManager( DifferenceManager.class ).getDiff( Wiki.context().create( engine, req, page ), first.getVersion(), second.getVersion() );
        json( resp, HttpServletResponse.SC_OK, new Difference( page.getName(), number( first.getVersion() ), number( second.getVersion() ), html ) );
    }

    private void attachments( final HttpServletResponse resp, final Page page ) throws ProviderException, IOException {
        final List< AttachmentEntry > entries = new ArrayList<>();
        for( final Attachment attachment : engine.getManager( AttachmentManager.class ).listAttachments( page ) ) {
            entries.add( new AttachmentEntry( attachment ) );
        }
        json( resp, HttpServletResponse.SC_OK, entries );
    }

    /**
     * Sends the content of an attachment. It is always sent as a download and never as a page of the wiki, because what the users upload
     * can be a page with script, and this servlet answers on the origin of the wiki.
     */
    private void content( final HttpServletRequest req, final HttpServletResponse resp, final Session session, final Page page,
                          final String file, final int version ) throws ProviderException, IOException {
        final AttachmentManager manager = engine.getManager( AttachmentManager.class );
        final Attachment attachment = manager.getAttachmentInfo( page.getName() + "/" + file, version );
        if( attachment == null ) {
            error( resp, HttpServletResponse.SC_NOT_FOUND, "The attachment does not exist." );
            return;
        }
        if( !engine.getManager( AuthorizationManager.class ).checkPermission( session, PermissionFactory.getPagePermission( attachment, PagePermission.VIEW_ACTION ) ) ) {
            denied( resp, session );
            return;
        }

        final String type = getServletContext().getMimeType( attachment.getFileName().toLowerCase( Locale.ROOT ) );
        resp.setStatus( HttpServletResponse.SC_OK );
        resp.setContentType( type == null ? "application/octet-stream" : type );
        resp.setHeader( "Content-Disposition", "attachment; filename=\"" + AttachmentServlet.encodeFileName( attachment.getFileName() ) );
        resp.setHeader( "X-Content-Type-Options", "nosniff" );
        if( attachment.getLastModified() != null ) {
            resp.setDateHeader( "Last-Modified", attachment.getLastModified().getTime() );
        }
        if( attachment.getSize() >= 0 ) {
            resp.setContentLengthLong( attachment.getSize() );
        }
        try( InputStream in = manager.getAttachmentStream( Wiki.context().create( engine, req, attachment ), attachment ) ) {
            in.transferTo( resp.getOutputStream() );
        }
    }

    /**
     * Tells whether the text can be the name of a page. The providers encode the names they turn into files, so this is only an extra
     * barrier before a name that comes from the caller reaches them: no parent directory, no backslash and no control character.
     */
    private static boolean plausible( final String name ) {
        return !name.contains( ".." ) && name.indexOf( '\\' ) < 0 && name.chars().noneMatch( Character::isISOControl );
    }

    /** Returns the version parameter, the latest version when it is absent, and 0 after answering 400 when it is not a positive integer. */
    private static int version( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        return version( req, resp, "version" );
    }

    /** Returns the parameter with that name as a version, the latest version when it is absent, and 0 after answering 400 when it is not a positive integer. */
    private static int version( final HttpServletRequest req, final HttpServletResponse resp, final String parameter ) throws IOException {
        final String value = req.getParameter( parameter );
        if( value == null ) {
            return WikiProvider.LATEST_VERSION;
        }
        try {
            final int version = Integer.parseInt( value.trim() );
            if( version > 0 ) {
                return version;
            }
        } catch( final NumberFormatException e ) {
            // answered below
        }
        error( resp, HttpServletResponse.SC_BAD_REQUEST, "The parameter " + parameter + " must be an integer greater than zero." );
        return 0;
    }

    /** A provider that keeps no old versions numbers its only version -1, which the API reports as 1. */
    private static int number( final int version ) {
        return Math.max( 1, version );
    }

    private static String instant( final Date date ) {
        return date == null ? null : date.toInstant().toString();
    }

    /** Returns the session of the caller, or null after answering 401 or 403 when the caller may not read. */
    private Session authorized( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        final Session session = Wiki.session().find( engine, req );
        if( engine.getManager( AuthorizationManager.class ).checkPermission( session, PagePermission.VIEW ) ) {
            return session;
        }
        denied( resp, session );
        return null;
    }

    /** Returns the query parameter, or null after answering 400 when it is missing. */
    private static String query( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        final String query = req.getParameter( "query" );
        if( StringUtils.isBlank( query ) ) {
            error( resp, HttpServletResponse.SC_BAD_REQUEST, "The parameter query is required." );
            return null;
        }
        return query;
    }

    /** Returns the max parameter, the default when it is absent, and 0 after answering 400 when it is not a positive integer. */
    private static int max( final HttpServletRequest req, final HttpServletResponse resp ) throws IOException {
        final String value = req.getParameter( "max" );
        if( value == null ) {
            return DEFAULT_MAX;
        }
        try {
            final int max = Integer.parseInt( value.trim() );
            if( max > 0 ) {
                return max;
            }
        } catch( final NumberFormatException e ) {
            // answered below
        }
        error( resp, HttpServletResponse.SC_BAD_REQUEST, "The parameter max must be an integer greater than zero." );
        return 0;
    }

    private static void denied( final HttpServletResponse resp, final Session session ) throws IOException {
        if( session.isAuthenticated() ) {
            error( resp, HttpServletResponse.SC_FORBIDDEN, "The permission to read is missing." );
        } else {
            error( resp, HttpServletResponse.SC_UNAUTHORIZED, "Authentication is required." );
        }
    }

    private static void error( final HttpServletResponse resp, final int status, final String message ) throws IOException {
        json( resp, status, new Failure( status, message ) );
    }

    private static void json( final HttpServletResponse resp, final int status, final Object body ) throws IOException {
        resp.setStatus( status );
        resp.setContentType( "application/json" );
        resp.setCharacterEncoding( StandardCharsets.UTF_8.name() );
        try {
            resp.getWriter().write( JSON.writeValueAsString( body ) );
        } catch( final JacksonException e ) {
            // the bodies are built here, so this is a bug and not a failure of the caller
            throw new IOException( e );
        }
    }

    /** An entry of the answer to a search. */
    private record Hit( String page, int score ) {
    }

    /** An entry of the list of plugins. */
    private record PluginEntry( String displayName, String snip ) {
    }

    /** The content of a page. */
    private record PageContent( String name, int version, String author, String lastModified, String text ) {

        PageContent( final Page page, final String text ) {
            this( page.getName(), number( page.getVersion() ), page.getAuthor(), instant( page.getLastModified() ), text );
        }
    }

    /** The page rendered to HTML. */
    private record Rendered( String name, int version, String html ) {

        Rendered( final Page page, final String html ) {
            this( page.getName(), number( page.getVersion() ), html );
        }
    }

    /** The difference between two versions of a page, as the wiki shows it, in HTML. */
    private record Difference( String name, int from, int to, String html ) {
    }

    /** The links of a page. */
    private record References( List< String > referredBy, List< String > refersTo ) {
    }

    /** An entry of the history of a page. */
    private record Revision( int version, String author, String lastModified, String changeNote ) {

        Revision( final Page page ) {
            this( number( page.getVersion() ), page.getAuthor(), instant( page.getLastModified() ), page.getAttribute( Page.CHANGENOTE ) );
        }
    }

    /** An entry of the list of attachments of a page. */
    private record AttachmentEntry( String name, int version, long size, String author, String lastModified ) {

        AttachmentEntry( final Attachment attachment ) {
            this( attachment.getFileName(), number( attachment.getVersion() ), attachment.getSize(), attachment.getAuthor(),
                  instant( attachment.getLastModified() ) );
        }
    }

    /** The session of the caller, and the token that its changes must send back. */
    private record SessionInfo( String user, String name, boolean authenticated, List< String > roles, String csrfToken ) {

        SessionInfo( final Session session ) {
            this( session.getLoginPrincipal().getName(), session.getUserPrincipal().getName(), session.isAuthenticated(),
                  Arrays.stream( session.getRoles() ).map( Principal::getName ).collect( Collectors.toList() ), session.antiCsrfToken() );
        }
    }

    /** An API token of the caller, without its secret. */
    private record TokenEntry( String id, String label, String scope, String created, String expires, String lastUsed ) {

        TokenEntry( final ApiToken token ) {
            this( token.id(), token.label(), token.scope().value(), token.created().toString(), token.expires().toString(),
                  token.lastUsed() == null ? null : token.lastUsed().toString() );
        }
    }

    /** An API token as it is issued. Its text is in this answer only. */
    private record IssuedTokenEntry( String id, String label, String scope, String created, String expires, String lastUsed, String token ) {

        IssuedTokenEntry( final ApiTokenManager.IssuedToken issued ) {
            this( issued.token().id(), issued.token().label(), issued.token().scope().value(), issued.token().created().toString(),
                  issued.token().expires().toString(), null, issued.raw() );
        }
    }

    /** The body of every answer that is not a success. */
    private record Failure( int status, String message ) {
    }

    /** The body of an answer that the approval workflow of the wiki still has to decide. */
    private record Pending( int status, String message ) {
    }

    /** The body of a save: the text, the version it is based on, and the optional note of the change. */
    private record Change( String text, int baseVersion, String changeNote ) {
    }

}
