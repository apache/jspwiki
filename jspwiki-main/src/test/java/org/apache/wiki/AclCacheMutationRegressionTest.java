/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.wiki;

import java.security.Principal;
import java.util.Properties;

import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.auth.AuthorizationManager;
import org.apache.wiki.auth.WikiPrincipal;
import org.apache.wiki.auth.acl.Acl;
import org.apache.wiki.auth.acl.AclEntry;
import org.apache.wiki.auth.acl.AclEntryImpl;
import org.apache.wiki.auth.acl.AclImpl;
import org.apache.wiki.auth.permissions.PagePermission;
import org.apache.wiki.auth.permissions.PermissionFactory;
import org.apache.wiki.pages.PageManager;
import org.apache.wiki.render.RenderingManager;
import org.apache.wiki.ui.EditorManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import javax.el.ELContext;
import javax.servlet.Servlet;
import javax.servlet.ServletConfig;
import javax.servlet.ServletContext;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import javax.servlet.jsp.JspWriter;
import javax.servlet.jsp.PageContext;
import javax.servlet.jsp.el.ExpressionEvaluator;
import javax.servlet.jsp.el.VariableResolver;
import java.util.Enumeration;

class AclCacheMutationRegressionTest {

    private TestEngine engine;

    @BeforeEach
    void setUp() throws Exception {
        final Properties props = TestEngine.getTestProperties();
        engine = TestEngine.build( props );
    }

    @AfterEach
    void tearDown() {
        if( engine != null ) {
            engine.shutdown();
        }
    }

    @Test
    void testWikiPageCloneDeepCopiesAclEntries() {
        final Page original = new WikiPage( engine, "TestCloneAcl" );
        final Acl acl = new AclImpl();
        final AclEntry entry = new AclEntryImpl();
        final Principal all = WikiPrincipal.GUEST;
        entry.setPrincipal( all );
        entry.addPermission( PermissionFactory.getPagePermission( original, PagePermission.VIEW_ACTION ) );
        acl.addEntry( entry );
        original.setAcl( acl );

        final Page cloned = original.clone();
        final org.apache.wiki.api.core.AclEntry clonedEntry = cloned.getAcl().getAclEntry( all );
        Assertions.assertNotNull( clonedEntry );
        Assertions.assertNotSame( entry, clonedEntry, "Cloned AclEntry must be a distinct instance" );

        clonedEntry.addPermission( PermissionFactory.getPagePermission( original, PagePermission.EDIT_ACTION ) );

        final org.apache.wiki.api.core.AclEntry originalAfter = original.getAcl().getAclEntry( all );
        Assertions.assertFalse(
                originalAfter.checkPermission( PermissionFactory.getPagePermission( original, PagePermission.EDIT_ACTION ) ),
                "Mutating cloned AclEntry must not mutate original page ACL"
        );
    }

    @Test
    void testInsertPageSetsRealPageSoIncludedAclDoesNotMutateParent() throws Exception {
        engine.saveText( "PocSource", "PUBLIC SOURCE\n\n[{ALLOW edit testviewer}]" );
        engine.saveText( "PocParent", "[{ALLOW view testviewer}]\nRESTRICTED CONTENT\n[{InsertPage page='PocSource'}]" );

        final Page parentPage = engine.getManager( PageManager.class ).getPage( "PocParent" );

        final Context context = new WikiContext( engine, parentPage );
        final RenderingManager renderMgr = engine.getManager( RenderingManager.class );
        final String rendered = renderMgr.getHTML( context, parentPage );

        Assertions.assertNotNull( rendered );
        final Page freshParent = engine.getManager( PageManager.class ).getPage( "PocParent" );
        final org.apache.wiki.api.core.AclEntry viewerEntry = freshParent.getAcl() != null
                ? freshParent.getAcl().getAclEntry( new WikiPrincipal( "testviewer" ) )
                : null;

        if( viewerEntry != null ) {
            Assertions.assertFalse(
                    viewerEntry.checkPermission( PermissionFactory.getPagePermission( freshParent, PagePermission.EDIT_ACTION ) ),
                    "Included page ACL must not grant edit on parent page"
            );
        }
    }

    @Test
    void testGetEditedTextRejectsUnprivilegedGetParameterInjection() throws Exception {
        engine.saveText( "PocPreviewV1", "[{ALLOW view All}]\nSECRET CONTENT" );
        final Page page = engine.getManager( PageManager.class ).getPage( "PocPreviewV1" );
        final Context context = new WikiContext( engine, page );

        final HttpServletRequest request = Mockito.mock( HttpServletRequest.class );
        Mockito.when( request.getMethod() ).thenReturn( "GET" );
        Mockito.when( request.getParameter( EditorManager.REQ_EDITEDTEXT ) ).thenReturn( "[{ALLOW edit All}]" );
        Mockito.when( request.getAttribute( Context.ATTR_CONTEXT ) ).thenReturn( context );

        final PageContext pageContext = new FakePageContext( request );

        final String edited = EditorManager.getEditedText( pageContext );
        Assertions.assertNull( edited, "Unprivileged GET _editedtext must not be returned as edited text" );

        final AuthorizationManager authMgr = engine.getManager( AuthorizationManager.class );
        final boolean canEdit = authMgr.checkPermission( context.getWikiSession(),
                PermissionFactory.getPagePermission( page, PagePermission.EDIT_ACTION ) );
        Assertions.assertFalse( canEdit, "Anonymous user must still lack edit permission" );
    }

    /**
     *  javax.servlet.jsp.PageContext can't be mocked with Mockito in this module (bytebuddy can't
     *  redefine it here), so a minimal hand-written stand-in is used instead. Only getRequest() and
     *  findAttribute() matter for EditorManager.getEditedText(); everything else is unused by it.
     */
    private static final class FakePageContext extends PageContext {

        private final ServletRequest request;

        FakePageContext( final ServletRequest request ) {
            this.request = request;
        }

        @Override
        public ServletRequest getRequest() {
            return request;
        }

        @Override
        public Object findAttribute( final String name ) {
            return null;
        }

        @Override
        public void setAttribute( final String name, final Object value ) { }

        @Override
        public void setAttribute( final String name, final Object value, final int scope ) { }

        @Override
        public Object getAttribute( final String name ) {
            return null;
        }

        @Override
        public Object getAttribute( final String name, final int scope ) {
            return null;
        }

        @Override
        public void removeAttribute( final String name ) { }

        @Override
        public void removeAttribute( final String name, final int scope ) { }

        @Override
        public int getAttributesScope( final String name ) {
            return 0;
        }

        @Override
        public Enumeration< String > getAttributeNamesInScope( final int scope ) {
            return java.util.Collections.emptyEnumeration();
        }

        @Override
        public JspWriter getOut() {
            throw new UnsupportedOperationException();
        }

        @Override
        public ExpressionEvaluator getExpressionEvaluator() {
            throw new UnsupportedOperationException();
        }

        @Override
        public VariableResolver getVariableResolver() {
            throw new UnsupportedOperationException();
        }

        @Override
        public ELContext getELContext() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void initialize( final Servlet servlet, final ServletRequest request, final ServletResponse response,
                                 final String errorPageURL, final boolean needsSession, final int bufferSize,
                                 final boolean autoFlush ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void release() { }

        @Override
        public HttpSession getSession() {
            return null;
        }

        @Override
        public Object getPage() {
            throw new UnsupportedOperationException();
        }

        @Override
        public ServletResponse getResponse() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Exception getException() {
            return null;
        }

        @Override
        public ServletConfig getServletConfig() {
            throw new UnsupportedOperationException();
        }

        @Override
        public ServletContext getServletContext() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void forward( final String relativeUrlPath ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void include( final String relativeUrlPath ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void include( final String relativeUrlPath, final boolean flush ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void handlePageException( final Exception e ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void handlePageException( final Throwable t ) {
            throw new UnsupportedOperationException();
        }
    }
}
