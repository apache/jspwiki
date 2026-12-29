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
package org.apache.wiki.pages.haddock;

import com.codeborne.selenide.Condition;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.SelenideElement;
import org.apache.wiki.pages.Page;
import org.openqa.selenium.By;

/**
 * Actions available on the Group pages (view and create group), both rendered as the Groups tab of the User Preferences page.
 */
public class GroupPage implements HaddockPage {

    private static final String CREATE_GROUP_FORM = "form[action*='NewGroup.jsp']";

    /**
     * Open the view page of a given group.
     *
     * @param group name of the group to view.
     * @return {@link GroupPage} instance, to allow chaining of actions.
     */
    public static GroupPage open( final String group ) {
        return Page.withUrl( Page.baseUrl() + "/Group.jsp?group=" + group ).openAs( new GroupPage() );
    }

    /**
     * Open the new group page.
     *
     * @return {@link GroupPage} instance, to allow chaining of actions.
     */
    public static GroupPage openNewGroup() {
        return Page.withUrl( Page.baseUrl() + "/NewGroup.jsp" ).openAs( new GroupPage() );
    }

    /**
     * Creates a new group. Once created, JSPWiki sends the browser to the view page of the group.
     *
     * @param group name of the group.
     * @param members members of the group, one per line on the members field.
     * @return {@link GroupPage} instance, to allow chaining of actions.
     */
    public GroupPage createGroup( final String group, final String... members ) {
        Selenide.$( By.cssSelector( CREATE_GROUP_FORM + " #group" ) ).val( group );
        Selenide.$( By.cssSelector( CREATE_GROUP_FORM + " #members" ) ).val( String.join( "\n", members ) );
        HaddockPage.clickAndWaitForNextPage( By.cssSelector( CREATE_GROUP_FORM + " input[type='submit']" ) );
        return this;
    }

    /**
     * Returns the row of the given group on the All Groups table.
     *
     * @param group name of the group.
     * @return the row of the given group on the All Groups table.
     */
    public SelenideElement groupRow( final String group ) {
        return Selenide.$$( By.cssSelector( "table tbody tr" ) ).findBy( Condition.text( group ) );
    }

    /**
     * Returns the error messages shown by the group forms.
     *
     * @return the error messages shown by the group forms.
     */
    public String errors() {
        return Selenide.$$( By.cssSelector( ".alert-danger" ) ).texts().toString();
    }

}
