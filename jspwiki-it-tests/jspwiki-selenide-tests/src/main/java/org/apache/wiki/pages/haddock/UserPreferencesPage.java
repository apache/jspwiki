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

import com.codeborne.selenide.Selenide;
import org.apache.wiki.pages.Page;
import org.openqa.selenium.By;

/**
 * Actions available on the User Preferences page.
 */
public class UserPreferencesPage implements HaddockPage {

    /** Name of the cookie holding the asserted name. */
    public static final String ASSERTED_NAME_COOKIE = "JSPWikiAssertedName";

    /**
     * Open the user preferences page, on its preferences tab.
     *
     * @return {@link UserPreferencesPage} instance, to allow chaining of actions.
     */
    public static UserPreferencesPage open() {
        return Page.withUrl( Page.baseUrl() + "/UserPreferences.jsp?redirect=Main" ).openAs( new UserPreferencesPage() );
    }

    /**
     * Open the user preferences page, on its profile tab. Only available to authenticated users.
     *
     * @return {@link UserPreferencesPage} instance, to allow chaining of actions.
     */
    public static UserPreferencesPage openProfile() {
        return Page.withUrl( Page.baseUrl() + "/UserPreferences.jsp?redirect=Main&tab=profile" ).openAs( new UserPreferencesPage() );
    }

    /**
     * Returns the asserted name shown on the preferences form.
     *
     * @return the asserted name shown on the preferences form.
     */
    public String assertedName() {
        return Selenide.$( By.id( "assertedName" ) ).getValue();
    }

    /**
     * Saves the preferences with the given asserted name. JSPWiki sets the asserted name cookie and sends the browser to the front page.
     *
     * @param name name to assert.
     * @return {@link ViewWikiPage} instance, to allow chaining of actions.
     */
    public ViewWikiPage assertName( final String name ) {
        Selenide.$( By.id( "assertedName" ) ).val( name );
        HaddockPage.clickAndWaitForNextPage( By.cssSelector( "#preferences button[name='action'][value='setAssertedName']" ) );
        return new ViewWikiPage();
    }

    /**
     * Clears the user preferences, along with the asserted name cookie.
     *
     * @return {@link ViewWikiPage} instance, to allow chaining of actions.
     */
    public ViewWikiPage clearAssertedName() {
        HaddockPage.clickAndWaitForNextPage( By.cssSelector( "#preferences button[name='action'][value='clearAssertedName']" ) );
        return new ViewWikiPage();
    }

    /**
     * Saves the profile of the logged-in user with a new full name. JSPWiki asks for a new password each time the profile is saved.
     *
     * @param fullName new full name.
     * @param currentPassword current password of the user.
     * @param newPassword new password of the user.
     * @return {@link ViewWikiPage} instance, to allow chaining of actions.
     */
    public ViewWikiPage saveProfile( final String fullName, final String currentPassword, final String newPassword ) {
        Selenide.$( By.id( "fullname" ) ).val( fullName );
        Selenide.$( By.id( "password0" ) ).val( currentPassword );
        Selenide.$( By.id( "password" ) ).val( newPassword );
        Selenide.$( By.id( "password2" ) ).val( newPassword );
        HaddockPage.clickAndWaitForNextPage( By.cssSelector( "#editProfile button[name='action'][value='saveProfile']" ) );
        return new ViewWikiPage();
    }

}
