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
package org.apache.wiki.api.spi;

import org.apache.wiki.api.core.Attachment;
import org.apache.wiki.api.core.Engine;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.api.providers.WLR;


public class ContentsDSL {

    final ContentsSPI contentsSPI;

    ContentsDSL( final ContentsSPI contentsSPI ) {
        this.contentsSPI = contentsSPI;
    }

    /**
     * Creates a new {@link Attachment}. The final name of the attachment will be a synthesis of the parent page name and the file name.
     *
     * @param engine     The Engine which is hosting this attachment.
     * @param parentPage The page which will contain this attachment.
     * @param fileName   The file name for the attachment.
     * @return new {@link Attachment} instance.
     */
    @Deprecated
    public Attachment attachment( final Engine engine, final String parentPage, final String fileName ) {
        return contentsSPI.attachment( engine, parentPage, fileName );
    }
    
     /**
     * Creates a new {@link Attachment}. The final name of the attachment will be a synthesis of the parent page name and the file name.
     *
     * @param engine     The Engine which is hosting this attachment.
     * @param parentPage The page which will contain this attachment.
     * @param fileName   The file name for the attachment.
     * @return new {@link Attachment} instance.
     * @aince 4.0.0
     */
    public Attachment attachment( final Engine engine, final WLR parentPage, final String fileName ) {
        return contentsSPI.attachment( engine, parentPage, fileName );
    }

    /**
     * Creates a {@link Page} instance.
     *
     * @param engine The Engine that owns this page.
     * @param name   The name of the page.
     * @return new {@link Page} instance.
     */
    @Deprecated
    public Page page( final Engine engine, final String name ) {
        return contentsSPI.page( engine, name );
    }
    
    /**
     * Creates a {@link Page} instance.
     *
     * @param engine The Engine that owns this page.
     * @param locator   The name of the page.
     * @return new {@link Page} instance.
     */
    public Page page( final Engine engine, final WLR locator ) {
        return contentsSPI.page( engine, locator );
    }

}
