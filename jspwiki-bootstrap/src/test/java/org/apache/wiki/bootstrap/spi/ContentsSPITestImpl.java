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
package org.apache.wiki.bootstrap.spi;

import org.apache.wiki.api.core.Attachment;
import org.apache.wiki.api.core.Engine;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.api.providers.WLR;
import org.apache.wiki.api.spi.ContentsSPI;


public class ContentsSPITestImpl implements ContentsSPI {

    @Override
    public Attachment attachment( final Engine engine, final String parentPage, final String fileName ) {
        return null;
    }

    @Override
    public Page page( final Engine engine, final String name ) {
        return null;
    }

    @Override
    public Page page(Engine engine, WLR locator) {
        return null;
    }

    @Override
    public Attachment attachment(Engine engine, WLR parentPage, String fileName) {
        return null;
    }

}
