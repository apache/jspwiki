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

import org.apache.wiki.HttpMockFactory;
import org.apache.wiki.TestEngine;
import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.exceptions.PluginException;
import org.apache.wiki.api.spi.Wiki;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.text.SimpleDateFormat;

import static org.apache.wiki.TestEngine.with;

class ReferringPagesPluginTest  {

    static TestEngine engine = TestEngine.build( with( "jspwiki.breakTitleWithSpaces", "false" ),
                                                 with( "jspwiki.cache.enable", "false" ) );
    static PluginManager manager = engine.getManager( PluginManager.class );
    Context context;

    @BeforeEach
    void setUp() throws Exception {
        engine.saveText( "TestPage", "Reference to [Foobar]." );
        engine.saveText( "Foobar", "Reference to [TestPage]." );
        engine.saveText( "Foobar2", "Reference to [TestPage]." );
        engine.saveText( "Foobar3", "Reference to [TestPage]." );
        engine.saveText( "Foobar4", "Reference to [TestPage]." );
        engine.saveText( "Foobar5", "Reference to [TestPage]." );
        engine.saveText( "Foobar6", "Reference to [TestPage]." );
        engine.saveText( "Foobar7", "Reference to [TestPage]." );

        context = Wiki.context().create( engine, HttpMockFactory.createHttpRequest(), Wiki.contents().page( engine, "TestPage" ) );
    }

    @AfterEach
    void tearDown() {
        engine.deleteTestPage( "TestPage" );
        engine.deleteTestPage( "Foobar" );
        engine.deleteTestPage( "Foobar2" );
        engine.deleteTestPage( "Foobar3" );
        engine.deleteTestPage( "Foobar4" );
        engine.deleteTestPage( "Foobar5" );
        engine.deleteTestPage( "Foobar6" );
        engine.deleteTestPage( "Foobar7" );
    }

    private String mkLink( final String page ) {
        return mkFullLink( page, page );
    }

    private String mkFullLink( final String page, final String link ) {
        return "<a class=\"wikipage\" href=\"/test/Wiki.jsp?page="+link+"\">"+page+"</a>";
    }

    @Test
    void testSingleReferral() throws Exception {
        final Context context2 = Wiki.context().create( engine, Wiki.contents().page(engine, "Foobar") );
        final String res = manager.execute( context2, "{INSERT org.apache.wiki.plugin.ReferringPagesPlugin WHERE max=5}");
        Assertions.assertEquals( mkLink( "TestPage" )+"<br />", res );
    }

    @Test
    void testMaxReferences() throws Exception {
        final String res = manager.execute( context, "{INSERT org.apache.wiki.plugin.ReferringPagesPlugin WHERE max=5}");
        int count = 0;
        int index = -1;

        // Count the number of hyperlinks.  We could check their  correctness as well, though.
        while( ( index = res.indexOf( "<a", index + 1  ) ) != -1 ) {
            count++;
        }

        // there is one extra "<a" in the result
        Assertions.assertEquals( 5 + 1, count );

        final String expected = ">...and 2 more</a>";
        count =0;
        while( ( index = res.indexOf( expected,index + 1 ) ) != -1 ) {
            count++;
        }
        Assertions.assertEquals(1, count, "End");
    }

    @Test
    void testReferenceWidth() throws Exception {
        final Context context2 = Wiki.context().create( engine, Wiki.contents().page(engine, "Foobar") );
        final String res = manager.execute( context2, "{INSERT org.apache.wiki.plugin.ReferringPagesPlugin WHERE maxwidth=5}");
        Assertions.assertEquals( mkFullLink( "TestP...", "TestPage" )+"<br />", res );
    }

    @Test
    void testInclude() throws Exception {
        final String res = manager.execute( context, "{ReferringPagesPlugin include='*7'}" );

        Assertions.assertTrue( res.contains( "Foobar7" ), "7" );
        Assertions.assertEquals( res.indexOf( "Foobar6" ), -1, "6" );
        Assertions.assertEquals( res.indexOf( "Foobar5" ), -1, "5" );
        Assertions.assertEquals( res.indexOf( "Foobar4" ), -1, "4" );
        Assertions.assertEquals( res.indexOf( "Foobar3" ), -1, "3" );
        Assertions.assertEquals( res.indexOf( "Foobar2" ), -1, "2" );
    }

    @Test
    void testExclude() throws Exception {
        final String res = manager.execute( context, "{ReferringPagesPlugin exclude='*'}" );
        Assertions.assertEquals( "...nobody", res );
    }

    @Test
    void testExclude2() throws Exception {
        final String res = manager.execute( context, "{ReferringPagesPlugin exclude='*7'}" );
        Assertions.assertEquals( res.indexOf( "Foobar7" ), -1 );
    }

    @Test
    void testExclude3() throws Exception {
        final String res = manager.execute( context, "{ReferringPagesPlugin exclude='*7,*5,*4'}" );

        Assertions.assertEquals( res.indexOf( "Foobar7" ), -1, "7" );
        Assertions.assertTrue( res.contains( "Foobar6" ), "6" );
        Assertions.assertEquals( res.indexOf( "Foobar5" ), -1, "5" );
        Assertions.assertFalse( res.contains( "Foobar4" ), "4" );
        Assertions.assertTrue( res.contains( "Foobar3" ), "3" );
        Assertions.assertTrue( res.contains( "Foobar2" ), "2" );
    }

    @Test
    void testCount() throws Exception {
        String result = manager.execute(context, "{ReferringPagesPlugin show=count}");
        Assertions.assertEquals("7",result);

        result = manager.execute(context, "{ReferringPagesPlugin,exclude='*7',show=count}");
        Assertions.assertEquals("6",result);

        result = manager.execute(context, "{ReferringPagesPlugin,exclude='*7',show=count,showLastModified=true}");
        final String numberResult=result.substring(0,result.indexOf(" "));
        Assertions.assertEquals("6",numberResult);

        final String dateString = result.substring(result.indexOf("(")+1,result.indexOf(")"));
        // the date should be parseable:
        final SimpleDateFormat df = new SimpleDateFormat( "HH:mm:ss dd-MMM-yyyy zzz", HttpMockFactory.createHttpRequest().getLocale() );
        df.parse(dateString);

        // test if the proper exception is thrown:
        final String expectedExceptionString = "showLastModified=true is only valid if show=count is also specified";
        String exceptionString = null;
        try {
            manager.execute(context, "{ReferringPagesPlugin,showLastModified=true}");
        } catch ( final PluginException pe ) {
            exceptionString = pe.getMessage();
        }

        Assertions.assertEquals( expectedExceptionString, exceptionString );
    }

    @Test
    void testShowExcerpt() throws Exception {
        final Context context2 = Wiki.context().create( engine, Wiki.contents().page( engine, "Foobar" ) );
        final String res = manager.execute( context2, "{INSERT org.apache.wiki.plugin.ReferringPagesPlugin WHERE showExcerpt=true}" );

        Assertions.assertTrue( res.contains( mkLink( "TestPage" ) ), "link" );
        Assertions.assertTrue( res.contains( "Reference to" ), "excerpt" );
    }

    @Test
    void testShowExcerptLength() throws Exception {
        final String res = manager.execute( context, "{ReferringPagesPlugin showExcerpt=true,excerptLength=10,include='Foobar'}" );

        Assertions.assertTrue( res.contains( "Reference ..." ), "excerpt truncated to 10 chars" );
        Assertions.assertFalse( res.contains( "TestPage]." ), "excerpt does not run past the truncation length" );
    }

    @Test
    void testShowExcerptRejectsNonPositiveExcerptLength() throws Exception {
        final String resZero = manager.execute( context, "{ReferringPagesPlugin showExcerpt=true,excerptLength=0,include='Foobar'}" );
        final String resNegative = manager.execute( context, "{ReferringPagesPlugin showExcerpt=true,excerptLength=-5,include='Foobar'}" );

        Assertions.assertTrue( resZero.contains( "Reference to" ), resZero );
        Assertions.assertTrue( resNegative.contains( "Reference to" ), resNegative );
    }

    @Test
    void testShowExcerptDoesNotCutHtmlEntityInHalf() throws Exception {
        // Overwrites the content of an already-referring fixture page rather than adding a new one: ReferenceManager's
        // referrer index is never told about engine.deleteTestPage()'s raw file removal, so a brand new referring page
        // would keep inflating the referrer count of TestPage for the rest of this test class.
        engine.saveText( "Foobar2", "AB&CDEF padding padding padding padding. Reference to [TestPage]." );

        final String res = manager.execute( context, "{ReferringPagesPlugin showExcerpt=true,excerptLength=4,include='Foobar2'}" );
        Assertions.assertTrue( res.contains( "AB&amp;C..." ), res );
    }

    @Test
    void testShowExcerptEscapesWikiMarkupInsteadOfRenderingIt() throws Exception {
        engine.saveText( "Foobar2", "Reference to [TestPage]. __bold__ and [{INSERT CurrentTimePlugin}] in the body." );

        final String res = manager.execute( context, "{ReferringPagesPlugin showExcerpt=true,include='Foobar2'}" );
        Assertions.assertTrue( res.contains( "__bold__" ), res );
        Assertions.assertFalse( res.contains( "<b>bold</b>" ), res );
        Assertions.assertTrue( res.contains( "INSERT" ), res );
        Assertions.assertTrue( res.contains( "CurrentTimePlugin" ), res );
    }

    @Test
    void testColumns() throws Exception {
        final String columnsWithLists = manager.execute( context, "{ReferringPagesPlugin columns=2 before='#' after='\\n'}" );
        Assertions.assertTrue( columnsWithLists.startsWith( "<div style=\"columns:2;-moz-columns:2;-webkit-columns:2;\"><ol><li>" ) );

        final String columnsWithoutLists = manager.execute( context, "{ReferringPagesPlugin columns=2}" );
        Assertions.assertTrue( columnsWithoutLists.startsWith( "<div style=\"columns:2;-moz-columns:2;-webkit-columns:2;\"><a class=\"wikipage\" href=\"/test/Wiki.jsp?page=Foobar\">Foobar</a><br /><a" ) );
    }

}
