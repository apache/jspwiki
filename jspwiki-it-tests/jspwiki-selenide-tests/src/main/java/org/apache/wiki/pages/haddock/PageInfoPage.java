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

import java.time.Duration;

/**
 * Actions available on the Page Info page.
 */
public class PageInfoPage implements HaddockPage {

    /**
     * Open the info page of a given wiki page.
     *
     * @param pageName Wiki page name.
     * @return {@link PageInfoPage} instance, to allow chaining of actions.
     */
    public static PageInfoPage open( final String pageName ) {
        return Page.withUrl( Page.baseUrl() + "/PageInfo.jsp?page=" + pageName ).openAs( new PageInfoPage() );
    }

    /**
     * Renames the page. Once renamed, JSPWiki sends the browser to the view page of the renamed page.
     *
     * @param newName new name of the page.
     * @return {@link ViewWikiPage} instance, to allow chaining of actions.
     */
    public ViewWikiPage renameTo( final String newName ) {
        Selenide.$( By.name( "renameto" ) ).val( newName );
        HaddockPage.clickAndWaitForNextPage( By.name( "rename" ) );
        return new ViewWikiPage();
    }

    /**
     * Returns the delete entire page button, only rendered for users allowed to delete the page.
     *
     * @return the delete entire page button.
     */
    public SelenideElement deleteButton() {
        return Selenide.$( By.id( "delete-all" ) );
    }

    /**
     * Deletes the page, confirming the deletion on the modal dialog. Once deleted, JSPWiki sends the browser to the view page,
     * which now invites to create the page.
     *
     * @return {@link ViewWikiPage} instance, to allow chaining of actions.
     */
    public ViewWikiPage deletePage() {
        final By confirm = By.cssSelector( ".modal.active .btn-success" );
        // the confirmation dialog is attached a little after the load event; until then, a click submits the form straight away
        Selenide.Wait().withTimeout( Duration.ofSeconds( 10L ) ).until( driver -> Boolean.TRUE.equals( Selenide.executeJavaScript(
            "var events = arguments[0].retrieve( 'events' ); return !!( events && events.click );", deleteButton() ) ) );
        deleteButton().click();
        Selenide.$( confirm ).shouldBe( Condition.visible, Duration.ofSeconds( 1L ) );
        HaddockPage.clickAndWaitForNextPage( confirm );
        return new ViewWikiPage();
    }

}
