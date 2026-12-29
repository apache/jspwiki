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
package org.apache.wiki.plugin;

import org.apache.wiki.TestEngine;
import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.api.providers.PageProvider;
import org.apache.wiki.api.spi.Wiki;
import org.apache.wiki.pages.PageManager;
import org.apache.wiki.render.RenderingManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class WeblogArchivePluginTest {

    static TestEngine testEngine = TestEngine.build();

    @AfterAll
    public static void tearDown() throws Exception {
        testEngine.stop();
    }

    /**
     * Checks that the archive cannot be used to probe an ACL-protected blog entry: a month that only has a
     * denied entry must behave exactly as if the blog had no entries in it.
     */
    @Test
    public void testArchiveDoesNotRevealMonthOfAProtectedEntry() throws Exception {
        final WeblogEntryPlugin wep = new WeblogEntryPlugin();
        final String blogEntryPage = wep.getNewEntryPage( testEngine, "SecretWeblog" );
        testEngine.saveText( blogEntryPage, "[{ALLOW view Alice}]\nSecret entry" );
        testEngine.saveText( "SecretWeblog", "[{WeblogArchivePlugin page='SecretWeblog'}]" );

        // an anonymous visitor, who may not view the entry, reads the archive
        final Page page = testEngine.getManager( PageManager.class ).getPage( "SecretWeblog", PageProvider.LATEST_VERSION );
        final Context context = Wiki.context().create( testEngine, page );
        final String res = testEngine.getManager( RenderingManager.class ).getHTML( context, page );

        Assertions.assertFalse( res.contains( "archiveyear" ), res );
    }

}
