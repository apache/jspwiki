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
package org.apache.wiki.plugin;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.ContextEnum;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.api.exceptions.PluginException;
import org.apache.wiki.api.plugin.Plugin;
import org.apache.wiki.api.providers.PageProvider;
import org.apache.wiki.pages.PageManager;
import org.apache.wiki.preferences.Preferences;
import org.apache.wiki.references.ReferenceManager;
import org.apache.wiki.util.TextUtil;

import java.text.MessageFormat;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

/**
 *  Displays the pages referring to the current page.
 *
 *  Parameters:
 *  <ul>
 *  <li><b>max</b> - How many items to show.</li>
 *  <li><b>extras</b> - How to announce extras.</li>
 *  <li><b>page</b> - Which page to get the table of contents from.</li>
 *  <li><b>showExcerpt</b> - Set to <tt>true</tt> to show a short excerpt of each referring page's content next to its link. (since 3.0.4)</li>
 *  <li><b>excerptLength</b> - Maximum length, in characters, of the excerpt shown when <tt>showExcerpt</tt> is enabled; default is 100. (since 3.0.4)</li>
 *  </ul>
 *
 *  From AbstractReferralPlugin:
 *  <ul>
 *  <li><b>separator</b> - How to separate generated links; default is a wikitext line break, producing a vertical list.</li>
 *  <li><b>maxwidth</b> - maximum width, in chars, of generated links.</li>
 *  </ul>
 */
public class ReferringPagesPlugin extends AbstractReferralPlugin {

    private static final Logger LOG = LogManager.getLogger( ReferringPagesPlugin.class );

    /** Parameter name for setting the maximum items to show.  Value is <tt>{@value}</tt>. */
    public static final String PARAM_MAX      = "max";

    /** Parameter name for setting the text to show when the maximum items is overruled. Value is <tt>{@value}</tt>. */
    public static final String PARAM_EXTRAS   = "extras";

    /** Parameter name for choosing the page.  Value is <tt>{@value}</tt>. */
    public static final String PARAM_PAGE     = "page";

    /** Parameter name for showing a short excerpt of each referring page's content next to its link.  Value is <tt>{@value}</tt>.
     *  @since 3.0.4 */
    public static final String PARAM_SHOW_EXCERPT = "showExcerpt";

    /** Parameter name for setting the maximum length, in characters, of the excerpt shown when {@link #PARAM_SHOW_EXCERPT} is
     *  enabled.  Value is <tt>{@value}</tt>.
     *  @since 3.0.4 */
    public static final String PARAM_EXCERPT_LENGTH = "excerptLength";

    /** Default length, in characters, of the excerpt shown when {@link #PARAM_SHOW_EXCERPT} is enabled. */
    private static final int DEFAULT_EXCERPT_LENGTH = 100;

    /** Wiki markup characters that must be escaped with <tt>~</tt> so that excerpt text renders as plain prose. */
    private static final String WIKI_MARKUP_CHARS = "|~\\*#-!'_[{]}%";

    @Override
    public String getDisplayName(Locale locale) {
        final ResourceBundle rb = ResourceBundle.getBundle(PluginManager.PLUGIN_I18N_RESOURCE, locale);
        return rb.getString(this.getClass().getSimpleName());
    }
    
    @Override
    public String getSnipExample() {
        return "ReferringPagesPlugin page='{pagename}' separator=',' include='regexp' exclude='regexp'";
    }
    
    /**
     *  {@inheritDoc}
     */
    @Override
    public String execute( final Context context, final Map< String, String > params ) throws PluginException {
        final ReferenceManager refmgr = context.getEngine().getManager( ReferenceManager.class );
        String pageName = params.get( PARAM_PAGE );
        final ResourceBundle rb = Preferences.getBundle( context, Plugin.CORE_PLUGINS_RESOURCEBUNDLE );

        StringBuilder result = new StringBuilder( 256 );

        if( pageName == null ) {
            pageName = context.getPage().getName();
        }

        final Page page = context.getEngine().getManager( PageManager.class ).getPage( pageName );
        if( page != null ) {
            Collection< String > links  = refmgr.findReferrers( page.getName() );
            String wikitext;

            super.initialize( context, params );

            final int items = TextUtil.parseIntParameter( params.get( PARAM_MAX ), ALL_ITEMS );
            final boolean showExcerpt = "true".equalsIgnoreCase( params.get( PARAM_SHOW_EXCERPT ) );
            final int parsedExcerptLength = TextUtil.parseIntParameter( params.get( PARAM_EXCERPT_LENGTH ), DEFAULT_EXCERPT_LENGTH );
            final int excerptLength = parsedExcerptLength > 0 ? parsedExcerptLength : DEFAULT_EXCERPT_LENGTH;

            String extras = TextUtil.replaceEntities( params.get( PARAM_EXTRAS ) );
            if( extras == null ) {
                extras = rb.getString( "referringpagesplugin.more" );
            }

            LOG.debug( "Fetching referring pages for {} with a max of {}", page.getName(), items );

            if( links != null && !links.isEmpty()) {
                links = filterAndSortCollection( links.stream().filter( name -> mayView( context, name ) ).collect( Collectors.toList() ) );
                wikitext = showExcerpt
                           ? wikitizeCollection( links, m_separator, items, name -> " - " + excerptOf( name, excerptLength ) )
                           : wikitizeCollection( links, m_separator, items );

                result.append( applyColumnsStyle( makeHTML( context, wikitext ) ) );

                if( items < links.size() && items > 0 ) {
                    final Object[] args = { "" + ( links.size() - items ) };
                    extras = MessageFormat.format( extras, args );

                    result.append( "<br />" )
                          .append( "<a class='morelink' href='" )
                          .append( context.getURL( ContextEnum.PAGE_INFO.getRequestContext(), page.getName() ) )
                          .append( "' " )
                          .append( ">" )
                          .append( extras )
                          .append( "</a><br />" );
                }
            }

            // If nothing was left after filtering or during search
            if( links == null || links.isEmpty()) {
                wikitext = rb.getString( "referringpagesplugin.nobody" );
                result.append( makeHTML( context, wikitext ) );
            } else  if( m_show.equals( PARAM_SHOW_VALUE_COUNT ) ) {
                result = new StringBuilder();
                result.append( links.size() );
                if( m_lastModified ) {
                    result.append( " (" ).append( m_dateFormat.format( m_dateLastModified ) ).append( ")" );
                }
            }

            return result.toString();
        }

        return "";
    }

    /**
     *  Produces a single-line excerpt of a page's content, escaped so that it renders as plain prose rather
     *  than being reinterpreted as wiki markup. Truncation is done on the pure, un-HTMLized text so that
     *  it cannot cut an HTML entity in half; entities and wiki markup are then escaped around the already
     *  truncated text.
     *
     *  @param pageName Name of the page to excerpt.
     *  @param maxLength Maximum length, in characters, of the returned excerpt.
     *  @return The escaped excerpt.
     */
    private String excerptOf( final String pageName, final int maxLength ) {
        final String pagePureText = m_engine.getManager( PageManager.class ).getPureText( pageName, PageProvider.LATEST_VERSION );
        final String flattened = pagePureText.trim().replaceAll( "\\s+", " " );
        final String truncated = flattened.length() > maxLength ? flattened.substring( 0, maxLength ) + "..." : flattened;
        final String excerpt = TextUtil.replaceEntities( truncated );

        final StringBuilder escaped = new StringBuilder( excerpt.length() );
        for( int i = 0; i < excerpt.length(); i++ ) {
            final char ch = excerpt.charAt( i );
            if( WIKI_MARKUP_CHARS.indexOf( ch ) >= 0 ) {
                escaped.append( '~' );
            }
            escaped.append( ch );
        }

        return escaped.toString();
    }

}
