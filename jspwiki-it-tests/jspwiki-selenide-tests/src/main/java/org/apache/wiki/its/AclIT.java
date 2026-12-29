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
package org.apache.wiki.its;

import org.apache.wiki.pages.haddock.EditWikiPage;
import org.apache.wiki.pages.haddock.LoginPage;
import org.apache.wiki.pages.haddock.ViewWikiPage;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;

/**
 * Page ACL related tests for Apache JSPWiki
 */
public class AclIT extends WithIntegrationTestSetup {

    private static final String CONTENT = "This page was created with an ACL by janne.";

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void aclJanneEditNobodyElseCanView() {
        final String pageName = "AclEditOnly" + System.currentTimeMillis();
        createPageAsJanne( pageName, CONTENT + " [{ALLOW edit janne}]" );

        // anonymous viewing should fail
        LoginPage login = ViewWikiPage.open( pageName ).shouldRedirectToLogin();
        Assertions.assertEquals( "JSPWiki: Login", login.title() );
        Assertions.assertFalse( login.wikiPageContent().contains( CONTENT ) );

        // anonymous editing should fail
        login = EditWikiPage.open( pageName ).shouldRedirectToLogin();
        Assertions.assertEquals( "JSPWiki: Login", login.title() );
        Assertions.assertFalse( login.wikiPageContent().contains( CONTENT ) );

        viewAndEditAsJanne( login, pageName, CONTENT + " [{ALLOW edit janne}]" );
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void aclJanneEditAllCanView() {
        final String pageName = "AclViewAndEditOnly" + System.currentTimeMillis();
        createPageAsJanne( pageName, CONTENT + " [{ALLOW edit janne}] [{ALLOW view All}]" );

        // anonymous viewing should succeed
        final ViewWikiPage anonymousView = ViewWikiPage.open( pageName );
        Assertions.assertEquals( "JSPWiki: " + pageName, anonymousView.title() );
        Assertions.assertEquals( CONTENT, anonymousView.wikiPageContent() );

        // anonymous editing should fail
        final LoginPage login = EditWikiPage.open( pageName ).shouldRedirectToLogin();
        Assertions.assertEquals( "JSPWiki: Login", login.title() );
        Assertions.assertFalse( login.wikiPageContent().contains( CONTENT ) );

        viewAndEditAsJanne( login, pageName, CONTENT + " [{ALLOW edit janne}] [{ALLOW view All}]" );
    }

    void createPageAsJanne( final String pageName, final String text ) {
        LoginPage.open().performLogin();
        final EditWikiPage edit = EditWikiPage.open( pageName );
        Assertions.assertEquals( "JSPWiki: Edit: " + pageName, edit.title() );

        final ViewWikiPage view = edit.saveText( text, CONTENT );
        Assertions.assertEquals( "JSPWiki: " + pageName, view.title() );
        Assertions.assertEquals( CONTENT, view.wikiPageContent() );
        view.clickOnLogout();
    }

    void viewAndEditAsJanne( final LoginPage login, final String pageName, final String text ) {
        login.performLogin();
        final ViewWikiPage view = ViewWikiPage.open( pageName );
        Assertions.assertEquals( "JSPWiki: " + pageName, view.title() );
        Assertions.assertEquals( CONTENT, view.wikiPageContent() );

        final EditWikiPage edit = EditWikiPage.open( pageName );
        Assertions.assertEquals( "JSPWiki: Edit: " + pageName, edit.title() );
        final ViewWikiPage saved = edit.saveText( text, CONTENT );
        Assertions.assertEquals( CONTENT, saved.wikiPageContent() );
        saved.clickOnLogout();
    }

}
