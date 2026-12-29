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

import net.sourceforge.stripes.mock.MockHttpServletRequest;
import net.sourceforge.stripes.mock.MockHttpServletResponse;
import org.apache.wiki.TestEngine;
import org.apache.wiki.pages.PageManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.servlet.http.HttpServletResponse;
import java.lang.reflect.Field;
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
        m_engine.shutdown();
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
                + "<entry xmlns=\"http://purl.org/atom/ns#\">\n"
                + "<title>Injected by anonymous</title>\n"
                + "<author><name>Administrator</name></author>\n"
                + "<content type=\"text/plain\" mode=\"escaped\">body</content>\n"
                + "</entry>\n";

        final MockHttpServletRequest request = m_engine.newHttpRequest();
        request.setPathInfo( "/" + blogName );
        request.setMethod( "POST" );
        request.setRequestBody( feed );
        final MockHttpServletResponse response = new MockHttpServletResponse();

        newServlet().doPost( request, response );

        Assertions.assertEquals( HttpServletResponse.SC_FORBIDDEN, response.getStatus() );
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
                + "<entry xmlns=\"http://purl.org/atom/ns#\">\n"
                + "<title>Legitimate entry</title>\n"
                + "<author><name>Alice</name></author>\n"
                + "<content type=\"text/plain\" mode=\"escaped\">body</content>\n"
                + "</entry>\n";

        final MockHttpServletRequest request = m_engine.newHttpRequest();
        request.setPathInfo( "/" + blogName );
        request.setMethod( "POST" );
        request.setRequestBody( feed );
        final MockHttpServletResponse response = new MockHttpServletResponse();

        newServlet().doPost( request, response );

        Assertions.assertEquals( 200, response.getStatus() );
        Assertions.assertEquals( pageCountBeforePost + 1, m_engine.getManager( PageManager.class ).getTotalPageCount(),
                "A post to a blog the default policy leaves open must still create the entry page" );
    }

}
