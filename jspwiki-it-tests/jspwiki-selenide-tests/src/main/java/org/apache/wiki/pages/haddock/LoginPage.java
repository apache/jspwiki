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
import org.apache.wiki.its.environment.Env;
import org.apache.wiki.pages.Page;
import org.openqa.selenium.By;

/**
 * Actions available on the Login page.
 */
public class LoginPage implements HaddockPage {

    /**
     * Open the login page.
     *
     * @return {@link LoginPage} instance, to allow chaining of actions.
     */
    public static LoginPage open() {
        return Page.withUrl( Page.baseUrl() + "/Login.jsp" ).openAs( new LoginPage() );
    }

    /**
     * Open the login page on its register tab.
     *
     * @return {@link LoginPage} instance, to allow chaining of actions.
     */
    public static LoginPage openRegistration() {
        return Page.withUrl( Page.baseUrl() + "/Login.jsp?tab=register" ).openAs( new LoginPage() );
    }

    /**
     * Registers a new user. Once the profile is saved, JSPWiki logs the new user in and sends them to the front page.
     *
     * @param loginName login name of the new user.
     * @param password password of the new user.
     * @param fullName full name of the new user.
     * @return {@link ViewWikiPage} instance, to allow chaining of actions.
     */
    public ViewWikiPage register( final String loginName, final String password, final String fullName ) {
        Selenide.$( By.id( "loginname" ) ).val( loginName );
        Selenide.$( By.id( "password" ) ).val( password );
        Selenide.$( By.id( "password2" ) ).val( password );
        Selenide.$( By.id( "fullname" ) ).val( fullName );
        Selenide.$( By.id( "email" ) ).val( loginName + "@example.com" );
        HaddockPage.clickAndWaitForNextPage( By.cssSelector( "#editProfile button[name='action'][value='saveProfile']" ) );
        return new ViewWikiPage();
    }

    /**
     * Logs in using Admin username and password.
     *
     * @return {@link ViewWikiPage} instance, to allow chaining of actions.
     */
    public ViewWikiPage performLoginAsAdmin() {
        return performLogin( Env.LOGIN_ADMIN_USERNAME, Env.LOGIN_ADMIN_PASSWORD );
    }

    /**
     * Logs in using Janne username and password.
     *
     * @return {@link ViewWikiPage} instance, to allow chaining of actions.
     */
    public ViewWikiPage performLogin() {
        return performLogin( Env.LOGIN_JANNE_USERNAME, Env.LOGIN_JANNE_PASSWORD );
    }

    /**
     * Logs in using the supplied username and password.
     *
     * @param login user login.
     * @param password user password.
     * @return {@link ViewWikiPage} instance, to allow chaining of actions.
     */
    public ViewWikiPage performLogin(final String login, final String password ) {
        Selenide.$( By.id( "j_username" ) ).val( login );
        Selenide.$( By.id( "j_password" ) ).val( password );
        // the page that comes next, the view page or the login page again, is a different one: wait for it to load
        HaddockPage.clickAndWaitForNextPage( By.name( "submitlogin" ) );

        return new ViewWikiPage();
    }

}
