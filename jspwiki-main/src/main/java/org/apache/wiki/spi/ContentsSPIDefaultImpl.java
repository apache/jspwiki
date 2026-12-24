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
package org.apache.wiki.spi;

import org.apache.wiki.WikiPage;
import org.apache.wiki.api.core.Attachment;
import org.apache.wiki.api.core.Engine;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.api.providers.WLR;
import org.apache.wiki.api.spi.ContentsSPI;


/**
 * Default implementation for {@link ContentsSPI}
 *
 * @see ContentsSPI
 */
public class ContentsSPIDefaultImpl implements ContentsSPI {

    /**
     * {@inheritDoc}
     */
    @Override
    public Attachment attachment( final Engine engine, final String parentPage, final String fileName ) {
        return new org.apache.wiki.attachment.Attachment( engine, parentPage, fileName );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Page page( final Engine engine, final String name ) {
        return new WikiPage( engine, name );
    }
    
    /**
     * {@inheritDoc}
     */
    @Override
    public Page page( final Engine engine, final WLR locator ) {
        return new WikiPage( engine, locator );
    }

    @Override
    public Attachment attachment(Engine engine, WLR parentPage, String fileName) {
        return new org.apache.wiki.attachment.Attachment( engine, parentPage, fileName );
    }
}
