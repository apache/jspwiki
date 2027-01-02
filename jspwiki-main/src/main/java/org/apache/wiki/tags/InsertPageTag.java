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

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.wiki.api.core.Engine;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.api.exceptions.ProviderException;
import org.apache.wiki.auth.AuthorizationManager;
import org.apache.wiki.auth.permissions.PagePermission;
import org.apache.wiki.pages.PageManager;
import org.apache.wiki.render.RenderingManager;

import jakarta.servlet.jsp.JspWriter;
import java.io.IOException;

/**
 *  Renders WikiPage content.  For InsertPage tag and the InsertPage plugin
 *  the difference is that the tag will always render in the context of the page
 *  which is referenced (i.e. a LeftMenu inserted on a JSP page with the InsertPage tag
 *  will always render in the context of the actual URL, e.g. Main.), whereas
 *  the InsertPage plugin always renders in local context.  This allows this like
 *  ReferringPagesPlugin to really refer to the Main page instead of having to
 *  resort to any trickery.
 *  <p>
 *  This tag sets the "realPage" field of the WikiContext to point at the inserted
 *  page, while the "page" will contain the actual page in which the rendering
 *  is being made.
 *   
 *  <P><B>Attributes</B></P>
 *  <UL>
 *    <LI>page - Page name to refer to.  Default is the current page.
 *    <li>mode - In which format to insert the page.  Can be either "plain" or "html".
 *    <li>checkViewPermission - Whether to require view permission on the inserted page.  Defaults to "false".
 *  </UL>
 *
 *  @since 2.0
 */
public class InsertPageTag extends WikiTagBase {

    private static final long serialVersionUID = 0L;
    private static final Logger LOG = LogManager.getLogger( InsertPageTag.class );
    
    public static final int HTML  = 0;
    public static final int PLAIN = 1;

    protected String m_pageName;
    private   int    m_mode = HTML;
    private   boolean m_checkViewPermission = false;

    @Override
    public void initTag() {
        super.initTag();
        m_pageName = null;
        m_mode = HTML;
        m_checkViewPermission = false;
    }

    public void setPage( final String page )
    {
        m_pageName = page;
    }

    public String getPage()
    {
        return m_pageName;
    }

    public void setMode( final String arg ) {
        if( "plain".equals( arg ) ) {
            m_mode = PLAIN;
        } else {
            m_mode = HTML;
        }
    }

    /**
     *  Whether to require view permission on the inserted page before rendering it. Defaults to {@code false},
     *  which keeps the long-standing behaviour used by template furniture (LeftMenu, TitleBox, etc.) that is
     *  never meant to be access-controlled on its own. Set to {@code true} where the inserted page is itself
     *  user content that may carry a stricter ACL than the page it is being transcluded into, such as a blog
     *  entry's comments page.
     */
    public void setCheckViewPermission( final boolean checkViewPermission ) {
        m_checkViewPermission = checkViewPermission;
    }

    @Override
    public final int doWikiStartTag() throws IOException, ProviderException {
        final Engine engine = m_wikiContext.getEngine();
        final Page insertedPage;

        //
        //  NB: The page might not really exist if the user is currently
        //      creating it (i.e. it is not yet in the cache or providers), 
        //      AND we got the page from the wikiContext.
        //

        if( m_pageName == null ) {
            insertedPage = m_wikiContext.getPage();
            if( !engine.getManager( PageManager.class ).wikiPageExists(insertedPage) ) return SKIP_BODY;
        } else {
            insertedPage = engine.getManager( PageManager.class ).getPage( m_pageName );
        }

        if( insertedPage != null && m_checkViewPermission && !engine.getManager( AuthorizationManager.class )
                .checkPermission( m_wikiContext.getWikiSession(), new PagePermission( insertedPage, PagePermission.VIEW_ACTION ) ) ) {
            return SKIP_BODY;
        }

        if( insertedPage != null ) {
            // FIXME: Do version setting later.
            // page.setVersion( WikiProvider.LATEST_VERSION );

            LOG.debug("Inserting page "+insertedPage);

            final JspWriter out = pageContext.getOut();
            final Page oldPage = m_wikiContext.setRealPage( insertedPage );
            
            switch( m_mode ) {
              case HTML: out.print( engine.getManager( RenderingManager.class ).getHTML( m_wikiContext, insertedPage ) ); break;
              case PLAIN: out.print( engine.getManager( PageManager.class ).getText( insertedPage ) ); break;
            }
            
            m_wikiContext.setRealPage( oldPage );
        }

        return SKIP_BODY;
    }

}
