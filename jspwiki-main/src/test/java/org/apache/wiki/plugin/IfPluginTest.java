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
package org.apache.wiki.plugin;

import jakarta.servlet.http.HttpServletRequest;
import org.apache.wiki.HttpMockFactory;
import org.apache.wiki.TestEngine;
import org.apache.wiki.WikiContext;
import org.apache.wiki.WikiSession;
import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.api.core.Session;
import org.apache.wiki.api.exceptions.WikiException;
import org.apache.wiki.api.providers.PageProvider;
import org.apache.wiki.api.spi.Wiki;
import org.apache.wiki.auth.AuthenticationManager;
import org.apache.wiki.auth.Users;
import org.apache.wiki.pages.PageManager;
import org.apache.wiki.render.RenderingManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class IfPluginTest {

    static TestEngine testEngine = TestEngine.build();

    @AfterEach
    public void tearDown() throws Exception {
        testEngine.getManager( PageManager.class ).deletePage( "Test" );
        testEngine.getManager( PageManager.class ).deletePage( "SecretPage" );
    }

    /**
     * Returns a {@link WikiContext} for the given page, with user {@link Users#JANNE} logged in.
     *
     * @param page given {@link Page}.
     * @return {@link WikiContext} associated to given {@link Page}.
     * @throws WikiException problems while logging in.
     */
    Context getJanneBasedWikiContextFor( final Page page ) throws WikiException {
        final HttpServletRequest request = HttpMockFactory.createHttpRequest();
        final Session session =  WikiSession.getWikiSession( testEngine, request );
        testEngine.getManager( AuthenticationManager.class ).login( session, request, Users.JANNE, Users.JANNE_PASS );
        return Wiki.context().create( testEngine, request, page );
    }

    /**
     * Checks that user access is granted.
     *
     * @throws WikiException test Assertions.failing.
     */
    @Test
    void testIfPluginUserAllowed() throws WikiException {
        final String src = "[{IfPlugin user='janne'\n\nContent visible for Janne Jalkanen}]";
        final String expected = "<p>Content visible for Janne Jalkanen</p>\n";

        testEngine.saveText( "Test", src );
        final Page page = testEngine.getManager( PageManager.class ).getPage( "Test", PageProvider.LATEST_VERSION );
        final Context context = getJanneBasedWikiContextFor( page );

        final String res = testEngine.getManager( RenderingManager.class ).getHTML( context, page );
        Assertions.assertEquals( expected, res );
    }

    /**
     * Checks that user access is forbidden.
     *
     * @throws WikiException test Assertions.failing.
     */
    @Test
    void testIfPluginUserNotAllowed() throws WikiException {
        final String src = "[{IfPlugin user='!janne'\n\nContent NOT visible for Janne Jalkanen}]";
        final String expected = "\n";

        testEngine.saveText( "Test", src );
        final Page page = testEngine.getManager( PageManager.class ).getPage( "Test", PageProvider.LATEST_VERSION );
        final Context context = getJanneBasedWikiContextFor( page );

        final String res = testEngine.getManager( RenderingManager.class ).getHTML( context, page );
        Assertions.assertEquals( expected, res );
    }

    /**
     * Checks that IP address is granted.
     *
     * @throws WikiException test Assertions.failing.
     */
    @Test
    void testIfPluginIPAllowed() throws WikiException {
        final String src = "[{IfPlugin ip='127.0.0.1'\n\nContent visible for 127.0.0.1}]";
        final String expected = "<p>Content visible for 127.0.0.1</p>\n";

        testEngine.saveText( "Test", src );
        final Page page = testEngine.getManager( PageManager.class ).getPage( "Test", PageProvider.LATEST_VERSION );
        final Context context = getJanneBasedWikiContextFor( page );

        final String res = testEngine.getManager( RenderingManager.class ).getHTML( context, page );
        Assertions.assertEquals( expected, res );
    }
    
     /**
     * Checks that IP address is granted with netmask
     *
     * @throws WikiException test Assertions.failing.
     */
    @Test
    void testIfPluginIPAllowedMask() throws WikiException {
        final String src = "[{IfPlugin ip='127.0.0.0/24'\n\nContent visible for 127.0.0.0/24}]";
        final String expected = "<p>Content visible for 127.0.0.0/24</p>\n";

        testEngine.saveText( "Test", src );
        final Page page = testEngine.getManager( PageManager.class ).getPage( "Test", PageProvider.LATEST_VERSION );
        final Context context = getJanneBasedWikiContextFor( page );

        final String res = testEngine.getManager( RenderingManager.class ).getHTML( context, page );
        Assertions.assertEquals( expected, res );
    }
    
    /**
     * Checks that IP address is granted with netmask
     *
     * @throws WikiException test Assertions.failing.
     */
    @Test
    void testIfPluginIPAllowedMaskDeny() throws WikiException {
        final String src = "[{IfPlugin ip='192.168.1.1/24'\n\nContent visible for 192.168.1.1/24}]";
        final String expected = "\n";

        testEngine.saveText( "Test", src );
        final Page page = testEngine.getManager( PageManager.class ).getPage( "Test", PageProvider.LATEST_VERSION );
        final Context context = getJanneBasedWikiContextFor( page );

        final String res = testEngine.getManager( RenderingManager.class ).getHTML( context, page );
        Assertions.assertEquals( expected, res );
    }

    /**
     * Checks that IP address is granted.
     *
     * @throws WikiException test Assertions.failing.
     */
    @Test
    void testIfPluginIPNotAllowed() throws WikiException {
        final String src = "[{IfPlugin ip='!127.0.0.1'\n\nContent NOT visible for 127.0.0.1}]";
        final String expected = "\n";

        testEngine.saveText( "Test", src );
        final Page page = testEngine.getManager( PageManager.class ).getPage( "Test", PageProvider.LATEST_VERSION );
        final Context context = getJanneBasedWikiContextFor( page );

        final String res = testEngine.getManager( RenderingManager.class ).getHTML( context, page );
        Assertions.assertEquals( expected, res );
    }

    /**
     * Checks that an ACL-protected page cannot be probed through the contains parameter:
     * a denied page must behave exactly as if its content did not match.
     *
     * @throws WikiException test Assertions.failing.
     */
    @Test
    void testIfPluginContainsAclProtectedPageNotLeaked() throws WikiException {
        testEngine.saveText( "SecretPage", "[{ALLOW view Alice}]\nxyzzy" );

        final String src = "[{IfPlugin page='SecretPage' contains='xyzzy'\n\nSecret page contains xyzzy}]";
        final String expected = "\n";

        testEngine.saveText( "Test", src );
        final Page page = testEngine.getManager( PageManager.class ).getPage( "Test", PageProvider.LATEST_VERSION );
        final Context context = getJanneBasedWikiContextFor( page );

        final String res = testEngine.getManager( RenderingManager.class ).getHTML( context, page );
        Assertions.assertEquals( expected, res );
    }

    /**
     * Checks that an ACL-protected page's existence cannot be probed through the exists parameter:
     * a denied page must behave exactly as if it did not exist, whichever way exists is set.
     *
     * @throws WikiException test Assertions.failing.
     */
    @Test
    void testIfPluginExistsAclProtectedPageNotLeaked() throws WikiException {
        testEngine.saveText( "SecretPage", "[{ALLOW view Alice}]\nxyzzy" );

        final String src = "[{IfPlugin page='SecretPage' exists='true'\n\nSecret page exists}]";
        final String expected = "\n";

        testEngine.saveText( "Test", src );
        final Page page = testEngine.getManager( PageManager.class ).getPage( "Test", PageProvider.LATEST_VERSION );
        final Context context = getJanneBasedWikiContextFor( page );

        final String res = testEngine.getManager( RenderingManager.class ).getHTML( context, page );
        Assertions.assertEquals( expected, res );
    }

}
