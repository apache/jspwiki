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
import org.apache.wiki.pages.haddock.UserPreferencesPage;
import org.apache.wiki.pages.haddock.ViewWikiPage;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;

/**
 * User profile related tests for Apache JSPWiki
 */
public class UserProfileIT extends WithIntegrationTestSetup {

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisabledIfSystemProperty( named = "it-jspwiki.base.url", matches = ".*-cma.*",
                               disabledReason = "users registered on the wiki can't log in when the container manages authentication" )
    void renameProfile() {
        final String user = "TestRenameProfileUser" + System.currentTimeMillis();
        final String renamed = "Renamed" + user;
        final String password = "Te5t!Pwd";
        final String newPassword = "N3w!Pwd#";
        final String pageName = "TestRenameProfilePage" + System.currentTimeMillis();
        final String content = "This page was created with an ACL by " + user;

        // register a new user, which gets logged in
        final ViewWikiPage registered = LoginPage.openRegistration().register( user, password, user );
        Assertions.assertEquals( "G’day, " + user + " (authenticated)", registered.hoverLoginArea().authenticatedText() );
        registered.clickOnLogout();

        // janne creates a page only the new user can edit (and view)
        LoginPage.open().performLogin();
        EditWikiPage.open( pageName ).saveText( content + " [{ALLOW edit " + user + "}]", content );
        ViewWikiPage.open( "Main" ).clickOnLogout();

        // anonymous editing should fail, then the new user logs in and edits the page
        final LoginPage login = EditWikiPage.open( pageName ).shouldRedirectToLogin();
        Assertions.assertEquals( "JSPWiki: Login", login.title() );
        login.performLogin( user, password );
        final ViewWikiPage view = ViewWikiPage.open( pageName );
        Assertions.assertEquals( "JSPWiki: " + pageName, view.title() );
        Assertions.assertEquals( content, view.wikiPageContent() );
        final EditWikiPage edit = EditWikiPage.open( pageName );
        Assertions.assertEquals( "JSPWiki: Edit: " + pageName, edit.title() );
        Assertions.assertTrue( edit.text().contains( "[{ALLOW edit " + user + "}]" ) );

        // rename the profile's full name (the current password is checked against the login name sent with the form, so the
        // login name can't change on the same save that changes the password): the page ACL now references the new name,
        // and the user can still edit the page
        final ViewWikiPage main = UserPreferencesPage.openProfile().saveProfile( renamed, password, newPassword );
        Assertions.assertEquals( "JSPWiki: Main", main.title() );
        Assertions.assertEquals( "G’day, " + user + " (authenticated)", main.hoverLoginArea().authenticatedText() ); // greets by login name
        final EditWikiPage renamedEdit = EditWikiPage.open( pageName );
        Assertions.assertTrue( renamedEdit.text().contains( "[{ALLOW edit " + renamed + "}]" ), renamedEdit.text() );
        Assertions.assertEquals( content, renamedEdit.saveText( content + " [{ALLOW edit " + renamed + "}]", content ).wikiPageContent() );
        ViewWikiPage.open( "Main" ).clickOnLogout();
    }

}
