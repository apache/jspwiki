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

import com.codeborne.selenide.Selenide;
import org.apache.wiki.pages.haddock.EditGroupPage;
import org.apache.wiki.pages.haddock.GroupPage;
import org.apache.wiki.pages.haddock.LoginPage;
import org.apache.wiki.pages.haddock.UserPreferencesPage;
import org.apache.wiki.pages.haddock.ViewWikiPage;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;

import static com.codeborne.selenide.Condition.exist;

/**
 * Asserted (not logged in) user related tests for Apache JSPWiki
 */
public class AssertedIdentityIT extends WithIntegrationTestSetup {

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void assertedName() {
        final ViewWikiPage main = ViewWikiPage.open( "Main" );
        Assertions.assertEquals( "JSPWiki: Main", main.title() );
        Assertions.assertEquals( "G’day (anonymous guest)", main.hoverLoginArea().authenticatedText() );

        final UserPreferencesPage prefs = UserPreferencesPage.open();
        Assertions.assertEquals( "JSPWiki: User Preferences", prefs.title() );
        final ViewWikiPage asserted = prefs.assertName( "DonQuixote" );
        Assertions.assertEquals( "JSPWiki: Main", asserted.title() );
        Assertions.assertEquals( "G’day, DonQuixote (not logged in)", asserted.hoverLoginArea().authenticatedText() );
        Assertions.assertEquals( "DonQuixote", asserted.cookie( UserPreferencesPage.ASSERTED_NAME_COOKIE ) );

        final UserPreferencesPage prefsAgain = UserPreferencesPage.open();
        Assertions.assertEquals( "DonQuixote", prefsAgain.assertedName() );
        final ViewWikiPage cleared = prefsAgain.clearAssertedName();
        Assertions.assertEquals( "JSPWiki: Main", cleared.title() );
        Assertions.assertNull( cleared.cookie( UserPreferencesPage.ASSERTED_NAME_COOKIE ) );

        // the current session keeps the asserted name, a new one is anonymous again
        Selenide.clearBrowserCookies();
        Assertions.assertEquals( "G’day (anonymous guest)", ViewWikiPage.open( "Main" ).hoverLoginArea().authenticatedText() );
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void assertedPermissions() {
        final String group = "TestAssertedPermissions" + System.currentTimeMillis();

        // create a group with janne and FredFlintstone as members
        LoginPage.open().performLogin();
        final GroupPage created = GroupPage.openNewGroup().createGroup( group, "JanneJalkanen", "FredFlintstone" );
        created.groupRow( group ).should( exist.because( "group should have been created " + created.errors() ) );
        ViewWikiPage.open( "Main" ).clickOnLogout();

        // anonymous users can't view the group
        Assertions.assertEquals( "JSPWiki: Login", GroupPage.open( group ).shouldRedirectToLogin().title() );

        // asserted user FredFlintstone can view the group, but not edit it
        final ViewWikiPage fred = UserPreferencesPage.open().assertName( "FredFlintstone" );
        Assertions.assertEquals( "G’day, FredFlintstone (not logged in)", fred.hoverLoginArea().authenticatedText() );
        Assertions.assertEquals( "JSPWiki: " + group, GroupPage.open( group ).title() );
        Assertions.assertEquals( "JSPWiki: Login", EditGroupPage.open( group ).shouldRedirectToLogin().title() );

        UserPreferencesPage.open().clearAssertedName();
    }

}
