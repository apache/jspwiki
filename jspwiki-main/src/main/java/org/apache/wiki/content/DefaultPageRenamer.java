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
package org.apache.wiki.content;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.wiki.api.core.Attachment;
import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.Engine;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.api.exceptions.ProviderException;
import org.apache.wiki.api.exceptions.WikiException;
import org.apache.wiki.attachment.AttachmentManager;
import org.apache.wiki.event.WikiEventManager;
import org.apache.wiki.event.WikiPageRenameEvent;
import org.apache.wiki.pages.PageManager;
import org.apache.wiki.parser.MarkupParser;
import org.apache.wiki.references.ReferenceManager;
import org.apache.wiki.search.SearchManager;
import org.apache.wiki.util.TextUtil;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.wiki.api.providers.WLR;
import org.apache.wiki.event.WikiPageRenameEvent;
import org.apache.wiki.security.EventUtil;


/**
 * Provides page renaming functionality. Note that there used to be a similarly named class in 2.6, but due to unclear copyright, the
 * class was completely rewritten from scratch for 2.8.
 *
 * @since 2.8
 */
public class DefaultPageRenamer implements PageRenamer {

    private static final Logger LOG = LogManager.getLogger( DefaultPageRenamer.class );
    
    /** Plugin invocations and variable assignments whose parameter names a page: {@code [{InsertPage page='X'}]}, {@code [{SET alias='X'}]}. */
    private static final Pattern PAGE_PARAMETER_INVOCATION = Pattern.compile( "(?<!\\[)(?<!~)(\\[\\{\\s*)(InsertPage|SET)(\\s[^}]*)\\}\\]" );
    private static final Pattern PAGE_PARAMETER = Pattern.compile( "(\\b(?:page|alias)\\s*=\\s*)(?:'([^']*)'|\"([^\"]*)\"|([^\\s'\"]+))" );

    private boolean m_camelCase;
    
    /**
     *  Renames a page.
     *  
     *  @param context The current context.
     *  @param renameFrom The name from which to rename.
     *  @param renameTo The new name.
     *  @param changeReferrers If true, also changes all the referrers.
     *  @return The final new name (in case it had to be modified)
     *  @throws WikiException If the page cannot be renamed.
     */
    @Override
    public String renamePage( final Context context, final String renameFrom, final String renameTo, final boolean changeReferrers ) throws WikiException {
        return renamePage(context, new WLR(renameFrom),new WLR(renameTo), changeReferrers);
        
    }

    /**
     * Fires a WikiPageRenameEvent to all registered listeners. Currently not used internally by JSPWiki itself, but you can use it for
     * something else.
     *
     * @param oldName the former page name
     * @param newName the new page name
     */
    @Override
    public void firePageRenameEvent( final String oldName, final String newName, final Context context) {
        if( WikiEventManager.isListening(this) ) {
            WikiEventManager.fireEvent(this, EventUtil.applyFrom(new WikiPageRenameEvent(this, oldName, newName ), context) );
        }
    }

    /**
     *  This method finds all the pages which have anything to do with the fromPage and
     *  change any referrers it can figure out in that page.
     *  
     *  @param context WikiContext in which we operate
     *  @param fromPage The old page
     *  @param toPage The new page
     */
    private void updateReferrers( final Context context, final Page fromPage, final Page toPage, final Set< String > referrers ) {
        if( referrers.isEmpty() ) { // No referrers
            return;
        }

        final Engine engine = context.getEngine();
        for( String pageName : referrers ) {
            //  In case the page was just changed from under us, let's do this small kludge.
            if( pageName.equals( fromPage.getName() ) ) {
                pageName = toPage.getName();
            }
            
            final Page p = engine.getManager( PageManager.class ).getPage( pageName );

            final String sourceText = engine.getManager( PageManager.class ).getPureText( p );
            String newText = replaceReferrerString(sourceText, fromPage.getName(), toPage.getName() );
            newText = replacePageParameters( newText, fromPage.getName(), toPage.getName() );

            m_camelCase = TextUtil.getBooleanProperty( engine.getWikiProperties(), MarkupParser.PROP_CAMELCASELINKS, m_camelCase );
            if( m_camelCase ) {
                newText = replaceCCReferrerString(newText, fromPage.getName(), toPage.getName() );
            }
            
            if( !sourceText.equals( newText ) ) {
                p.setAttribute( Page.CHANGENOTE, fromPage.getName()+" ==> "+toPage.getName() );
                p.setAuthor( context.getCurrentUser().getName() );
         
                try {
                    engine.getManager( PageManager.class ).putPageText( p, newText );
                    engine.getManager( ReferenceManager.class ).updateReferences( p );
                } catch( final ProviderException e ) {
                    //  We fail with an error, but we will try to continue to rename other referrers as well.
                    LOG.error("Unable to perform rename.",e);
                }
            }
        }
    }

    private Set<String> getReferencesToChange( final Page fromPage, final String renameTo, final Engine engine ) {
        final Set< String > referrers = new TreeSet<>();
        final Collection< String > r = engine.getManager( ReferenceManager.class ).findReferrers( fromPage.getName() );
        if( r != null ) {
            referrers.addAll( r );
        }
        
        try {
            final List< Attachment > attachments = engine.getManager( AttachmentManager.class ).listAttachments( fromPage );
            for( final Attachment att : attachments  ) {
                final Collection< String > c = engine.getManager( ReferenceManager.class ).findReferrers( att.getName() );
                if( c != null ) {
                    referrers.addAll( c );
                }
            }
        } catch( final ProviderException e ) {
            // We will continue despite this error
            LOG.error( "Provider error while fetching attachments for rename", e );
        }
        referrers.addAll( findPageParameterReferrers( fromPage, renameTo, engine ) );
        return referrers;
    }

    /**
     * Finds the pages that name {@code fromPage} in a plugin or variable parameter. The {@link ReferenceManager} doesn't know about them,
     * as they aren't links, so every page has to be looked at.
     */
    private Set< String > findPageParameterReferrers( final Page fromPage, final String renameTo, final Engine engine ) {
        final Set< String > referrers = new TreeSet<>();
        try {
            for( final Page page : engine.getManager( PageManager.class ).getAllPages() ) {
                final String text = engine.getManager( PageManager.class ).getPureText( page );
                if( !replacePageParameters( text, fromPage.getName(), renameTo ).equals( text ) ) {
                    referrers.add( page.getName() );
                }
            }
        } catch( final ProviderException e ) {
            // We will continue despite this error
            LOG.error( "Provider error while looking for page parameters for rename", e );
        }
        return referrers;
    }

    /**
     *  Replaces the page named by the {@code page} parameter of InsertPage and by the {@code alias} parameter of SET.
     */
    private String replacePageParameters( final String sourceText, final String from, final String to ) {
        final Matcher invocation = PAGE_PARAMETER_INVOCATION.matcher( sourceText );
        final StringBuilder sb = new StringBuilder( sourceText.length() + 32 );
        int start = 0;
        while( invocation.find() ) {
            final String parameterName = "InsertPage".equals( invocation.group( 2 ) ) ? "page" : "alias";
            final Matcher parameter = PAGE_PARAMETER.matcher( invocation.group( 3 ) );
            final StringBuilder parameters = new StringBuilder();
            int parametersStart = 0;
            while( parameter.find() ) {
                parameters.append( invocation.group( 3 ), parametersStart, parameter.start() );
                parametersStart = parameter.end();
                final String quote = parameter.group( 2 ) != null ? "'" : parameter.group( 3 ) != null ? "\"" : "";
                final String value = parameter.group( 2 ) != null ? parameter.group( 2 ) : parameter.group( 3 ) != null ? parameter.group( 3 ) : parameter.group( 4 );
                final boolean namesPage = parameter.group( 1 ).startsWith( parameterName ) && isSamePage( value, from );
                parameters.append( parameter.group( 1 ) );
                if( namesPage ) {
                    final String newQuote = quote.isEmpty() && to.indexOf( ' ' ) != -1 ? "'" : quote;
                    parameters.append( newQuote ).append( to ).append( newQuote );
                } else {
                    parameters.append( quote ).append( value ).append( quote );
                }
            }
            parameters.append( invocation.group( 3 ).substring( parametersStart ) );
            sb.append( sourceText, start, invocation.start() )
              .append( invocation.group( 1 ) ).append( invocation.group( 2 ) ).append( parameters ).append( "}]" );
            start = invocation.end();
        }
        return sb.append( sourceText.substring( start ) ).toString();
    }

    private boolean isSamePage( final String value, final String from ) {
        return value.equals( from ) || MarkupParser.cleanLink( value ).equals( from );
    }

    /**
     *  Replaces camelcase links.
     */
    private String replaceCCReferrerString( final String sourceText, final String from, final String to ) {
        final StringBuilder sb = new StringBuilder( sourceText.length()+32 );
        final Pattern linkPattern = Pattern.compile( "\\p{Lu}+\\p{Ll}+\\p{Lu}+[\\p{L}\\p{Digit}]*" );
        final Matcher matcher = linkPattern.matcher( sourceText );
        int start = 0;
        
        while( matcher.find( start ) ) {
            final String match = matcher.group();
            sb.append( sourceText, start, matcher.start() );
            final int lastOpenBrace = sourceText.lastIndexOf( '[', matcher.start() );
            final int lastCloseBrace = sourceText.lastIndexOf( ']', matcher.start() );
            
            if( match.equals( from ) && lastCloseBrace >= lastOpenBrace ) {
                sb.append( to );
            } else {
                sb.append( match );
            }
            
            start = matcher.end();
        }
        
        sb.append( sourceText.substring( start ) );
        
        return sb.toString();
    }

    private String replaceReferrerString(final String sourceText, final String from, final String to ) {
        final StringBuilder sb = new StringBuilder( sourceText.length()+32 );
        
        // This monstrosity just looks for a JSPWiki link pattern.  But it is pretty cool for a regexp, isn't it?  If you can
        // understand this in a single reading, you have way too much time in your hands.
        final Pattern linkPattern = Pattern.compile( "([\\[~]?)\\[([^|\\]]*)(\\|)?([^|\\]]*)(\\|)?([^|\\]]*)]" );
        final Matcher matcher = linkPattern.matcher( sourceText );
        int start = 0;
        
        while( matcher.find( start ) ) {
            char charBefore = (char)-1;
            
            if( matcher.start() > 0 ) {
                charBefore = sourceText.charAt( matcher.start() - 1 );
            }
            
            if( !matcher.group(1).isEmpty() || charBefore == '~' || charBefore == '[' ) {
                //  Found an escape character, so I am escaping.
                sb.append( sourceText, start, matcher.end() );
                start = matcher.end();
                continue;
            }

            String text = matcher.group(2);
            String link = matcher.group(4);
            final String attr = matcher.group(6);
             
            if( link.isEmpty() ) {
                text = replaceSingleLink(text, from, to, true );
            } else {
                link = replaceSingleLink(link, from, to, false );
                
                //  A very simple substitution, but should work for quite a few cases.
                text = TextUtil.replaceString( text, from, to );
            }
        
            //
            //  Construct the new string
            //
            sb.append( sourceText, start, matcher.start() );
            sb.append( "[" ).append( text );
            if( !link.isEmpty() ) {
                sb.append( "|" ).append( link );
            }
            if( !attr.isEmpty() ) {
                sb.append( "|" ).append( attr );
            }
            sb.append( "]" );
            
            start = matcher.end();
        }
        
        sb.append( sourceText.substring( start ) );
        
        return sb.toString();
    }

    /**
     *  This method does a correct replacement of a single link, taking into account anchors and attachments. When {@code introduceLink}
     *  is {@code true}, the original is also the visible text, so a name with blanks is kept as the text of a new link.
     */
    private String replaceSingleLink(final String original, final String from, final String newlink, final boolean introduceLink ) {
        final int hash = original.indexOf( '#' );
        final int slash = original.indexOf( '/' );
        String realLink = original;

        if( hash != -1 ) {
            realLink = original.substring( 0, hash );
        }
        if( slash != -1 ) {
            realLink = original.substring( 0,slash );
        }

        realLink = MarkupParser.cleanLink( realLink );
        final String oldStyleRealLink = MarkupParser.wikifyLink( realLink );
        
        //WikiPage realPage  = context.getEngine().getPage( reallink );
        // WikiPage p2 = context.getEngine().getPage( from );
        
        // System.out.println("   "+reallink+" :: "+ from);
        // System.out.println("   "+p+" :: "+p2);
        
        //
        //  Yes, these point to the same page.
        //
        if( realLink.equals( from ) || original.equals( from ) || oldStyleRealLink.equals( from ) ) {
            //
            //  if the original contains blanks, then we should introduce a link, for example:  [My Page]  =>  [My Page|My Renamed Page]
            final int blank = realLink.indexOf( " ");
            
            if( introduceLink && blank != -1 ) {
                return original + "|" + newlink;
            }
            
            return newlink + ( ( hash > 0 ) ? original.substring( hash ) : "" ) + ( ( slash > 0 ) ? original.substring( slash ) : "" ) ;
        }
        
        return original;
    }

    @Override
    public String renamePage(Context context, WLR renameFrom, WLR renameTo, boolean changeReferrers) throws WikiException {
        //  Sanity checks first
        if( renameFrom == null || renameFrom.getPageName()==null || renameFrom.getPageName().isEmpty() ) {
            throw new WikiException( "From name may not be null or empty" );
        }
        if( renameTo == null || renameTo.getPageName()==null || renameTo.getPageName().isEmpty() ) {
            throw new WikiException( "To name may not be null or empty" );
        }
       
        //  Clean up the "to" -name so that it does not contain anything illegal
        final String renameToClean = MarkupParser.cleanLink( renameTo.getPageName().trim() );
        if( renameToClean.equals( renameFrom.getPageName() ) ) {
            throw new WikiException( "You cannot rename the page to itself" );
        }
        
        //  Preconditions: "from" page must exist, and "to" page must not yet exist.
        final Engine engine = context.getEngine();
        final Page fromPage = engine.getManager( PageManager.class ).getPage( renameFrom );
        if( fromPage == null ) {
            throw new WikiException("No such page "+renameFrom);
        }
        Page toPage = engine.getManager( PageManager.class ).getPage( 
                new WLR(renameToClean).setSpace(renameTo.getSpace())  );
        if( toPage != null ) {
            throw new WikiException( "Page already exists " + renameToClean );
        }
        
        final Set< String > referrers = getReferencesToChange( fromPage, renameToClean, engine );

        //  Do the actual rename by changing from the frompage to the topage, including all the attachments
        //  Remove references to attachments under old name
        final List< Attachment > attachmentsOldName = engine.getManager( AttachmentManager.class ).listAttachments( fromPage );
        for( final Attachment att: attachmentsOldName ) {
            final Page fromAttPage = engine.getManager( PageManager.class ).getPage( 
                    new WLR(att.getName()).setSpace(fromPage.getSpace()) );
            engine.getManager( ReferenceManager.class ).pageRemoved( fromAttPage );
        }

        engine.getManager( PageManager.class ).getProvider().movePage( renameFrom, 
                new WLR(renameToClean).setSpace(renameTo.getSpace()) );
        if( engine.getManager( AttachmentManager.class ).attachmentsEnabled() ) {
            engine.getManager( AttachmentManager.class ).getCurrentProvider().moveAttachmentsForPage( 
                    renameFrom.getPageName(), renameToClean );
        }
        
        //  Add a comment to the page notifying what changed.  This adds a new revision to the repo with no actual change.
        toPage = engine.getManager( PageManager.class ).getPage( 
                new WLR(renameToClean).setSpace(renameTo.getSpace()) );
        if( toPage == null ) {
            throw new ProviderException( "Rename seems to have failed for some strange reason - please check logs!" );
        }
        toPage.setAttribute( Page.CHANGENOTE, fromPage.toLocator()+ " ==> " + toPage.toLocator());
        toPage.setAuthor( context.getCurrentUser().getName() );
        engine.getManager( PageManager.class ).putPageText( toPage, 
                engine.getManager( PageManager.class ).getPureText( toPage ) );

        //  Update the references
        engine.getManager( ReferenceManager.class ).pageRemoved( fromPage );
        engine.getManager( ReferenceManager.class ).updateReferences( toPage );

        //  Update referrers
        if( changeReferrers ) {
            updateReferrers( context, fromPage, toPage, referrers );
        }

        //  re-index the page including its attachments
        engine.getManager( SearchManager.class ).reindexPage( toPage );
        
        final Collection< Attachment > attachmentsNewName = engine.getManager( AttachmentManager.class ).listAttachments( toPage );
        for( final Attachment att:attachmentsNewName ) {
            final Page toAttPage = engine.getManager( PageManager.class ).getPage( 
                    new WLR(att.getName()).setSpace(renameTo.getSpace()) );
            // add reference to attachment under new page name
            engine.getManager( ReferenceManager.class ).updateReferences( toAttPage );
            engine.getManager( SearchManager.class ).reindexPage( att );
        }

        firePageRenameEvent( renameFrom, new WLR(renameToClean).setSpace(renameTo.getSpace()), context );

        //  Done, return the new name.
        return renameToClean;
    }

    @Override
    public void firePageRenameEvent(WLR oldName, WLR newName, Context context) {
        if( WikiEventManager.isListening(this) ) {
            WikiEventManager.fireEvent(this, EventUtil.applyFrom(
                    new WikiPageRenameEvent(this, oldName.toCacheName(), newName.toCacheName()), context) );
        }
    }

}
