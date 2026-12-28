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

import jakarta.servlet.http.HttpServletRequest;
import org.apache.wiki.HttpMockFactory;
import org.apache.wiki.TestEngine;
import org.apache.wiki.api.exceptions.NoRequiredPropertyException;
import org.apache.wiki.auth.AuthenticationManager;
import org.apache.wiki.auth.WikiPrincipal;
import org.apache.wiki.auth.authorize.Role;
import org.apache.wiki.auth.user.UserDatabase;
import org.apache.wiki.auth.user.XMLUserDatabase;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.security.auth.Subject;
import javax.security.auth.callback.CallbackHandler;
import javax.security.auth.login.LoginException;
import javax.security.auth.spi.LoginModule;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.security.Principal;
import java.util.HashMap;
import java.util.Properties;
import java.util.Set;

class CookieAssertionLoginModuleTest {

    UserDatabase m_db;
    Subject m_subject;
    TestEngine m_engine;

    @Test
    void testLogin() {
        final HttpServletRequest request =HttpMockFactory.createHttpRequest();
        try {
            // We can use cookies right?
            Assertions.assertTrue( m_engine.getManager( AuthenticationManager.class ).allowsCookieAssertions() );

            // Test using Cookie and IP address (AnonymousLoginModule succeeds)
            final Cookie cookie = new Cookie( CookieAssertionLoginModule.PREFS_COOKIE_NAME, "Bullwinkle" );
            Mockito.doReturn( new Cookie[] { cookie } ).when( request ).getCookies();
            m_subject = new Subject();
            final CallbackHandler handler = new WebContainerCallbackHandler( m_engine, request );
            final LoginModule module = new CookieAssertionLoginModule();
            module.initialize( m_subject, handler, new HashMap<>(), new HashMap<>() );
            module.login();
            module.commit();
            final Set< Principal > principals = m_subject.getPrincipals();
            Assertions.assertEquals( 1, principals.size() );
            Assertions.assertTrue( principals.contains( new WikiPrincipal( "Bullwinkle" ) ) );
            Assertions.assertFalse( principals.contains( Role.ASSERTED ) );
            Assertions.assertFalse( principals.contains( Role.ALL ) );
        } catch( final LoginException e ) {
            Assertions.fail( e.getMessage() );
        }
    }

    @Test
    void testLogout() {
        final HttpServletRequest request = HttpMockFactory.createHttpRequest();
        final Cookie cookie = new Cookie( CookieAssertionLoginModule.PREFS_COOKIE_NAME, "Bullwinkle" );
        Mockito.doReturn( new Cookie[] { cookie } ).when( request ).getCookies();
        try {
            final CallbackHandler handler = new WebContainerCallbackHandler( m_engine, request );
            final LoginModule module = new CookieAssertionLoginModule();
            module.initialize( m_subject, handler, new HashMap<>(), new HashMap<>() );
            module.login();
            module.commit();
            final Set< Principal > principals = m_subject.getPrincipals();
            Assertions.assertEquals( 1, principals.size() );
            Assertions.assertTrue( principals.contains( new WikiPrincipal( "Bullwinkle" ) ) );
            Assertions.assertFalse( principals.contains( Role.ANONYMOUS ) );
            Assertions.assertFalse( principals.contains( Role.ALL ) );
            module.logout();
            Assertions.assertEquals( 0, principals.size() );
        } catch( final LoginException e ) {
            Assertions.fail( e.getMessage() );
        }
    }

    @Test
    void testClearUserCookieOverHttpsIsSecure() {
        final HttpServletResponse response = HttpMockFactory.createHttpResponse();
        final HttpServletRequest request = HttpMockFactory.createHttpRequest();
        Mockito.doReturn( true ).when( request ).isSecure();

        CookieAssertionLoginModule.clearUserCookie( request, response );

        final ArgumentCaptor< Cookie > captor = ArgumentCaptor.forClass( Cookie.class );
        Mockito.verify( response ).addCookie( captor.capture() );
        Assertions.assertTrue( captor.getValue().getSecure() );
    }

    @Test
    void testClearUserCookieOverHttpIsNotSecure() {
        final HttpServletResponse response = HttpMockFactory.createHttpResponse();
        final HttpServletRequest request = HttpMockFactory.createHttpRequest();
        Mockito.doReturn( false ).when( request ).isSecure();

        CookieAssertionLoginModule.clearUserCookie( request, response );

        final ArgumentCaptor< Cookie > captor = ArgumentCaptor.forClass( Cookie.class );
        Mockito.verify( response ).addCookie( captor.capture() );
        Assertions.assertFalse( captor.getValue().getSecure() );
    }

    /**
     *
     */
    @BeforeEach
    void setUp() throws Exception {
        final Properties props = TestEngine.getTestProperties();
        m_engine = new TestEngine( props );
        m_db = new XMLUserDatabase();
        m_subject = new Subject();
        try {
            m_db.initialize( m_engine, props );
        } catch( final NoRequiredPropertyException e ) {
            Assertions.fail( e.getMessage() );
        }
    }

}
