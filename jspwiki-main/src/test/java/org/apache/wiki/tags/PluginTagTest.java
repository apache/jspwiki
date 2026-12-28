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
package org.apache.wiki.tags;

import jakarta.servlet.jsp.JspException;
import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.PageContext;
import org.apache.wiki.WikiContext;
import org.apache.wiki.WikiEngine;
import org.apache.wiki.plugin.PluginManager;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.io.IOException;

public class PluginTagTest {

    /** A plugin failure must not echo the underlying exception's message back to the page. */
    @Test
    public void testPluginFailureDoesNotLeakExceptionMessage() throws IOException {
        final PluginManager pm = Mockito.mock( PluginManager.class );
        Mockito.when( pm.parseArgs( Mockito.anyString() ) ).thenThrow( new RuntimeException( "/var/lib/jspwiki/pages/secret-page.txt" ) );

        final WikiEngine engine = Mockito.mock( WikiEngine.class );
        Mockito.when( engine.getManager( PluginManager.class ) ).thenReturn( pm );

        final WikiContext context = Mockito.mock( WikiContext.class );
        Mockito.when( context.getEngine() ).thenReturn( engine );

        final PageContext pageContext = Mockito.mock( PageContext.class );
        Mockito.when( pageContext.getOut() ).thenReturn( Mockito.mock( JspWriter.class ) );

        final PluginTag tag = new PluginTag();
        tag.setPageContext( pageContext );
        tag.m_wikiContext = context;
        tag.setPlugin( "SomePlugin" );
        tag.setArgs( "" );

        final JspException e = Assertions.assertThrows( JspException.class, tag::doEndTag );
        Assertions.assertFalse( e.getMessage().contains( "secret-page" ), e.getMessage() );
    }

}
