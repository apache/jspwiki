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

import org.apache.wiki.pages.haddock.EditGroupPage;
import org.apache.wiki.pages.haddock.GroupPage;
import org.apache.wiki.pages.haddock.LoginPage;
import org.apache.wiki.pages.haddock.ViewWikiPage;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.codeborne.selenide.Condition.exist;
import static com.codeborne.selenide.Condition.not;
import static com.codeborne.selenide.Condition.text;

/**
 * Group related tests for Apache JSPWiki
 */
public class GroupIT extends WithIntegrationTestSetup {

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void anonymousCreateGroup() {
        final LoginPage login = GroupPage.openNewGroup().shouldRedirectToLogin();
        Assertions.assertEquals( "JSPWiki: Login", login.title() );
    }

    /**
     * Janne is recognized as a group member, and so can edit the group, when she's added by login name or wiki name.
     *
     * @param member janne's login name or wiki name.
     */
    @ParameterizedTest
    @ValueSource( strings = { "janne", "JanneJalkanen" } )
    @DisabledOnOs(OS.WINDOWS)
    void createGroup( final String member ) {
        final String group = createGroupAsJanne( member );

        // a member can view and edit the group
        loginAndViewGroup( group );
        EditGroupPage.open( group ).editForm().should( exist );
        ViewWikiPage.open( "Main" ).clickOnLogout();
    }

    /**
     * Since 3.0, the full name is not a principal of the user (unless {@code jspwiki.security.useOldPageAccessControlLogic} is
     * set), so a group member added by full name can view the group, as any authenticated user, but not edit it.
     */
    @Test
    @DisabledOnOs(OS.WINDOWS)
    void createGroupFullName() {
        final String group = createGroupAsJanne( "Janne Jalkanen" );

        loginAndViewGroup( group );
        final EditGroupPage edit = EditGroupPage.open( group );
        edit.editForm().should( not( exist ) );
        Assertions.assertEquals( "Forbidden", edit.title() );
        ViewWikiPage.open( "Main" ).clickOnLogout();
    }

    String createGroupAsJanne( final String member ) {
        final String group = "TestGroup" + System.currentTimeMillis();
        final ViewWikiPage main = ViewWikiPage.open( "Main" );
        Assertions.assertEquals( "G’day (anonymous guest)", main.hoverLoginArea().authenticatedText() );

        main.clickOnLogin().performLogin();
        final GroupPage created = GroupPage.openNewGroup().createGroup( group, member );
        created.groupRow( group ).should( exist.because( "group should have been created " + created.errors() ) )
                                 .shouldHave( text( member ) );
        ViewWikiPage.open( "Main" ).clickOnLogout();

        // anonymous users can't view the group
        final LoginPage login = GroupPage.open( group ).shouldRedirectToLogin();
        Assertions.assertEquals( "JSPWiki: Login", login.title() );
        return group;
    }

    void loginAndViewGroup( final String group ) {
        LoginPage.open().performLogin();
        GroupPage.open( group ).groupRow( group ).should( exist );
    }

}
