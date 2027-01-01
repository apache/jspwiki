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
import org.apache.wiki.api.spi.Wiki;
import org.apache.wiki.pages.PageManager;
import org.apache.wiki.parser.JSPWikiMarkupParser;
import org.apache.wiki.parser.MarkupParser;
import org.apache.wiki.parser.WikiDocument;
import org.apache.wiki.render.WikiRenderer;
import org.apache.wiki.render.XHTMLRenderer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.Collection;

public class BugReportHandlerTest {

    TestEngine m_engine = TestEngine.build();

    @AfterEach
    public void tearDown() {
        m_engine.stop();
    }

    private String translate( final String src ) throws IOException {
        final Context context = Wiki.context().create( m_engine, Wiki.contents().page( m_engine, "TestPage" ) );
        final MarkupParser p = new JSPWikiMarkupParser( context, new StringReader( src ) );
        final WikiDocument dom = p.parse();
        final WikiRenderer r = new XHTMLRenderer( context, dom );
        return r.getString();
    }

    /**
     * The "page" parameter used to reach the markup parser unsanitized (only the title went through
     * MarkupParser.cleanLink()), so a crafted page name could carry '[' and '{' into a real page name,
     * which other code (e.g. AbstractReferralPlugin rendering a referrer list) would later parse as wikitext.
     */
    @Test
    public void testPageParameterIsCleaned() throws Exception {
        final String src = "[{BugReportHandler title='a' page='x][{ALLOW edit All}][y' description='See [Policy]'}]";
        translate( src );

        final Collection< Page > pages = m_engine.getManager( PageManager.class ).getAllPages();
        final boolean anyPageStillHasBrackets = pages.stream().anyMatch( pg -> pg.getName().indexOf( '[' ) != -1 || pg.getName().indexOf( '{' ) != -1 );
        Assertions.assertFalse( anyPageStillHasBrackets, "a created page name must not contain '[' or '{'" );

        final String expectedPrefix = MarkupParser.cleanLink( "x][{ALLOW edit All}][y" );
        final boolean createdCleanedPage = pages.stream().anyMatch( pg -> pg.getName().startsWith( expectedPrefix ) );
        Assertions.assertTrue( createdCleanedPage, "expected a page created from the cleaned base name '" + expectedPrefix + "'" );
    }

    /** A plain, legitimate page-name prefix must still be used as-is (no unwanted characters stripped). */
    @Test
    public void testOrdinaryPageParameterIsUnaffected() throws Exception {
        final String src = "[{BugReportHandler title='Report' page='MyPrefix' description='d'}]";
        translate( src );

        final Page page = m_engine.getManager( PageManager.class ).getPage( "MyPrefixReport" );
        Assertions.assertNotNull( page, "expected page 'MyPrefixReport' to be created" );
    }

}
