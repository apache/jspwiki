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
package org.apache.wiki.rpc.atom;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.wiki.HttpMockFactory;
import org.apache.wiki.TestEngine;
import org.apache.wiki.pages.PageManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

public class AtomAPIServletTest {

    private TestEngine m_engine;

    @BeforeEach
    public void setUp() throws Exception {
        final Properties props = TestEngine.getTestProperties();
        m_engine = new TestEngine( props );
    }

    @AfterEach
    public void tearDown() {
        m_engine.stop();
    }

    private static ServletInputStream toServletInputStream( final String body ) {
        final ByteArrayInputStream in = new ByteArrayInputStream( body.getBytes( StandardCharsets.UTF_8 ) );
        return new ServletInputStream() {
            @Override
            public boolean isFinished() {
                return in.available() == 0;
            }

            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setReadListener( final ReadListener readListener ) {
            }

            @Override
            public int read() throws IOException {
                return in.read();
            }
        };
    }

    private AtomAPIServlet newServlet() throws Exception {
        final AtomAPIServlet servlet = new AtomAPIServlet();
        final Field engineField = AtomAPIServlet.class.getDeclaredField( "m_engine" );
        engineField.setAccessible( true );
        engineField.set( servlet, m_engine );
        return servlet;
    }

    /**
     * A page restricted to a named editor must reject an anonymous Atom POST instead of
     * writing the entry: the servlet must not bypass the edit-permission check that the
     * normal edit JSPs apply.
     */
    @Test
    public void testAnonymousPostIsRejectedOnARestrictedBlog() throws Exception {
        final String blogName = "AtomBlog" + System.currentTimeMillis();
        m_engine.saveText( blogName, "Front page. [{ALLOW edit Alice}]" );
        final int pageCountBeforePost = m_engine.getManager( PageManager.class ).getTotalPageCount();

        final String feed = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n"
                + "<title>Injected by anonymous</title>\n"
                + "<author><name>Administrator</name></author>\n"
                + "<entry><title>x</title><content type=\"text\">body</content></entry>\n"
                + "</feed>\n";

        final HttpServletRequest request = HttpMockFactory.createHttpRequest( "/atom/" + blogName );
        Mockito.doReturn( "/" + blogName ).when( request ).getPathInfo();
        Mockito.doReturn( toServletInputStream( feed ) ).when( request ).getInputStream();
        final HttpServletResponse response = HttpMockFactory.createHttpResponse();

        newServlet().doPost( request, response );

        Mockito.verify( response ).sendError( Mockito.eq( HttpServletResponse.SC_FORBIDDEN ), Mockito.anyString() );
        Assertions.assertEquals( pageCountBeforePost, m_engine.getManager( PageManager.class ).getTotalPageCount(),
                "An anonymous post to a blog the caller may not edit must not create a page" );
    }

    /**
     * On a blog that the default test policy leaves open to anyone, the permission check
     * must not block a legitimate post.
     */
    @Test
    public void testPostIsAcceptedOnAnUnrestrictedBlog() throws Exception {
        final String blogName = "OpenAtomBlog" + System.currentTimeMillis();
        m_engine.saveText( blogName, "Front page, no ACL." );
        final int pageCountBeforePost = m_engine.getManager( PageManager.class ).getTotalPageCount();

        final String feed = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<feed xmlns=\"http://www.w3.org/2005/Atom\">\n"
                + "<title>Legitimate entry</title>\n"
                + "<author><name>Alice</name></author>\n"
                + "<entry><title>x</title><content type=\"text\">body</content></entry>\n"
                + "</feed>\n";

        final HttpServletRequest request = HttpMockFactory.createHttpRequest( "/atom/" + blogName );
        Mockito.doReturn( "/" + blogName ).when( request ).getPathInfo();
        Mockito.doReturn( toServletInputStream( feed ) ).when( request ).getInputStream();
        final HttpServletResponse response = HttpMockFactory.createHttpResponse();

        newServlet().doPost( request, response );

        Mockito.verify( response, Mockito.never() ).sendError( Mockito.anyInt(), Mockito.anyString() );
        Assertions.assertEquals( pageCountBeforePost + 1, m_engine.getManager( PageManager.class ).getTotalPageCount(),
                "A post to a blog the default policy leaves open must still create the entry page" );
    }

}
