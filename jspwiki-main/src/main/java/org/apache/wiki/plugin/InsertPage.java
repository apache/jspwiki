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
import org.apache.wiki.api.core.Engine;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.api.exceptions.FilterException;
import org.apache.wiki.api.exceptions.PluginException;
import org.apache.wiki.api.exceptions.ProviderException;
import org.apache.wiki.api.plugin.ParserStagePlugin;
import org.apache.wiki.api.plugin.Plugin;
import org.apache.wiki.api.plugin.PluginElement;
import org.apache.wiki.auth.AuthorizationManager;
import org.apache.wiki.auth.permissions.PermissionFactory;
import org.apache.wiki.filters.FilterManager;
import org.apache.wiki.pages.PageManager;
import org.apache.wiki.parser.HeadingListener;
import org.apache.wiki.parser.MarkupParser;
import org.apache.wiki.preferences.Preferences;
import org.apache.wiki.render.RenderingManager;
import org.apache.wiki.util.HttpUtil;
import org.apache.wiki.util.TextUtil;
import org.apache.wiki.variables.VariableManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;


/**
 *  Inserts page contents.  Muchos thanks to Scott Hurlbert for the initial code.
 *
 *  <p>Parameters : </p>
 *  <ul>
 *  <li><b>page</b> - the name of the page to be inserted</li>
 *  <li><b>style</b> - the style to use</li>
 *  <li><b>maxlength</b> - the maximum length of the page to be inserted (page contents)</li>
 *  <li><b>class</b> - the class to use</li>
 *  <li><b>section</b> - the section of the page that has to be inserted (separated by "----"</li>
 *  <li><b>default</b> - the text to insert if the requested page does not exist</li>
 *  </ul>
 *
 *  @since 2.1.37
 */
public class InsertPage implements Plugin, ParserStagePlugin {

    private static final Logger LOG = LogManager.getLogger( InsertPage.class );

    /** Parameter name for setting the page.  Value is <tt>{@value}</tt>. */
    public static final String PARAM_PAGENAME  = "page";
    /** Parameter name for setting the style.  Value is <tt>{@value}</tt>. */
    public static final String PARAM_STYLE     = "style";
    /** Parameter name for setting the maxlength.  Value is <tt>{@value}</tt>. */
    public static final String PARAM_MAXLENGTH = "maxlength";
    /** Parameter name for setting the class.  Value is <tt>{@value}</tt>. */
    public static final String PARAM_CLASS     = "class";
    /** Parameter name for setting the show option.  Value is <tt>{@value}</tt>. */
    public static final String PARAM_SHOW   = "show";
    /** Parameter name for setting the section.  Value is <tt>{@value}</tt>. */
    public static final String PARAM_SECTION   = "section";
    /** Parameter name for setting the default.  Value is <tt>{@value}</tt>. */
    public static final String PARAM_DEFAULT   = "default";

    private static final String DEFAULT_STYLE = "";

    private static final String ONCE_COOKIE = "JSPWiki.Once.";

    /** This attribute is stashed in the WikiContext to make sure that we don't have circular references. */
    public static final String ATTR_RECURSE    = "org.apache.wiki.plugin.InsertPage.recurseCheck";

    
    @Override
    public String getDisplayName(Locale locale) {
        final ResourceBundle rb = ResourceBundle.getBundle(PluginManager.PLUGIN_I18N_RESOURCE, locale);
        return rb.getString(this.getClass().getSimpleName());
    }

    @Override
    public String getSnipExample() {
        return "InsertPage page='{pagename}'";
    }

    /**
     *  Why a page named by the {@code page} parameter was rejected for inclusion.
     */
    private enum Rejection { CIRCULAR, FORBIDDEN, PROVIDER_ERROR }

    /**
     *  Signals that a page resolved for inclusion cannot actually be included, and why.
     */
    private static final class InclusionException extends Exception {
        private final Rejection reason;
        private InclusionException( final Rejection reason ) {
            this.reason = reason;
        }
    }

    /**
     *  Resolves the page named by {@code includedPage}, guarding against circular inclusion and checking that the current
     *  user may view it. Shared by {@link #execute} and {@link #executeParser} so the two inclusion paths cannot drift apart.
     *
     *  @return the resolved page, or {@code null} if no such page exists
     *  @throws InclusionException if the page exists but may not be included
     */
    private Page resolveIncludedPage( final Context context, final Engine engine, final String includedPage,
                                       final List< String > previousIncludes ) throws InclusionException {
        final Page page;
        try {
            final String pageName = engine.getFinalPageName( includedPage );
            page = engine.getManager( PageManager.class ).getPage( Objects.requireNonNullElse( pageName, includedPage ) );
        } catch( final ProviderException e ) {
            throw new InclusionException( Rejection.PROVIDER_ERROR );
        }
        if( page == null ) {
            return null;
        }
        if( previousIncludes.contains( page.getName() ) ) {
            throw new InclusionException( Rejection.CIRCULAR );
        }
        final AuthorizationManager mgr = engine.getManager( AuthorizationManager.class );
        if( !mgr.checkPermission( context.getWikiSession(), PermissionFactory.getPagePermission( page, "view" ) ) ) {
            throw new InclusionException( Rejection.FORBIDDEN );
        }
        return page;
    }

    /**
     *  Cookie name under which a {@code show='once'} inclusion of {@code page} remembers that it has already been shown,
     *  or {@code null} if the inclusion is not marked {@code show='once'}.
     */
    private String onceCookieName( final Page page, final boolean showOnce ) {
        return showOnce ? ONCE_COOKIE + TextUtil.urlEncodeUTF8( page.getName() ).replaceAll( "\\+", "%20" ) : null;
    }

    /**
     *  Whether an inclusion marked {@code show='once'} has already been shown and must therefore be skipped.
     */
    private boolean isSuppressedByOnceCookie( final Context context, final String cookieName ) {
        return cookieName != null && HttpUtil.retrieveCookieValue( context.getHttpRequest(), cookieName ) != null;
    }

    /**
     *  The chain of pages currently being included, read from {@link #ATTR_RECURSE}.
     */
    @SuppressWarnings( "unchecked" )
    private List< String > previousIncludes( final Context context ) {
        return Objects.requireNonNullElseGet( ( List< String > ) context.getVariable( ATTR_RECURSE ), ArrayList::new );
    }

    /**
     *  Pushes {@code page} onto the inclusion chain, guarding against circular references in nested includes.
     */
    private void pushInclude( final Context context, final List< String > previousIncludes, final Page page ) {
        previousIncludes.add( page.getName() );
        context.setVariable( ATTR_RECURSE, previousIncludes );
    }

    /**
     *  Pops {@code page} off the inclusion chain pushed by {@link #pushInclude}.
     */
    private void popInclude( final Context context, final List< String > previousIncludes, final Page page ) {
        previousIncludes.remove( page.getName() );
        context.setVariable( ATTR_RECURSE, previousIncludes );
    }

    /**
     *  Clones {@code context} for rendering or scanning {@code page} in the context of its own page, so that its links
     *  resolve correctly.
     */
    private Context cloneForInclusion( final Context context, final Page page ) {
        final Context includedContext = context.clone();
        includedContext.setPage( page );
        includedContext.setRealPage( page );
        return includedContext;
    }

    /**
     *  The result of {@link #includedText}: the prepared text, and whether it was truncated.
     */
    private static final class IncludedText {
        private final String text;
        private final boolean truncated;

        private IncludedText( final String text, final boolean truncated ) {
            this.text = text;
            this.truncated = truncated;
        }
    }

    /**
     *  Extracts {@code page}'s text, applies the optional section extraction and truncates the result to {@code maxlen},
     *  appending the same suffix the rendered inclusion shows whenever it is cut. Shared by {@link #execute} and
     *  {@link #executeParser} so the heading scan always cuts the text in exactly the place it is actually rendered,
     *  keeping scanned heading ids and rendered heading ids in sync.
     *
     *  @throws IllegalArgumentException if the requested section does not exist
     */
    private IncludedText includedText( final Engine engine, final Page page, final int section, final int maxlen ) {
        String pageData = engine.getManager( PageManager.class ).getPureText( page );
        if( section != -1 ) {
            pageData = TextUtil.getSection( pageData, section );
        }
        final boolean truncated = pageData.length() > maxlen;
        if( truncated ) {
            pageData = pageData.substring( 0, maxlen ) + " ...";
        }
        return new IncludedText( pageData, truncated );
    }

    /**
     *  {@inheritDoc}
     */
    @Override
    public String execute( final Context context, final Map<String, String> params ) throws PluginException {
        final Engine engine = context.getEngine();

        final StringBuilder res = new StringBuilder();

        final String clazz        = TextUtil.replaceEntities(params.get( PARAM_CLASS ));
        final String includedPage = TextUtil.replaceEntities(params.get( PARAM_PAGENAME ));
        String style              = TextUtil.replaceEntities(params.get( PARAM_STYLE ));
        final boolean showOnce    = "once".equals( params.get( PARAM_SHOW ) );
        final String defaultstr   = TextUtil.replaceEntities(params.get( PARAM_DEFAULT ));
        final int section         = TextUtil.parseIntParameter(params.get( PARAM_SECTION ), -1 );
        int maxlen                = TextUtil.parseIntParameter(params.get( PARAM_MAXLENGTH ), -1 );

        final ResourceBundle rb = Preferences.getBundle( context, Plugin.CORE_PLUGINS_RESOURCEBUNDLE );

        if( style == null ) {
            style = DEFAULT_STYLE;
        }

        if( maxlen == -1 ) {
            maxlen = Integer.MAX_VALUE;
        }

        if( includedPage != null ) {
            final List< String > previousIncludes = previousIncludes( context );

            final Page page;
            try {
                page = resolveIncludedPage( context, engine, includedPage, previousIncludes );
            } catch( final InclusionException e ) {
                if( e.reason == Rejection.CIRCULAR ) {
                    return "<span class=\"error\">Error: Circular reference - you can't include a page in itself!</span>";
                }
                if( e.reason == Rejection.PROVIDER_ERROR ) {
                    return "<span class=\"error\">Page could not be found by the page provider.</span>";
                }
                return "<span class=\"error\">You do not have permission to view this included page.</span>";
            }

            if( page != null ) {
                // Show Once: check for page-cookie, only include page if cookie is not yet set
                final String cookieName = onceCookieName( page, showOnce );
                if( isSuppressedByOnceCookie( context, cookieName ) ) {
                    return "";  //silent exit
                }

                // move here, after premature exit points (permissions, page-cookie)
                pushInclude( context, previousIncludes, page );

                try {
                    // render within the included page's own context, so its links resolve correctly
                    final Context includedContext = cloneForInclusion( context, page );

                    final IncludedText included;
                    try {
                        included = includedText( engine, page, section, maxlen );
                    } catch( final IllegalArgumentException e ) {
                        throw new PluginException( e.getMessage() );
                    }

                    String moreLink = "";
                    if( included.truncated ) {
                        moreLink = "<p><a href=\""+context.getURL( ContextEnum.PAGE_VIEW.getRequestContext(),includedPage)+"\">"+rb.getString("insertpage.more")+"</a></p>";
                    }

                    res.append("<div class=\"inserted-page ");
                    if( clazz != null ) res.append( clazz );
                    if( !style.equals(DEFAULT_STYLE) ) res.append( "\" style=\"" ).append( style );
                    if( showOnce ) res.append( "\" data-once=\"" ).append( cookieName );
                    res.append("\" >");

                    res.append( engine.getManager( RenderingManager.class ).textToHTML( includedContext, included.text ) );
                    res.append( moreLink );

                    res.append("</div>");
                } finally {
                    popInclude( context, previousIncludes, page );
                }
            } else {
                if( defaultstr != null ) {
                    res.append( defaultstr );
                } else {
                    res.append( "There is no page called '" ).append( includedPage ).append( "'.  Would you like to " );
                    res.append( "<a href=\"" ).append( context.getURL( ContextEnum.PAGE_EDIT.getRequestContext(), includedPage ) ).append( "\">create it?</a>" );
                }
            }
        } else {
            res.append( "<span class=\"error\">" );
            res.append( "You have to define a page!" );
            res.append( "</span>" );
        }
        return res.toString();
    }

    /**
     *  {@inheritDoc}
     *  <p>
     *  Replays the headings of the inserted page into the {@link TableOfContents} that is currently scanning this page, if any.
     *
     *  @since 3.0.4
     */
    @Override
    public void executeParser( final PluginElement element, final Context context, final Map< String, String > params ) {
        final HeadingListener headingListener = context.getVariable( TableOfContents.ATTR_HEADING_LISTENER );
        if( headingListener == null ) {
            return;
        }

        final String includedPage = TextUtil.replaceEntities( params.get( PARAM_PAGENAME ) );
        if( includedPage == null ) {
            return;
        }

        final Engine engine = context.getEngine();
        final List< String > previousIncludes = previousIncludes( context );

        final Page page;
        try {
            page = resolveIncludedPage( context, engine, includedPage, previousIncludes );
        } catch( final InclusionException e ) {
            return;
        }
        if( page == null ) {
            return;
        }

        final String cookieName = onceCookieName( page, "once".equals( params.get( PARAM_SHOW ) ) );
        if( isSuppressedByOnceCookie( context, cookieName ) ) {
            return;
        }

        pushInclude( context, previousIncludes, page );

        try {
            final int section = TextUtil.parseIntParameter( params.get( PARAM_SECTION ), -1 );
            int maxlen         = TextUtil.parseIntParameter( params.get( PARAM_MAXLENGTH ), -1 );
            if( maxlen == -1 ) {
                maxlen = Integer.MAX_VALUE;
            }

            String pageData = includedText( engine, page, section, maxlen ).text;

            final Context includedContext = cloneForInclusion( context, page );

            final boolean runFilters = "true".equals( engine.getManager( VariableManager.class ).getValue( includedContext, VariableManager.VAR_RUNFILTERS, "true" ) );
            if( runFilters ) {
                pageData = engine.getManager( FilterManager.class ).doPreTranslateFiltering( includedContext, pageData );
            }

            final MarkupParser parser = engine.getManager( RenderingManager.class ).getParser( includedContext, pageData );
            parser.addHeadingListener( headingListener );
            parser.parse();
        } catch( final IllegalArgumentException | IOException | FilterException e ) {
            LOG.warn( "Unable to scan headings of inserted page '{}': {}", page.getName(), e.getMessage() );
        } finally {
            popInclude( context, previousIncludes, page );
        }
    }

}
