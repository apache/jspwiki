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
package org.apache.wiki.rss;

import org.apache.wiki.api.Release;
import org.apache.wiki.api.core.Attachment;
import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.ContextEnum;
import org.apache.wiki.api.core.Engine;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.api.exceptions.ProviderException;
import org.apache.wiki.attachment.AttachmentManager;
import org.apache.wiki.variables.VariableManager;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;

import jakarta.servlet.ServletContext;
import java.io.IOException;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.wiki.util.HttpUtil;

/**
 *  Represents an RSS 2.0 feed (with enclosures).  This feed provides no
 *  fizz-bang features.
 *
 *  @since 2.2.27
 */
public class RSS20Feed extends Feed
{
    private static final Logger LOG = LogManager.getLogger( RSS20Feed.class );

    private static final Namespace NS_ATOM = Namespace.getNamespace( "atom", "http://www.w3.org/2005/Atom" );

    /**
     *  Creates an RSS 2.0 feed for the specified Context.
     *
     *  @param context The WikiContext.
     */
    public RSS20Feed( final Context context )
    {
        super( context );
    }

    private List<Element> getItems()
    {
        final ArrayList<Element> list = new ArrayList<>();
        final SimpleDateFormat fmt = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'");

        final Engine engine = m_wikiContext.getEngine();
        ServletContext servletContext = null;

        if( m_wikiContext.getHttpRequest() != null )
            servletContext = m_wikiContext.getHttpRequest().getSession().getServletContext();

        for( final Entry e : m_entries ) {
            final Page p = e.getPage();
            final String url = e.getURL();
            final Element item = new Element( "item" );
            item.addContent( new Element( "link" ).setText( url ) );
            // the entry's own URL, unique within this feed, so it is a valid permalink even without a version
            item.addContent( new Element( "guid" ).setAttribute( "isPermaLink", "true" ).setText( url ) );
            item.addContent( new Element( "title" ).setText( e.getTitle() ) );
            item.addContent( new Element( "description" ).setText( e.getContent() ) );

            //
            //  Attachments for enclosures
            //
            if( engine.getManager( AttachmentManager.class ).hasAttachments( p ) && servletContext != null ) {
                try {
                    final List< Attachment > c = engine.getManager( AttachmentManager.class ).listAttachments( p );
                    for( final Attachment att : c ) {
                        final Element attEl = new Element( "enclosure" );
                        attEl.setAttribute( "url", engine.getURL( ContextEnum.PAGE_ATTACH.getRequestContext(), att.getName(), null ) );
                        attEl.setAttribute( "length", Long.toString( att.getSize() ) );
                        attEl.setAttribute( "type", getMimeType( servletContext, att.getFileName() ) );

                        item.addContent( attEl );
                    }
                } catch( final ProviderException ex ) {
                    LOG.info("Can't get attachment data",ex);
                }
            }

            //
            //  Modification date.
            //
            final Calendar cal = Calendar.getInstance();
            cal.setTime( p.getLastModified() );
            cal.add( Calendar.MILLISECOND, -( cal.get( Calendar.ZONE_OFFSET ) + ( cal.getTimeZone().inDaylightTime( p.getLastModified() ) ?
                    cal.get( Calendar.DST_OFFSET ) :
                    0 ) ) );

            item.addContent( new Element( "pubDate" ).setText( fmt.format( cal.getTime() ) ) );

            list.add( item );
        }

        return list;
    }

    /**
     *  {@inheritDoc}
     */
    @Override
    public String getString()
    {
        final Engine engine = m_wikiContext.getEngine();
        final Element root = new Element("rss");
        root.setAttribute("version","2.0");
        root.addNamespaceDeclaration( NS_ATOM );

        final Element channel = new Element("channel");
        root.addContent( channel );

        //
        //  Mandatory parts
        //
        channel.addContent( new Element("title").setText( getChannelTitle() ) );
        try{
            channel.addContent( new Element("link").setText(HttpUtil.getAbsoluteUrl(m_wikiContext.getHttpRequest(), engine.getBaseURL())));
        }catch (Exception ex) {
            //usually just in unit tests
            LOG.error("failed to get base url from http request " + ex.getMessage());
            channel.addContent( new Element("link").setText("https://0.0.0.0/"));
        }
        channel.addContent( new Element("description").setText( getChannelDescription() ));
        channel.addContent( new Element( "link", NS_ATOM ).setAttribute( "href", getSelfURL( RSSGenerator.RSS20 ) )
                                                         .setAttribute( "rel", "self" )
                                                         .setAttribute( "type", "application/rss+xml" ) );

        //
        //  Optional
        //
        channel.addContent( new Element("language").setText(getChannelLanguage()));
        channel.addContent( new Element("generator").setText("JSPWiki "+Release.VERSTR));

        String mail = engine.getManager( VariableManager.class ).getVariable(m_wikiContext,RSSGenerator.PROP_RSS_AUTHOREMAIL);
        if( mail != null )
        {
            final String editor = engine.getManager( VariableManager.class ).getVariable( m_wikiContext,RSSGenerator.PROP_RSS_AUTHOR );

            if( editor != null )
                mail = mail + " ("+editor+")";

            channel.addContent( new Element("managingEditor").setText(mail) );
        }

        //
        //  Items
        //

        channel.addContent( getItems() );

        //
        //  aaand output
        //
        final XMLOutputter output = new XMLOutputter();

        output.setFormat( Format.getPrettyFormat() );

        try {
            final StringWriter res = new StringWriter();
            output.output( root, res );

            return res.toString();
        } catch( final IOException e ) {
            LOG.debug(e.getMessage(), e);
            return null;
        }
    }

}
