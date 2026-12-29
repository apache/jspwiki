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
import org.apache.wiki.pages.haddock.PageInfoPage;
import org.apache.wiki.pages.haddock.ViewWikiPage;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;

import static com.codeborne.selenide.Condition.exist;
import static com.codeborne.selenide.Condition.not;

/**
 * Page creation, rename and deletion related tests for Apache JSPWiki
 */
public class PageManagementIT extends WithIntegrationTestSetup {

    private static final String CONTENT = "This page was created by the web unit tests.";

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void createPage() {
        final String pageName = "CreatePage" + System.currentTimeMillis();
        LoginPage.open().performLogin();

        createPage( pageName ).clickOnLogout();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void renamePage() {
        final String pageName = "RenamePage" + System.currentTimeMillis();
        final String renamed = pageName + "Renamed";
        LoginPage.open().performLogin();
        createPage( pageName );

        final ViewWikiPage renamedPage = PageInfoPage.open( pageName ).renameTo( renamed );
        Assertions.assertEquals( "JSPWiki: " + renamed, renamedPage.title() );
        Assertions.assertEquals( renamed, renamedPage.wikiTitle() );
        Assertions.assertEquals( CONTENT, renamedPage.wikiPageContent() );
        renamedPage.clickOnLogout();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void deletePage() {
        final String pageName = "DeletePage" + System.currentTimeMillis();
        LoginPage.open().performLoginAsAdmin();
        createPage( pageName );

        final ViewWikiPage deleted = PageInfoPage.open( pageName ).deletePage();
        Assertions.assertEquals( "JSPWiki: " + pageName, deleted.title() );
        Assertions.assertTrue( deleted.wikiPageContent().contains( "This page does not exist." ) );
        deleted.clickOnLogout();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void deletePageNonAdmin() {
        final String pageName = "DeletePageNonAdmin" + System.currentTimeMillis();
        LoginPage.open().performLogin();
        createPage( pageName );

        final PageInfoPage info = PageInfoPage.open( pageName );
        Assertions.assertEquals( pageName, info.wikiTitle() );
        info.deleteButton().should( not( exist ) );
        ViewWikiPage.open( pageName ).clickOnLogout();
    }

    ViewWikiPage createPage( final String pageName ) {
        final EditWikiPage edit = EditWikiPage.open( pageName );
        Assertions.assertEquals( "JSPWiki: Edit: " + pageName, edit.title() );

        final ViewWikiPage view = edit.saveText( CONTENT );
        Assertions.assertEquals( "JSPWiki: " + pageName, view.title() );
        Assertions.assertEquals( CONTENT, view.wikiPageContent() );
        return view;
    }

}
