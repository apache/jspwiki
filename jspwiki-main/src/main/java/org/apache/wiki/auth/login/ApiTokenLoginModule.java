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
package org.apache.wiki.auth.login;

import org.apache.wiki.api.core.Engine;
import org.apache.wiki.auth.WikiPrincipal;
import org.apache.wiki.auth.token.ApiToken;
import org.apache.wiki.auth.token.ApiTokenManager;

import javax.security.auth.callback.Callback;
import javax.security.auth.callback.NameCallback;
import javax.security.auth.callback.PasswordCallback;
import javax.security.auth.callback.UnsupportedCallbackException;
import javax.security.auth.login.FailedLoginException;
import javax.security.auth.login.LoginException;
import java.io.IOException;
import java.util.Arrays;

/**
 * Logs in with an API token. The callback handler supplies the id of the token as the name and its secret as the password, and the
 * principal is the login name of the owner, the same one that a password login gives. This module must be used with a
 * {@link WikiCallbackHandler}, or with another handler that supports {@link NameCallback}, {@link PasswordCallback} and
 * {@link WikiEngineCallback}.
 *
 * @since 3.0.4
 */
public class ApiTokenLoginModule extends AbstractLoginModule {

    /** {@inheritDoc} */
    @Override
    public boolean login() throws LoginException {
        final WikiEngineCallback ecb = new WikiEngineCallback();
        final NameCallback ncb = new NameCallback( "Token id" );
        final PasswordCallback pcb = new PasswordCallback( "Token secret", false );
        try {
            m_handler.handle( new Callback[] { ecb, ncb, pcb } );
            final Engine engine = ecb.getEngine();
            final char[] secret = pcb.getPassword();
            final String text = secret == null ? null : new String( secret );
            if( secret != null ) {
                Arrays.fill( secret, '\0' );
            }
            final ApiToken token = engine.getManager( ApiTokenManager.class ).verify( ncb.getName(), text );
            if( token == null ) {
                throw new FailedLoginException( "The token is not valid." );
            }
            m_principals.add( new WikiPrincipal( token.loginName(), WikiPrincipal.LOGIN_NAME ) );
            return true;
        } catch( final IOException e ) {
            throw new LoginException( "IO exception; disallowing login." );
        } catch( final UnsupportedCallbackException e ) {
            throw new LoginException( "Unable to handle callback; disallowing login." );
        }
    }

}
