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
import com.codeborne.selenide.SelenideElement;
import org.apache.wiki.pages.Page;
import org.openqa.selenium.By;

/**
 * Actions available on the Edit Group page.
 */
public class EditGroupPage implements HaddockPage {

    /**
     * Open the edit page of a given group.
     *
     * @param group name of the group to edit.
     * @return {@link EditGroupPage} instance, to allow chaining of actions.
     */
    public static EditGroupPage open( final String group ) {
        return Page.withUrl( Page.baseUrl() + "/EditGroup.jsp?group=" + group ).openAs( new EditGroupPage() );
    }

    /**
     * Returns the edit group form.
     *
     * @return the edit group form.
     */
    public SelenideElement editForm() {
        return Selenide.$( By.id( "editGroup" ) );
    }

}
