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

import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.PageContext;
import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.Engine;
import org.apache.wiki.variables.VariableManager;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;


public class VariableTagTest {

    /** A page name containing a quote (allowed since JSPWIKI-630) must not reach a single quoted attribute, e.g. content="...",
     *  as a raw quote. */
    @Test
    public void testPagenameWithApostropheIsEscaped() throws Exception {
        final Engine engine = Mockito.mock( Engine.class );
        final VariableManager variableManager = Mockito.mock( VariableManager.class );
        Mockito.when( engine.getManager( VariableManager.class ) ).thenReturn( variableManager );
        Mockito.when( variableManager.getValue( Mockito.any( Context.class ), Mockito.eq( "pagename" ) ) ).thenReturn( "A'+alert(1)+'" );

        final Context wikiContext = Mockito.mock( Context.class );
        Mockito.when( wikiContext.getEngine() ).thenReturn( engine );

        final JspWriter out = Mockito.mock( JspWriter.class );
        final PageContext pageContext = Mockito.mock( PageContext.class );
        Mockito.when( pageContext.getOut() ).thenReturn( out );

        final VariableTag tag = new VariableTag();
        tag.setPageContext( pageContext );
        tag.m_wikiContext = wikiContext;
        tag.setVar( "pagename" );
        tag.doWikiStartTag();

        final ArgumentCaptor< String > written = ArgumentCaptor.forClass( String.class );
        Mockito.verify( out ).write( written.capture() );
        Assertions.assertEquals( "A&#39;+alert(1)+&#39;", written.getValue() );
    }

}
