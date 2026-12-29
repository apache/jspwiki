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
import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.api.core.Session;
import org.apache.wiki.api.spi.Wiki;
import org.apache.wiki.auth.AuthenticationManager;
import org.apache.wiki.auth.Users;
import org.apache.wiki.pages.PageLock;
import org.apache.wiki.pages.PageManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Map;

import static org.apache.wiki.TestEngine.with;

/**
 * Verifies that ListLocksPlugin, WeblogArchivePlugin, WeblogPlugin comment counts, and IfPlugin exists
 * enforce PagePermission VIEW before disclosing locked pages, archive months, comment counts, or existence.
 */
public class PluginViewPermissionTest {

    private TestEngine engine;
    private String today;
    private String secretBlogEntry;
    private String publicBlogEntry;
    private String secretCommentsPage;

    @BeforeEach
    public void setUp() throws Exception {
        engine = TestEngine.build( with( "jspwiki.cache.enable", "false" ) );
        today = new SimpleDateFormat( WeblogPlugin.DEFAULT_DATEFORMAT ).format( new Date() );
        secretBlogEntry = "AclBlogSecret_blogentry_" + today + "_1";
        publicBlogEntry = "AclBlogPub_blogentry_" + today + "_1";
        secretCommentsPage = "AclBlogPub_comments_" + today + "_1";

        engine.saveText( "AclPublicHost", "Public host page." );
        engine.saveText( "AclSecretPage", "[{ALLOW view Admin}]\nTop secret content." );
        engine.saveText( "AclJannePage", "[{ALLOW view janne}]\nJanne private page." );
        engine.saveText( secretBlogEntry, "[{ALLOW view Admin}]\nSecret blog entry." );
        engine.saveText( publicBlogEntry, "Public blog entry." );
        engine.saveText( secretCommentsPage, "[{ALLOW view Admin}]\nComment 1\n----\nComment 2\n----\nComment 3" );
    }

    @AfterEach
    public void tearDown() {
        for ( final String page : new String[] {
                "AclPublicHost", "AclSecretPage", "AclJannePage",
                secretBlogEntry, publicBlogEntry, secretCommentsPage } ) {
            engine.deleteTestPage( page );
        }
        engine.stop();
        TestEngine.emptyWorkDir();
    }

    private Context anonymous() {
        return Wiki.context().create( engine, Wiki.contents().page( engine, "AclPublicHost" ) );
    }

    private Context authenticated( final String user, final String pass ) throws Exception {
        final HttpServletRequest request = HttpMockFactory.createHttpRequest();
        final Session session = Wiki.session().find( engine, request );
        engine.getManager( AuthenticationManager.class ).login( session, request, user, pass );
        Assertions.assertTrue( session.isAuthenticated() );
        return Wiki.context().create( engine, request, Wiki.contents().page( engine, "AclPublicHost" ) );
    }

    @Test
    public void testListLocksPluginHidesProtectedPageLocks() throws Exception {
        final PageManager pageManager = engine.getManager( PageManager.class );
        final Page secretPage = pageManager.getPage( "AclSecretPage" );
        final Page publicPage = pageManager.getPage( "AclPublicHost" );
        final PageLock secretLock = pageManager.lockPage( secretPage, "adminEditor" );
        final PageLock publicLock = pageManager.lockPage( publicPage, "publicEditor" );
        try {
            final String anonHtml = new ListLocksPlugin().execute( anonymous(), Map.of() );
            Assertions.assertTrue( anonHtml.contains( "AclPublicHost" ), anonHtml );
            Assertions.assertFalse( anonHtml.contains( "AclSecretPage" ), anonHtml );
            Assertions.assertFalse( anonHtml.contains( "adminEditor" ), anonHtml );

            final String adminHtml = new ListLocksPlugin().execute( authenticated( Users.ADMIN, Users.ADMIN_PASS ), Map.of() );
            Assertions.assertTrue( adminHtml.contains( "AclSecretPage" ), adminHtml );
            Assertions.assertTrue( adminHtml.contains( "adminEditor" ), adminHtml );
        } finally {
            pageManager.unlockPage( secretLock );
            pageManager.unlockPage( publicLock );
        }
    }

    @Test
    public void testWeblogArchivePluginHidesProtectedBlogEntries() throws Exception {
        final String anonHtml = new WeblogArchivePlugin().execute( anonymous(), Map.of( WeblogArchivePlugin.PARAM_PAGE, "AclBlogSecret" ) );
        Assertions.assertFalse( anonHtml.contains( "archiveyear" ), anonHtml );

        final String adminHtml = new WeblogArchivePlugin().execute(
                authenticated( Users.ADMIN, Users.ADMIN_PASS ),
                Map.of( WeblogArchivePlugin.PARAM_PAGE, "AclBlogSecret" ) );
        Assertions.assertTrue( adminHtml.contains( "archiveyear" ), adminHtml );
    }

    @Test
    public void testWeblogPluginHidesProtectedCommentCount() throws Exception {
        final Map< String, String > params = Map.of(
                WeblogPlugin.PARAM_PAGE, "AclBlogPub",
                WeblogPlugin.PARAM_ALLOWCOMMENTS, "true" );
        final String anonHtml = new WeblogPlugin().execute( anonymous(), params );
        Assertions.assertTrue( anonHtml.contains( "nc=0" ), anonHtml );
        Assertions.assertFalse( anonHtml.contains( "nc=3" ), anonHtml );

        final String adminHtml = new WeblogPlugin().execute( authenticated( Users.ADMIN, Users.ADMIN_PASS ), params );
        Assertions.assertTrue( adminHtml.contains( "nc=3" ), adminHtml );
    }

    @Test
    public void testIfPluginExistsHidesProtectedPages() throws Exception {
        final PluginManager pm = engine.getManager( PluginManager.class );
        final String secretQuery = "{INSERT org.apache.wiki.plugin.IfPlugin page='AclSecretPage' exists='true'\n\nVISIBLE}";
        final String janneQuery = "{INSERT org.apache.wiki.plugin.IfPlugin page='AclJannePage' exists='true'\n\nVISIBLE}";

        Assertions.assertEquals( "", pm.execute( anonymous(), secretQuery ).trim() );
        Assertions.assertEquals( "", pm.execute( anonymous(), janneQuery ).trim() );
        Assertions.assertEquals( "VISIBLE", pm.execute( authenticated( Users.JANNE, Users.JANNE_PASS ), janneQuery ).trim() );
    }

}
