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
import org.apache.wiki.TestEngine;
import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.spi.Wiki;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import static org.apache.wiki.TestEngine.with;


public class InsertPageTagTest {

    private final TestEngine m_engine = TestEngine.build( with( "jspwiki.cache.enable", "false" ) );

    @AfterEach
    public void tearDown() {
        m_engine.stop();
    }

    /** With checkViewPermission set, a page restricted to a role the visitor doesn't hold must not be inserted,
     *  e.g. a blog comments page transcluded into its entry. */
    @Test
    public void testRestrictedPageIsNotInsertedWhenViewPermissionIsChecked() throws Exception {
        m_engine.saveText( "Viewer", "the page the visitor is looking at" );
        m_engine.saveText( "Secret", "classified content [{ALLOW view Admin}]" );

        final JspWriter out = Mockito.mock( JspWriter.class );
        final InsertPageTag tag = tag( "Secret", out );
        tag.setCheckViewPermission( true );

        tag.doWikiStartTag();

        Mockito.verify( out, Mockito.never() ).print( Mockito.anyString() );
    }

    /** Without checkViewPermission, a restricted page is still inserted regardless of ACL, as template furniture
     *  (LeftMenu, TitleBox, etc.) always has been and needs to keep being. */
    @Test
    public void testRestrictedPageIsInsertedWhenViewPermissionIsNotChecked() throws Exception {
        m_engine.saveText( "Viewer", "the page the visitor is looking at" );
        m_engine.saveText( "Secret", "classified content [{ALLOW view Admin}]" );

        final JspWriter out = Mockito.mock( JspWriter.class );
        final InsertPageTag tag = tag( "Secret", out );

        tag.doWikiStartTag();

        final ArgumentCaptor< String > printed = ArgumentCaptor.forClass( String.class );
        Mockito.verify( out ).print( printed.capture() );
        Assertions.assertTrue( printed.getValue().contains( "classified content" ), printed.getValue() );
    }

    /** A page with no ACL is inserted as before, whether or not the permission check is requested. */
    @Test
    public void testUnrestrictedPageIsInserted() throws Exception {
        m_engine.saveText( "Viewer", "the page the visitor is looking at" );
        m_engine.saveText( "Public", "public content" );

        final JspWriter out = Mockito.mock( JspWriter.class );
        final InsertPageTag tag = tag( "Public", out );
        tag.setCheckViewPermission( true );

        tag.doWikiStartTag();

        final ArgumentCaptor< String > printed = ArgumentCaptor.forClass( String.class );
        Mockito.verify( out ).print( printed.capture() );
        Assertions.assertTrue( printed.getValue().contains( "public content" ), printed.getValue() );
    }

    private InsertPageTag tag( final String insertedPage, final JspWriter out ) {
        final Context context = Wiki.context().create( m_engine, Wiki.contents().page( m_engine, "Viewer" ) );
        final PageContext pageContext = Mockito.mock( PageContext.class );
        Mockito.when( pageContext.getOut() ).thenReturn( out );

        final InsertPageTag tag = new InsertPageTag();
        tag.setPageContext( pageContext );
        tag.m_wikiContext = context;
        tag.setPage( insertedPage );
        return tag;
    }

}
