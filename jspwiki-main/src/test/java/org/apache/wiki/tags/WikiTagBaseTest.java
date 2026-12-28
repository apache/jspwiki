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
import jakarta.servlet.jsp.PageContext;
import org.apache.wiki.api.core.Context;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

public class WikiTagBaseTest {

    /** A failing tag must not echo the underlying exception's message back to the page. */
    @Test
    public void testFailureDoesNotLeakExceptionMessage() {
        final PageContext pageContext = Mockito.mock( PageContext.class );
        Mockito.when( pageContext.getAttribute( Context.ATTR_CONTEXT, PageContext.REQUEST_SCOPE ) )
               .thenReturn( Mockito.mock( Context.class ) );

        final WikiTagBase tag = new WikiTagBase() {
            @Override
            public int doWikiStartTag() {
                throw new RuntimeException( "/var/lib/jspwiki/pages/secret-page.txt" );
            }
        };
        tag.setPageContext( pageContext );

        final JspException e = Assertions.assertThrows( JspException.class, tag::doStartTag );
        Assertions.assertFalse( e.getMessage().contains( "secret-page" ), e.getMessage() );
    }

}
