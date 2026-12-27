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

import org.apache.wiki.api.core.Session;
import org.apache.wiki.api.engine.Initializable;
import org.apache.wiki.auth.WikiSecurityException;

import java.util.List;

/**
 * Issues, lists, revokes and verifies the API tokens that authenticate the REST API without a session cookie. Every token expires,
 * and every use checks that its owner can still log in.
 *
 * @since 3.0.4
 */
public interface ApiTokenManager extends Initializable {

    /** If {@code true}, the wiki issues and accepts API tokens. The default is {@code false}. */
    String PROP_ENABLED = "jspwiki.api.tokens.enabled";

    /** The longest lifetime a token may be asked for, in days. */
    String PROP_MAX_LIFETIME_DAYS = "jspwiki.api.tokens.maxLifetimeDays";

    /** The default of {@link #PROP_MAX_LIFETIME_DAYS}. */
    int DEFAULT_MAX_LIFETIME_DAYS = 365;

    /** How many tokens a user may have at once, expired and revoked ones left out. */
    int MAX_LIVE_TOKENS = 10;

    /**
     * Tells whether the wiki issues and accepts API tokens.
     *
     * @return {@code true} if the property {@link #PROP_ENABLED} is set
     */
    boolean isEnabled();

    /**
     * Returns the longest lifetime a token may be asked for.
     *
     * @return the lifetime, in days
     */
    int maxLifetimeDays();

    /**
     * Issues a token for the owner of the session. The password must be the current password of the owner, so that a stolen session
     * cookie cannot mint a long-lived token by itself.
     *
     * @param owner the session of the owner, which must be authenticated
     * @param password the current password of the owner
     * @param label the label of the token
     * @param scope what the token may do
     * @param days how many days the token is valid for
     * @return the metadata of the token and its text, which is only available here
     * @throws ApiTokenException if the password is wrong, the owner has no profile or is locked, or it has too many tokens
     */
    IssuedToken issue( Session owner, String password, String label, ApiToken.Scope scope, int days ) throws ApiTokenException;

    /**
     * Lists the tokens of a user that have not expired and were issued with the current password of the user, newest first. The
     * secrets are never part of the list.
     *
     * @param loginName the login name of the user
     * @return the tokens
     */
    List< ApiToken > list( String loginName );

    /**
     * Revokes a token of a user. A token of another user, or one that does not exist, is not revoked.
     *
     * @param loginName the login name of the user
     * @param id the id of the token
     * @return {@code true} if the token was revoked
     * @throws ApiTokenException if the change could not be saved. The token no longer works, but works again after a restart unless a
     *         later call for the same token succeeds.
     */
    boolean revoke( String loginName, String id ) throws ApiTokenException;

    /**
     * Verifies a token as the client sent it.
     *
     * @param rawToken the token
     * @return the token, or {@code null} if it is not valid
     * @see #verify(String, String)
     */
    ApiToken verify( String rawToken );

    /**
     * Verifies a token from its id and secret. The token is not valid if it has expired, was revoked, its owner has no profile or
     * the profile is locked, the password of the profile has expired, or it changed after the token was issued. Every check runs on
     * every call.
     *
     * @param id the id of the token
     * @param secret the secret of the token
     * @return the token, or {@code null} if it is not valid
     */
    ApiToken verify( String id, String secret );

    /**
     * Returns the session that a valid token authenticates as. The session is kept for the token, so that the login runs once.
     * Callers verify the token first, as every request does.
     *
     * @param token the token, verified by {@link #verify(String)}
     * @param rawToken the token as the client sent it
     * @return the session of the owner, or {@code null} if the login failed
     * @throws WikiSecurityException if the login fails with an error
     */
    Session session( ApiToken token, String rawToken ) throws WikiSecurityException;

    /**
     * The result of {@link #issue}.
     *
     * @param token the metadata of the token
     * @param raw the token as the client must send it. It is never stored in clear and never returned again.
     * @since 3.0.4
     */
    record IssuedToken( ApiToken token, String raw ) {
    }

}
