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
import org.apache.wiki.api.exceptions.WikiException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


public class WeblogPluginTest {

    static TestEngine testEngine = TestEngine.build();

    @AfterAll
    public static void tearDown() throws Exception {
        testEngine.stop();
    }

    @Test
    public void testWeblogEmpty() throws WikiException {
        final String src="[{WeblogPlugin days='90' allowComments='true'}]";
        testEngine.saveText( "Test1", src );

        final String res = testEngine.getI18nHTML( "Test1" );
        Assertions.assertEquals( "<div class=\"weblog\">\n</div>\n\n", res );
    }

    @Test
    public void testWeblogEntries() throws WikiException {
        final WeblogEntryPlugin wep = new WeblogEntryPlugin();
        testEngine.saveText( wep.getNewEntryPage( testEngine, "Test2" ), "My first blog entry, W00t!" );
        final String src="[{WeblogPlugin days='90' allowComments='true'}]";
        testEngine.saveText( "Test2", src );

        final String res = testEngine.getI18nHTML( "Test2" );
        Assertions.assertTrue( res.startsWith( "<div class=\"weblog\">\n<div class=\"weblogentry\">\n<div class=\"weblogentryheading\">\n" ), res );
        Assertions.assertTrue( res.contains( "<div class=\"weblogentrybody\">\nMy first blog entry, W00t!\n</div>\n" ), res );
    }

    @Test
    public void testWeblogEntriesWithPreviewAndNoTrimming() throws WikiException {
        final WeblogEntryPlugin wep = new WeblogEntryPlugin();
        // preview mantains complete paragraphs, as odds are that should help rendering a more well-formed html
        final String blogEntryPage = wep.getNewEntryPage( testEngine, "Test3" );
        testEngine.saveText( blogEntryPage, "My first blog entry, W00t!" );
        final String src="[{WeblogPlugin days='90' allowComments='true' preview='5'}]";
        testEngine.saveText( "Test3", src );

        final String res = testEngine.getI18nHTML( "Test3" );
        Assertions.assertTrue( res.startsWith( "<div class=\"weblog\">\n<div class=\"weblogentry\">\n<div class=\"weblogentryheading\">\n" ), res );
        Assertions.assertTrue( res.contains( "<div class=\"weblogentrybody\">\nMy first blog entry, W00t! <a href=\"/test/Wiki.jsp?page="+ blogEntryPage + "\">(more)</a>\n</div>\n" ), res );
    }

    @Test
    public void testWeblogEntriesWithPreviewAndTrimming() throws WikiException {
        final WeblogEntryPlugin wep = new WeblogEntryPlugin();
        final String blogEntryPage = wep.getNewEntryPage( testEngine, "Test4" );
        testEngine.saveText( blogEntryPage, "Another blog entry \n \n this time about some serious stuff!" );
        final String src="[{WeblogPlugin days='90' allowComments='true' preview='5'}]";
        testEngine.saveText( "Test4", src );

        final String res = testEngine.getI18nHTML( "Test4" );
        Assertions.assertTrue( res.startsWith( "<div class=\"weblog\">\n<div class=\"weblogentry\">\n<div class=\"weblogentryheading\">\n" ), res );
        Assertions.assertTrue( res.contains( "<div class=\"weblogentrybody\">\nAnother blog entry  <a href=\"/test/Wiki.jsp?page="+ blogEntryPage + "\">(more)</a>\n</div>\n" ), res );
    }

    @Test
    public void testEntryFormatIsEscaped() throws WikiException {
        final WeblogEntryPlugin wep = new WeblogEntryPlugin();
        testEngine.saveText( wep.getNewEntryPage( testEngine, "Test5" ), "Blog entry" );
        // A SimpleDateFormat quoted literal in an author-supplied entryFormat must not be emitted as raw markup.
        final String src = "[{WeblogPlugin days='90' entryFormat=\"'<script>alert(document.cookie)</script>'\"}]";
        testEngine.saveText( "Test5", src );

        final String res = testEngine.getI18nHTML( "Test5" );
        Assertions.assertFalse( res.contains( "<script>" ), res );
        Assertions.assertFalse( res.contains( "<script>alert(document.cookie)</script>" ), res );
    }

    @Test
    public void testAuthorNameIsEscaped() throws WikiException {
        final WeblogEntryPlugin wep = new WeblogEntryPlugin();
        final String blogEntryPage = wep.getNewEntryPage( testEngine, "Test6" );
        // The entry author can be attacker-controlled (asserted-name cookie or account full name) and must not be emitted as raw markup.
        testEngine.saveTextAsAuthor( blogEntryPage, "Blog entry", "<script>alert(document.cookie)</script>" );
        final String src = "[{WeblogPlugin days='90'}]";
        testEngine.saveText( "Test6", src );

        final String res = testEngine.getI18nHTML( "Test6" );
        Assertions.assertFalse( res.contains( "<script>alert(document.cookie)</script>" ), res );
    }

    @Test
    public void testCommentCountIsNotDisclosedWhenCommentsPageIsProtected() throws WikiException {
        final WeblogEntryPlugin wep = new WeblogEntryPlugin();
        final String blogEntryPage = wep.getNewEntryPage( testEngine, "Test7" );
        testEngine.saveText( blogEntryPage, "Entry body" );
        // the comments page can carry a stricter ACL than its blog entry
        final String commentsPage = blogEntryPage.replace( "blogentry", "comments" );
        testEngine.saveText( commentsPage, "[{ALLOW view Admin}]\n!!!A comment" );

        final String src = "[{WeblogPlugin days='90' allowComments='true'}]";
        testEngine.saveText( "Test7", src );

        final String res = testEngine.getI18nHTML( "Test7" );
        // "nc=" carries the guessed comment count on the add-comment link; an anonymous viewer, who
        // may not view the comments page, must not be shown it or the comment count behind it
        Assertions.assertFalse( res.contains( "nc=" ), res );
    }

    @Test
    public void testHeadingPatternNotPolynomial() throws Exception {
        final Field f = WeblogPlugin.class.getDeclaredField( "HEADINGPATTERN" );
        f.setAccessible( true );
        final Pattern headingPattern = ( Pattern )f.get( null );

        // many unterminated "<h1" occurrences used to make the old pattern backtrack quadratically
        final StringBuilder sb = new StringBuilder();
        for( int i = 0; i < 200_000; i++ ) {
            sb.append( "<h1 " );
        }
        final String pathological = sb.toString();

        Assertions.assertTimeoutPreemptively( Duration.ofSeconds( 4 ), () -> headingPattern.matcher( pathological ).find() );

        // the extracted title must still be the content of the first heading up to its own closing tag
        final String html = "<p>intro</p><h2 class=\"x\">My Title</h2><p>body</p><h3>second</h3>";
        final Matcher m = headingPattern.matcher( html );
        Assertions.assertTrue( m.find() );
        Assertions.assertEquals( "My Title", m.group( 2 ) );
    }

}
