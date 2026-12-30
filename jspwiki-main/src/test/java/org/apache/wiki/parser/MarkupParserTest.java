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
package org.apache.wiki.parser;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;


public class MarkupParserTest
{

    @Test
    public void testCleanLink1()
    {
        Assertions.assertEquals( "--CleanLink--", MarkupParser.cleanLink("--CleanLink--") );
    }

    @Test
    public void testCleanLink2()
    {
        Assertions.assertEquals( "CleanLink", MarkupParser.cleanLink("??CleanLink??") );
    }

    @Test
    public void testCleanLink3()
    {
        Assertions.assertEquals( "Clean (link)", MarkupParser.cleanLink("Clean (link)") );
    }

    @Test
    public void testCleanLinkKeepsSuperscriptDigits()
    {
        Assertions.assertEquals( "Metre\u00b2", MarkupParser.cleanLink( "Metre\u00b2" ) );
        Assertions.assertEquals( "Metre\u00b3", MarkupParser.cleanLink( "[Metre\u00b3]" ) );
    }

    @Test
    public void testCleanLinkKeepsApostrophe()
    {
        Assertions.assertEquals( "Sandy's Bar", MarkupParser.cleanLink( "Sandy's Bar" ) );
        Assertions.assertEquals( "O'Brien", MarkupParser.cleanLink( "O'Brien" ) );
    }

    @Test
    public void testMakeErrorEscapesHtml()
    {
        // Error messages are rendered with output escaping disabled, so makeError must
        // neutralize markup carried in e.g. plugin exception messages.
        final String text = MarkupParser.makeError( "Faulty pattern <img src=x onerror=alert(1)>" ).getText();
        Assertions.assertEquals( "Faulty pattern &lt;img src=x onerror=alert(1)&gt;", text );
    }

}
