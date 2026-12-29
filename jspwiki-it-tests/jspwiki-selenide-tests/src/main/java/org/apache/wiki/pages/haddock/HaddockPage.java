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

import org.apache.wiki.pages.Page;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;

import com.codeborne.selenide.Condition;
import com.codeborne.selenide.Selenide;

import java.time.Duration;

public interface HaddockPage extends Page {

    /**
     * Clicks an element that submits a form or follows a link, and waits until the browser has replaced the page holding it,
     * so the next step does not run against the page being left.
     *
     * @param locator element to click.
     */
    static void clickAndWaitForNextPage( final By locator ) {
        final WebElement element = Selenide.$( locator ).toWebElement();
        element.click();
        Selenide.Wait().withTimeout( Duration.ofSeconds( 10L ) ).until( driver -> {
            try {
                return ExpectedConditions.stalenessOf( element ).apply( driver );
            } catch( final WebDriverException e ) {
                return true; // the browser has already replaced the document the element belonged to
            }
        } );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    default String wikiTitle() {
        return Selenide.$( "div.pagename a" ).text();
    }
    
    /**
     * {@inheritDoc}
     */
    @Override
    default String wikiPageContent() {
        return Selenide.$( By.className( "page-content" ) ).text();
    }

    /**
     * Ensures the browser has been sent to the login page, which is what JSPWiki does when the user lacks the permission
     * to access the requested page.
     *
     * @return {@link LoginPage} instance, to allow chaining of actions.
     */
    default LoginPage shouldRedirectToLogin() {
        Selenide.$( By.id( "j_username" ) ).should( Condition.exist );
        return new LoginPage();
    }

}
