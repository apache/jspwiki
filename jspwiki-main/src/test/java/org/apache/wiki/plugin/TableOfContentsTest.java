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
/*
 * (C) Janne Jalkanen 2005
 *
 */
package org.apache.wiki.plugin;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.apache.wiki.HttpMockFactory;
import org.apache.wiki.TestEngine;
import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.ContextEnum;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.api.exceptions.WikiException;
import org.apache.wiki.api.spi.Wiki;
import org.apache.wiki.pages.PageManager;
import org.apache.wiki.render.RenderingManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 *
 *  @since
 */
public class TableOfContentsTest
{
    TestEngine testEngine = TestEngine.build();

    @AfterEach
    public void tearDown() throws Exception {
        testEngine.getManager( PageManager.class ).deletePage( "Test" );
        testEngine.deleteTestPage( "TestChild" );
        testEngine.deleteTestPage( "Included" );
        testEngine.deleteTestPage( "Secret" );
        testEngine.deleteTestPage( "CircularA" );
        testEngine.deleteTestPage( "CircularB" );
        testEngine.deleteTestPage( "NestedB" );
        testEngine.deleteTestPage( "NestedC" );
    }

    @Test
    public void testHeadingVariables()
        throws Exception
    {
        final String src="[{SET foo=bar}]\n\n[{TableOfContents}]\n\n!!!Heading [{$foo}]";

        testEngine.saveText( "Test", src );

        final String res = testEngine.getI18nHTML( "Test" );

        // FIXME: The <p> should not be here.
        Assertions.assertEquals( "<p><div class=\"toc\">\n<div class=\"collapsebox\">\n"+
                      "<h4 id=\"section-TOC\">Table of Contents</h4>\n"+
                      "<ul>\n"+
                      "<li class=\"toclevel-1\"><a class=\"wikipage\" href=\"#section-Test-HeadingBar\">Heading bar</a></li>\n"+
                      "</ul>\n</div>\n</div>\n\n</p>"+
                      "\n<h2 id=\"section-Test-HeadingBar\" data-wikipage=\"Test\">Heading bar<a class=\"hashlink\" href=\"#section-Test-HeadingBar\">#</a></h2>\n",
                      res );
    }

    @Test
    public void testNumberedItems()
    throws Exception
    {
        final String src="[{SET foo=bar}]\n\n[{INSERT TableOfContents WHERE numbered=true,start=3}]\n\n!!!Heading [{$foo}]\n\n!!Subheading\n\n!Subsubheading";

        testEngine.saveText( "Test", src );

        final String res = testEngine.getI18nHTML( "Test" );

        // FIXME: The <p> should not be here.
        final String expecting = "<p><div class=\"toc\">\n<div class=\"collapsebox\">\n"+
                "<h4 id=\"section-TOC\">Table of Contents</h4>\n"+
                "<ul>\n"+
                "<li class=\"toclevel-1\"><a class=\"wikipage\" href=\"#section-Test-HeadingBar\">3 Heading bar</a></li>\n"+
                "<li class=\"toclevel-2\"><a class=\"wikipage\" href=\"#section-Test-Subheading\">3.1 Subheading</a></li>\n"+
                "<li class=\"toclevel-3\"><a class=\"wikipage\" href=\"#section-Test-Subsubheading\">3.1.1 Subsubheading</a></li>\n"+
                "</ul>\n</div>\n</div>\n\n</p>"+
                "\n<h2 id=\"section-Test-HeadingBar\" data-wikipage=\"Test\">Heading bar<a class=\"hashlink\" href=\"#section-Test-HeadingBar\">#</a></h2>"+
                "\n<h3 id=\"section-Test-Subheading\" data-wikipage=\"Test\">Subheading<a class=\"hashlink\" href=\"#section-Test-Subheading\">#</a></h3>"+
                "\n<h4 id=\"section-Test-Subsubheading\" data-wikipage=\"Test\">Subsubheading<a class=\"hashlink\" href=\"#section-Test-Subsubheading\">#</a></h4>\n";

        Assertions.assertEquals(expecting, res );
    }

    @Test
    public void testNumberedItemsComplex()
    throws Exception
    {
        final String src="[{SET foo=bar}]\n\n[{INSERT TableOfContents WHERE numbered=true,start=3}]\n\n!!!Heading [{$foo}]\n\n!!Subheading\n\n!Subsubheading\n\n!Subsubheading2\n\n!!Subheading2\n\n!Subsubheading3\n\n!!!Heading\n\n!!Subheading3";

        testEngine.saveText( "Test", src );

        final String res = testEngine.getI18nHTML( "Test" );

        // FIXME: The <p> should not be here.
        final String expecting = "<p><div class=\"toc\">\n<div class=\"collapsebox\">\n"+
        "<h4 id=\"section-TOC\">Table of Contents</h4>\n"+
        "<ul>\n"+
        "<li class=\"toclevel-1\"><a class=\"wikipage\" href=\"#section-Test-HeadingBar\">3 Heading bar</a></li>\n"+
        "<li class=\"toclevel-2\"><a class=\"wikipage\" href=\"#section-Test-Subheading\">3.1 Subheading</a></li>\n"+
        "<li class=\"toclevel-3\"><a class=\"wikipage\" href=\"#section-Test-Subsubheading\">3.1.1 Subsubheading</a></li>\n"+
        "<li class=\"toclevel-3\"><a class=\"wikipage\" href=\"#section-Test-Subsubheading2\">3.1.2 Subsubheading2</a></li>\n"+
        "<li class=\"toclevel-2\"><a class=\"wikipage\" href=\"#section-Test-Subheading2\">3.2 Subheading2</a></li>\n"+
        "<li class=\"toclevel-3\"><a class=\"wikipage\" href=\"#section-Test-Subsubheading3\">3.2.1 Subsubheading3</a></li>\n"+
        "<li class=\"toclevel-1\"><a class=\"wikipage\" href=\"#section-Test-Heading\">4 Heading</a></li>\n"+
        "<li class=\"toclevel-2\"><a class=\"wikipage\" href=\"#section-Test-Subheading3\">4.1 Subheading3</a></li>\n"+
        "</ul>\n</div>\n</div>\n\n</p>"+
        "\n<h2 id=\"section-Test-HeadingBar\" data-wikipage=\"Test\">Heading bar<a class=\"hashlink\" href=\"#section-Test-HeadingBar\">#</a></h2>"+
        "\n<h3 id=\"section-Test-Subheading\" data-wikipage=\"Test\">Subheading<a class=\"hashlink\" href=\"#section-Test-Subheading\">#</a></h3>"+
        "\n<h4 id=\"section-Test-Subsubheading\" data-wikipage=\"Test\">Subsubheading<a class=\"hashlink\" href=\"#section-Test-Subsubheading\">#</a></h4>"+
        "\n<h4 id=\"section-Test-Subsubheading2\" data-wikipage=\"Test\">Subsubheading2<a class=\"hashlink\" href=\"#section-Test-Subsubheading2\">#</a></h4>"+
        "\n<h3 id=\"section-Test-Subheading2\" data-wikipage=\"Test\">Subheading2<a class=\"hashlink\" href=\"#section-Test-Subheading2\">#</a></h3>"+
        "\n<h4 id=\"section-Test-Subsubheading3\" data-wikipage=\"Test\">Subsubheading3<a class=\"hashlink\" href=\"#section-Test-Subsubheading3\">#</a></h4>"+
        "\n<h2 id=\"section-Test-Heading\" data-wikipage=\"Test\">Heading<a class=\"hashlink\" href=\"#section-Test-Heading\">#</a></h2>"+
        "\n<h3 id=\"section-Test-Subheading3\" data-wikipage=\"Test\">Subheading3<a class=\"hashlink\" href=\"#section-Test-Subheading3\">#</a></h3>\n";

        Assertions.assertEquals(expecting,
                res );
    }

    @Test
    public void testNumberedItemsComplex2()
    throws Exception
    {
        final String src="[{SET foo=bar}]\n\n[{INSERT TableOfContents WHERE numbered=true,start=3}]\n\n!!Subheading0\n\n!!!Heading [{$foo}]\n\n!!Subheading\n\n!Subsubheading\n\n!Subsubheading2\n\n!!Subheading2\n\n!Subsubheading3\n\n!!!Heading\n\n!!Subheading3";

        testEngine.saveText( "Test", src );

        final String res = testEngine.getI18nHTML( "Test" );

        // FIXME: The <p> should not be here.
        final String expecting = "<p><div class=\"toc\">\n<div class=\"collapsebox\">\n"+
        "<h4 id=\"section-TOC\">Table of Contents</h4>\n"+
        "<ul>\n"+
        "<li class=\"toclevel-2\"><a class=\"wikipage\" href=\"#section-Test-Subheading0\">3.1 Subheading0</a></li>\n"+
        "<li class=\"toclevel-1\"><a class=\"wikipage\" href=\"#section-Test-HeadingBar\">4 Heading bar</a></li>\n"+
        "<li class=\"toclevel-2\"><a class=\"wikipage\" href=\"#section-Test-Subheading\">4.1 Subheading</a></li>\n"+
        "<li class=\"toclevel-3\"><a class=\"wikipage\" href=\"#section-Test-Subsubheading\">4.1.1 Subsubheading</a></li>\n"+
        "<li class=\"toclevel-3\"><a class=\"wikipage\" href=\"#section-Test-Subsubheading2\">4.1.2 Subsubheading2</a></li>\n"+
        "<li class=\"toclevel-2\"><a class=\"wikipage\" href=\"#section-Test-Subheading2\">4.2 Subheading2</a></li>\n"+
        "<li class=\"toclevel-3\"><a class=\"wikipage\" href=\"#section-Test-Subsubheading3\">4.2.1 Subsubheading3</a></li>\n"+
        "<li class=\"toclevel-1\"><a class=\"wikipage\" href=\"#section-Test-Heading\">5 Heading</a></li>\n"+
        "<li class=\"toclevel-2\"><a class=\"wikipage\" href=\"#section-Test-Subheading3\">5.1 Subheading3</a></li>\n"+
        "</ul>\n</div>\n</div>\n\n</p>"+
        "\n<h3 id=\"section-Test-Subheading0\" data-wikipage=\"Test\">Subheading0<a class=\"hashlink\" href=\"#section-Test-Subheading0\">#</a></h3>"+
        "\n<h2 id=\"section-Test-HeadingBar\" data-wikipage=\"Test\">Heading bar<a class=\"hashlink\" href=\"#section-Test-HeadingBar\">#</a></h2>"+
        "\n<h3 id=\"section-Test-Subheading\" data-wikipage=\"Test\">Subheading<a class=\"hashlink\" href=\"#section-Test-Subheading\">#</a></h3>"+
        "\n<h4 id=\"section-Test-Subsubheading\" data-wikipage=\"Test\">Subsubheading<a class=\"hashlink\" href=\"#section-Test-Subsubheading\">#</a></h4>"+
        "\n<h4 id=\"section-Test-Subsubheading2\" data-wikipage=\"Test\">Subsubheading2<a class=\"hashlink\" href=\"#section-Test-Subsubheading2\">#</a></h4>"+
        "\n<h3 id=\"section-Test-Subheading2\" data-wikipage=\"Test\">Subheading2<a class=\"hashlink\" href=\"#section-Test-Subheading2\">#</a></h3>"+
        "\n<h4 id=\"section-Test-Subsubheading3\" data-wikipage=\"Test\">Subsubheading3<a class=\"hashlink\" href=\"#section-Test-Subsubheading3\">#</a></h4>"+
        "\n<h2 id=\"section-Test-Heading\" data-wikipage=\"Test\">Heading<a class=\"hashlink\" href=\"#section-Test-Heading\">#</a></h2>"+
        "\n<h3 id=\"section-Test-Subheading3\" data-wikipage=\"Test\">Subheading3<a class=\"hashlink\" href=\"#section-Test-Subheading3\">#</a></h3>\n";

        Assertions.assertEquals(expecting,
                     res );
    }

    @Test
    public void testNumberedItemsWithPrefix()
    throws Exception
    {
        final String src="[{SET foo=bar}]\n\n[{INSERT TableOfContents WHERE numbered=true,start=3,prefix=FooBar-}]\n\n!!!Heading [{$foo}]\n\n!!Subheading\n\n!Subsubheading";

        testEngine.saveText( "Test", src );

        final String res = testEngine.getI18nHTML( "Test" );

        // FIXME: The <p> should not be here.
        final String expecting = "<p><div class=\"toc\">\n<div class=\"collapsebox\">\n"+
        "<h4 id=\"section-TOC\">Table of Contents</h4>\n"+
        "<ul>\n"+
        "<li class=\"toclevel-1\"><a class=\"wikipage\" href=\"#section-Test-HeadingBar\">FooBar-3 Heading bar</a></li>\n"+
        "<li class=\"toclevel-2\"><a class=\"wikipage\" href=\"#section-Test-Subheading\">FooBar-3.1 Subheading</a></li>\n"+
        "<li class=\"toclevel-3\"><a class=\"wikipage\" href=\"#section-Test-Subsubheading\">FooBar-3.1.1 Subsubheading</a></li>\n"+
        "</ul>\n</div>\n</div>\n\n</p>"+
        "\n<h2 id=\"section-Test-HeadingBar\" data-wikipage=\"Test\">Heading bar<a class=\"hashlink\" href=\"#section-Test-HeadingBar\">#</a></h2>"+
        "\n<h3 id=\"section-Test-Subheading\" data-wikipage=\"Test\">Subheading<a class=\"hashlink\" href=\"#section-Test-Subheading\">#</a></h3>"+
        "\n<h4 id=\"section-Test-Subsubheading\" data-wikipage=\"Test\">Subsubheading<a class=\"hashlink\" href=\"#section-Test-Subsubheading\">#</a></h4>\n";

        Assertions.assertEquals(expecting, res );
    }

    /**
     *  Tests BugTableOfContentsCausesHeapdump
     *
     * @throws Exception
     */
    @Test
    public void testSelfReference()
        throws Exception
    {
        final String src = "!!![{TableOfContents}]";

        testEngine.saveText( "Test", src );

        final String res = testEngine.getI18nHTML( "Test" );

        Assertions.assertTrue( res.indexOf("Table of Contents") != -1 );
    }

    @Test
    public void testHTML()
        throws Exception
    {
        final String src = "[{TableOfContents}]\n\n!<i>test</i>";

        testEngine.saveText( "Test", src );

        final String res = testEngine.getI18nHTML( "Test" );

        Assertions.assertEquals( -1, res.indexOf("<i>"), "<i>" ); // Check that there is no HTML left
        Assertions.assertEquals( -1, res.indexOf("</i>"), "</i>" ); // Check that there is no HTML left
    }

    @Test
    public void testInsertedPageHeadingsAreListed() throws Exception {
        final String included = "!!!Included Heading\n\nSome text.\n\n[{ALLOW view Anonymous}]";
        testEngine.saveText( "Included", included );

        final String src = "[{TableOfContents}]\n\n[{InsertPage page='Included'}]";
        testEngine.saveText( "Test", src );

        final String res = testEngine.getI18nHTML( "Test" );

        Assertions.assertTrue( res.contains( "href=\"#section-Included-IncludedHeading\"" ), res );
        Assertions.assertTrue( res.contains( "id=\"section-Included-IncludedHeading\"" ), res );
    }

    @Test
    public void testSimilarNames() throws WikiException
    {
        final String src = "[{TableOfContents}]\n\n!Test\n\n!Test\n\n";

        testEngine.saveText( "Test", src );

        final String res = testEngine.getI18nHTML( "Test" );

        Assertions.assertTrue( res.indexOf(  "id=\"section-Test-Test\"" ) != -1, "Final HTML 1" );
        Assertions.assertTrue( res.indexOf(  "id=\"section-Test-Test-2\"" ) != -1, "Final HTML 2" );
        Assertions.assertTrue( res.indexOf( "#section-Test-Test" ) != -1, "First test" );
        Assertions.assertTrue( res.indexOf( "#section-Test-Test-2" ) != -1, "2nd test" );
    }

    /** A preview renders text that is not saved yet, and the table of contents has to list its headings. */
    @Test
    public void testHeadingsOfTheRenderedTextAreListedNotThoseOfTheSavedPage() throws Exception {
        testEngine.saveText( "Test", "[{TableOfContents}]\n\n!!!Alpha\n" );
        final Context context = Wiki.context().create( testEngine, testEngine.getManager( PageManager.class ).getPage( "Test" ) );

        final String res = testEngine.getManager( RenderingManager.class )
                                     .textToHTML( context, "[{TableOfContents}]\n\n!!!Alpha\n\n!!!Beta\n" );

        Assertions.assertTrue( res.contains( "<a class=\"wikipage\" href=\"#section-Test-Alpha\">Alpha</a>" ), "Alpha in the list" );
        Assertions.assertTrue( res.contains( "<a class=\"wikipage\" href=\"#section-Test-Beta\">Beta</a>" ), "Beta in the list" );
    }

    /** Rendering a text must leave no trace in the context, whichever text was rendered before. */
    @Test
    public void testRenderedTextIsNotKeptInTheContext() throws Exception {
        testEngine.saveText( "Test", "!!!Alpha\n" );
        final Context context = Wiki.context().create( testEngine, testEngine.getManager( PageManager.class ).getPage( "Test" ) );

        testEngine.getManager( RenderingManager.class ).textToHTML( context, "!!!Beta\n" );

        Assertions.assertNull( context.getVariable( Context.VAR_RENDERED_TEXT ) );
    }

    /** The headings of a page inserted before the table of contents are listed too, wherever in the page it was inserted. */
    @Test
    public void testTableOfContentsListsHeadingsOfAPageInsertedBeforeIt() throws Exception {
        testEngine.saveText( "TestChild", "!!!ChildHeading\n" );
        testEngine.saveText( "Test", "[{InsertPage page='TestChild'}]\n\n[{TableOfContents}]\n\n!!!ParentHeading\n" );

        final String res = testEngine.getI18nHTML( "Test" );

        Assertions.assertTrue( res.contains( "<a class=\"wikipage\" href=\"#section-Test-ParentHeading\">ParentHeading</a>" ), "parent in the list" );
        Assertions.assertTrue( res.contains( "<a class=\"wikipage\" href=\"#section-TestChild-ChildHeading\">" ), "child in the list" );
    }

    /** A page the current user cannot view must not leak its heading titles into the including page's table of contents. */
    @Test
    public void testInsertedPageHeadingsNotLeakedWithoutViewPermission() throws Exception {
        testEngine.saveText( "Secret", "[{ALLOW view Admin}]\n!!!SecretHeading\n" );
        testEngine.saveText( "Test", "[{TableOfContents}]\n\n[{InsertPage page='Secret'}]\n\n!!!PublicHeading\n" );

        final String res = testEngine.getI18nHTML( "Test" );

        Assertions.assertFalse( res.contains( "SecretHeading" ), res );
        Assertions.assertTrue( res.contains( "<a class=\"wikipage\" href=\"#section-Test-PublicHeading\">PublicHeading</a>" ), res );
    }

    /** A circular include with a table of contents present must terminate, and list exactly the headings that are actually rendered. */
    @Test
    public void testCircularIncludeWithTableOfContentsDoesNotLoopOrDuplicateBeyondTheActualRender() throws Exception {
        testEngine.saveText( "CircularA", "[{TableOfContents}]\n\n!!!HeadingA\n\n[{InsertPage page='CircularB'}]" );
        testEngine.saveText( "CircularB", "!!!HeadingB\n\n[{InsertPage page='CircularA'}]" );

        final String res = testEngine.getI18nHTML( "CircularA" );

        Assertions.assertTrue( res.contains( "Circular reference" ), res );

        final int tocEnd = res.indexOf( "</div>\n</div>\n\n</p>" );
        final String tocPart = res.substring( 0, tocEnd );
        final String bodyPart = res.substring( tocEnd );

        final int renderedHeadingACount = StringUtils.countMatches( bodyPart, "<h2 id=\"section-CircularA-HeadingA\"" );
        final int listedHeadingACount = StringUtils.countMatches( tocPart, "href=\"#section-CircularA-HeadingA\">HeadingA</a>" );
        final int renderedHeadingBCount = StringUtils.countMatches( bodyPart, "<h2 id=\"section-CircularB-HeadingB\"" );
        final int listedHeadingBCount = StringUtils.countMatches( tocPart, "href=\"#section-CircularB-HeadingB\">HeadingB</a>" );

        Assertions.assertEquals( 2, renderedHeadingACount, "HeadingA is rendered by CircularA itself and once more via CircularB's include before the circular reference is caught: " + res );
        Assertions.assertEquals( 2, listedHeadingACount, "the table of contents must list exactly as many occurrences of HeadingA as are actually rendered: " + res );
        Assertions.assertEquals( 1, renderedHeadingBCount, "HeadingB is rendered once, via CircularA's include of CircularB: " + res );
        Assertions.assertEquals( 1, listedHeadingBCount, "the table of contents must list exactly as many occurrences of HeadingB as are actually rendered: " + res );
    }

    /** A page inserted inside another inserted page must still surface its headings, each scan cleaning up its own listener. */
    @Test
    public void testDoublyNestedIncludeListsAllHeadings() throws Exception {
        testEngine.saveText( "NestedC", "!!!HeadingC\n" );
        testEngine.saveText( "NestedB", "!!!HeadingB\n\n[{InsertPage page='NestedC'}]" );
        testEngine.saveText( "Test", "[{TableOfContents}]\n\n[{InsertPage page='NestedB'}]\n\n!!!HeadingA\n" );

        final String res = testEngine.getI18nHTML( "Test" );

        Assertions.assertTrue( res.contains( "<a class=\"wikipage\" href=\"#section-Test-HeadingA\">HeadingA</a>" ), res );
        Assertions.assertTrue( res.contains( "<a class=\"wikipage\" href=\"#section-NestedB-HeadingB\">HeadingB</a>" ), res );
        Assertions.assertTrue( res.contains( "<a class=\"wikipage\" href=\"#section-NestedC-HeadingC\">HeadingC</a>" ), res );
    }

    /** The headings of content past {@code maxlength} must not be listed, since that content is never actually rendered. */
    @Test
    public void testMaxlengthTruncatesTheHeadingsSeenByTheTableOfContents() throws Exception {
        testEngine.saveText( "Included", "Some leading text.\n\n!!!IncludedHeading\n" );
        testEngine.saveText( "Test", "[{TableOfContents}]\n\n[{InsertPage page='Included' maxlength='10'}]" );

        final String res = testEngine.getI18nHTML( "Test" );

        Assertions.assertFalse( res.contains( "IncludedHeading" ), res );
    }

    /** When {@code maxlength} cuts off mid-heading, the TOC's anchor link must still point to the heading id that is actually rendered. */
    @Test
    public void testMaxlengthTruncatingMidHeadingKeepsTheTocLinkInSyncWithTheRenderedHeadingId() throws Exception {
        testEngine.saveText( "Included", "!!!IncludedHeading with more words\n" );
        testEngine.saveText( "Test", "[{TableOfContents}]\n\n[{InsertPage page='Included' maxlength='12'}]" );

        final String res = testEngine.getI18nHTML( "Test" );

        final Matcher tocLink = Pattern.compile( "<a class=\"wikipage\" href=\"#(section-Included-[^\"]*)\"" ).matcher( res );
        Assertions.assertTrue( tocLink.find(), res );

        final Matcher renderedHeading = Pattern.compile( "<h2 id=\"(section-Included-[^\"]*)\"" ).matcher( res );
        Assertions.assertTrue( renderedHeading.find(), res );

        Assertions.assertEquals( renderedHeading.group( 1 ), tocLink.group( 1 ), res );
    }

    /** A page hidden behind an already-set {@code show='once'} cookie is not rendered, so its headings must not be listed either. */
    @Test
    public void testShowOnceCookieHidesTheHeadingsSeenByTheTableOfContents() throws Exception {
        testEngine.saveText( "Included", "!!!IncludedHeading\n" );
        testEngine.saveText( "Test", "[{TableOfContents}]\n\n[{InsertPage page='Included' show='once'}]" );

        final HttpServletRequest request = HttpMockFactory.createHttpRequest();
        Mockito.doReturn( new Cookie[] { new Cookie( "JSPWiki.Once.Included", "x" ) } ).when( request ).getCookies();

        final Page page = testEngine.getManager( PageManager.class ).getPage( "Test" );
        final Context context = Wiki.context().create( testEngine, request, page );
        context.setRequestContext( ContextEnum.PAGE_NONE.getRequestContext() );
        final String res = testEngine.getManager( RenderingManager.class ).getHTML( context, page );

        Assertions.assertFalse( res.contains( "IncludedHeading" ), res );
    }

}
