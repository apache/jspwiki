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
package org.apache.wiki.providers;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.Engine;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.api.exceptions.NoRequiredPropertyException;
import org.apache.wiki.api.exceptions.ProviderException;
import org.apache.wiki.api.providers.PageProvider;
import org.apache.wiki.api.search.QueryItem;
import org.apache.wiki.api.search.SearchResult;
import org.apache.wiki.api.spi.Wiki;
import org.apache.wiki.cache.CacheInfo;
import org.apache.wiki.cache.CachingManager;
import org.apache.wiki.pages.PageManager;
import org.apache.wiki.parser.MarkupParser;
import org.apache.wiki.render.RenderingManager;
import org.apache.wiki.util.ClassUtil;
import org.apache.wiki.util.Synchronizer;
import org.apache.wiki.util.TextUtil;

import java.io.IOException;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Properties;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import org.apache.wiki.api.providers.WLR;


/**
 *  Provides a caching page provider.  This class rests on top of a real provider class and provides a cache to speed things up.  Only
 *  if the cache copy of the page text has expired, we fetch it from the provider.
 *  <p>
 *  This class does not detect if someone has modified the page externally, not through JSPWiki routines.
 *  <p>
 *  Heavily based on ideas by Chris Brooking.
 *  <p>
 *  Since 2.10 uses the Ehcache library.
 *
 *  @since 1.6.4
 */
public class CachingProvider implements PageProvider {

    private static final Logger LOG = LogManager.getLogger( CachingProvider.class );

    private CachingManager cachingManager;
    private PageProvider provider;
    private Engine engine;

    private final AtomicBoolean allRequested = new AtomicBoolean();
    private final AtomicLong pages = new AtomicLong( 0L );

    /**
     * A lock used to ensure thread safety when accessing shared resources.
     * This lock provides more flexibility and capabilities than the intrinsic locking mechanism,
     * such as the ability to attempt to acquire a lock with a timeout, or to interrupt a thread
     * waiting to acquire a lock.
     *
     * @see java.util.concurrent.locks.ReentrantLock
     */
    private final ReentrantLock lock = new ReentrantLock();

    /**
     *  {@inheritDoc}
     */
    @Override
    public void initialize( final Engine engine, final Properties properties ) throws NoRequiredPropertyException, IOException {
        LOG.debug( "Initializing CachingProvider" );

        // engine is used for getting the search engine
        this.engine = engine;
        cachingManager = this.engine.getManager( CachingManager.class );
        cachingManager.registerListener( CachingManager.CACHE_PAGES, "expired", allRequested );

        //  Find and initialize real provider.
        final String classname;
        try {
            classname = TextUtil.getRequiredProperty( properties, PageManager.PROP_PAGEPROVIDER );
        } catch( final NoSuchElementException e ) {
            throw new NoRequiredPropertyException( e.getMessage(), PageManager.PROP_PAGEPROVIDER );
        }

        try {
            provider = ClassUtil.buildInstance( "org.apache.wiki.providers", classname );
            LOG.debug( "Initializing real provider class {}", provider );
            provider.initialize( engine, properties );
        } catch( final ReflectiveOperationException e ) {
            LOG.error( "Unable to instantiate provider class {}", classname, e );
            throw new IllegalArgumentException( "illegal provider class", e );
        }
    }

    private Page getPageInfoFromCache( final WLR name ) throws ProviderException {
        // Sanity check; seems to occur sometimes
        if( name == null || name.getPageName() == null) {
            return null;
        }
        return cachingManager.get( CachingManager.CACHE_PAGES, name.toCacheName(), () -> 
                provider.getPageInfo( 
                        new WLR(name.getPageName(), PageProvider.LATEST_VERSION).setSpace(name.getSpace())
                ) );
    }


    /**
     *  {@inheritDoc}
     */
    @Override
    public boolean pageExists( final String pageName, final int version ) {
        return pageExists(new WLR(pageName, version));
        
    }

    
     @Override
    public boolean pageExists(WLR locator) {
        if( locator==null || locator.getPageName() == null ) {
            return false;
        }

        final Page p;
        try {
            p = getPageInfoFromCache( locator );
        } catch( final ProviderException e ) {
            LOG.info( "Provider failed while trying to check if page exists: {}", locator );
            return false;
        }

        if( p != null ) {
            final int latestVersion = p.getVersion();
            if( locator.getVersion() == latestVersion || locator.getVersion() == LATEST_VERSION ) {
                return true;
            }

            return provider.pageExists( locator );
        }

        try {
            return getPageInfo( locator ) != null;
        } catch( final ProviderException e ) {
            LOG.info( "Provider failed while retrieving {}", locator );
        }

        return false;
        
    }
    /**
     *  {@inheritDoc}
     */
    @Override
    public boolean pageExists( final String pageName ) {
        return pageExists(new WLR(pageName));
        
    }

    /**
     *  {@inheritDoc}
     */
    @Override
    public String getPageText( final String pageName, final int version ) throws ProviderException {
        return getPageText(new WLR(pageName, version));
        
    }
    private String getTextFromCache( final WLR locator ) throws ProviderException {
        if( locator == null ) {
            return null;
        }

        return cachingManager.get( CachingManager.CACHE_PAGES_TEXT, locator.toCacheName(), () -> {
            if( pageExists( locator ) ) {
                return provider.getPageText( locator );
            }
            return null;
        } );
    }

    @Deprecated
    private String getTextFromCache( final String pageName ) throws ProviderException {
        if( pageName == null ) {
            return null;
        }

        return cachingManager.get( CachingManager.CACHE_PAGES_TEXT, pageName, () -> {
            if( pageExists( pageName ) ) {
                return provider.getPageText( pageName, PageProvider.LATEST_VERSION );
            }
            return null;
        } );
    }

    /**
     *  {@inheritDoc}
     */
    @Override
    public void putPageText( final Page page, final String text ) throws ProviderException {
        Synchronizer.synchronize(lock, () -> {
            provider.putPageText( page, text );
            page.setLastModified( new Date() );

            // Refresh caches properly
            cachingManager.remove( CachingManager.CACHE_PAGES, page.toLocator().toCacheName() );
            cachingManager.remove( CachingManager.CACHE_PAGES_TEXT, page.toLocator().toCacheName());
            cachingManager.remove( CachingManager.CACHE_PAGES_HISTORY, page.toLocator().toCacheName());

            getPageInfoFromCache( page.toLocator());
        });
        pages.incrementAndGet();
    }

    /**
     *  {@inheritDoc}
     */
    @Override
    public Collection< Page > getAllPages() throws ProviderException {
        final Collection< Page > all;
        if ( !allRequested.get() ) {
            all = provider.getAllPages();
            // Make sure that all pages are in the cache.
            Synchronizer.synchronize(lock, () -> {
                for( final Page p : all ) {
                    cachingManager.put( CachingManager.CACHE_PAGES,  p.toLocator().toCacheName(), p );
                }
                allRequested.set( true );
            });
            pages.set( all.size() );
        } else {
            final List< String > keys = cachingManager.keys( CachingManager.CACHE_PAGES );
            all = new TreeSet<>();
            for( final String key : keys ) {
                final Page cachedPage = cachingManager.get( CachingManager.CACHE_PAGES, key, () -> null );
                if( cachedPage != null ) {
                    all.add( cachedPage );
                }
            }
        }

        if( cachingManager.enabled( CachingManager.CACHE_PAGES )
                && pages.get() >= cachingManager.info( CachingManager.CACHE_PAGES ).getMaxElementsAllowed() ) {
            LOG.warn( "seems {} can't hold all pages from your page repository, " +
                    "so we're delegating on the underlying provider instead. Please consider increasing " +
                    "your cache sizes on the ehcache configuration file to avoid this behaviour", CachingManager.CACHE_PAGES );
            return provider.getAllPages();
        }

        return all;
    }

    /**
     *  {@inheritDoc}
     */
    @Override
    public Collection< Page > getAllChangedSince( final Date date ) {
        return provider.getAllChangedSince( date );
    }

    /**
     *  {@inheritDoc}
     */
    @Override
    public int getPageCount() throws ProviderException {
        return provider.getPageCount();
    }

    /**
     *  {@inheritDoc}
     */
    @Override
    public Collection< SearchResult > findPages( final QueryItem[] query ) {
        //  If the provider is a fast searcher, then just pass this request through.
        return provider.findPages( query );
        // FIXME: Does not implement fast searching
    }

    //  FIXME: Kludge: make sure that the page is also parsed and it gets all the necessary variables.
    private void refreshMetadata( final Page page ) {
        if( page != null && !page.hasMetadata() ) {
            final RenderingManager mgr = engine.getManager( RenderingManager.class );
            try {
                final String data = provider.getPageText( page.toLocator() );
                final Context ctx = Wiki.context().create( engine, page );
                final MarkupParser parser = mgr.getParser( ctx, data );

                parser.parse();
            } catch( final Exception ex ) {
                LOG.debug( "Failed to retrieve variables for wikipage {}", page );
            }
        }
    }

    /**
     *  {@inheritDoc}
     */
    @Override
    public Page getPageInfo( final String pageName, final int version ) throws ProviderException {
        return getPageInfo(new WLR(pageName, version));
        
    }

    /**
     *  {@inheritDoc}
     */
    @Override
    public List< Page > getVersionHistory( final String pageName) throws ProviderException {
        return getVersionHistory(new WLR(pageName));
    }

    /**
     * Gets the provider class name, and cache statistics (misscount and hitcount of page cache and history cache).
     *
     * @return A plain string with all the above-mentioned values.
     */
    @Override
    public String getProviderInfo() {
        return Synchronizer.synchronize(lock, () -> {
            final CacheInfo pageCacheInfo = cachingManager.info( CachingManager.CACHE_PAGES );
            final CacheInfo pageHistoryCacheInfo = cachingManager.info( CachingManager.CACHE_PAGES_HISTORY );
            return "Real provider: " + provider.getClass().getName()+
                    ". Page cache hits: " + pageCacheInfo.getHits() +
                    ". Page cache misses: " + pageCacheInfo.getMisses() +
                    ". History cache hits: " + pageHistoryCacheInfo.getHits() +
                    ". History cache misses: " + pageHistoryCacheInfo.getMisses();
        });
    }

    /**
     *  {@inheritDoc}
     */
    @Override
    public void deleteVersion( final String pageName, final int version ) throws ProviderException {
        deleteVersion(new WLR(pageName, version));
        
    }

    /**
     *  {@inheritDoc}
     */
    @Override
    public void deletePage( final String pageName ) throws ProviderException {
        deletePage(new WLR(pageName));
       
    }

    /**
     *  {@inheritDoc}
     */
    @Override
    public void movePage( final String from, final String to ) throws ProviderException {
        movePage(new WLR(from), new WLR(to));
        
    }

    /**
     *  Returns the actual used provider.
     *
     *  @since 2.0
     *  @return The real provider.
     */
    public PageProvider getRealProvider() {
        return provider;
    }

    

    @Override
    public Page getPageInfo(WLR locator) throws ProviderException {
        final Page page;
        final Page cached = getPageInfoFromCache( locator );
        final int latestcached = ( cached != null ) ? cached.getVersion() : Integer.MIN_VALUE;
        if( locator.getVersion() == PageProvider.LATEST_VERSION || locator.getVersion() == latestcached ) {
            page = cached;
        } else {
            // We do not cache old versions.
            page = provider.getPageInfo( locator );
        }
        refreshMetadata( page );
        return page;
    }

    @Override
    public List<Page> getVersionHistory(WLR locator) throws ProviderException {
        
        if( locator==null || locator.getPageName() == null ) {
            return null;
        }
        return cachingManager.get( CachingManager.CACHE_PAGES_HISTORY, locator.toCacheName(), () -> 
                provider.getVersionHistory( locator ) );
    }

    @Override
    public String getPageText(WLR locator) throws ProviderException {
        if( locator==null || locator.getPageName() == null ) {
            return null;
        }

        final String result;
        if( locator.getVersion() == PageProvider.LATEST_VERSION ) {
            result = getTextFromCache( locator );
        } else {
            final Page p = getPageInfoFromCache( locator );

            //  Or is this the latest version fetched by version number?
            if( p != null && p.getVersion() == locator.getVersion() ) {
                result = getTextFromCache( locator );
            } else {
                result = provider.getPageText( locator );
            }
        }

        return result;
    }

    @Override
    public void deleteVersion(WLR locator) throws ProviderException {
        //  Luckily, this is such a rare operation it is okay to synchronize against the whole thing.
        Synchronizer.synchronize(lock, (Synchronizer.ThrowingRunnable<ProviderException>) () -> {
            final Page cached = getPageInfoFromCache( locator );
            final int latestcached = ( cached != null ) ? cached.getVersion() : Integer.MIN_VALUE;

            //  If we have this version cached, remove from cache.
            if( locator.getVersion() == PageProvider.LATEST_VERSION || locator.getVersion() == latestcached ) {
                cachingManager.remove( CachingManager.CACHE_PAGES, locator.toCacheName() );
                cachingManager.remove( CachingManager.CACHE_PAGES_TEXT, locator.toCacheName() );
            }

            provider.deleteVersion( locator );
            cachingManager.remove( CachingManager.CACHE_PAGES_HISTORY, locator.toCacheName() );
        });
        if( locator.getVersion() == PageProvider.LATEST_VERSION ) {
            pages.decrementAndGet();
        }
    }

    @Override
    public void deletePage(WLR locator) throws ProviderException {
         //  See note in deleteVersion().
        Synchronizer.synchronize(lock, () -> {
            cachingManager.put( CachingManager.CACHE_PAGES, locator.toCacheName(), null );
            cachingManager.put( CachingManager.CACHE_PAGES_TEXT, locator.toCacheName(), null );
            cachingManager.put( CachingManager.CACHE_PAGES_HISTORY, locator.toCacheName(), null );
            provider.deletePage( locator );
        });
        pages.decrementAndGet();
    }

    @Override
    public void movePage(WLR from, WLR to) throws ProviderException {
        provider.movePage( from, to );
        Synchronizer.synchronize(lock, () -> {
            // Clear any cached version of the old page and new page
            cachingManager.remove( CachingManager.CACHE_PAGES, from.toCacheName() );
            cachingManager.remove( CachingManager.CACHE_PAGES_TEXT, from.toCacheName() );
            cachingManager.remove( CachingManager.CACHE_PAGES_HISTORY, from.toCacheName() );
            LOG.debug( "Removing to page {} from cache", to );
            cachingManager.remove( CachingManager.CACHE_PAGES, to.toCacheName() );
            cachingManager.remove( CachingManager.CACHE_PAGES_TEXT, to.toCacheName() );
            cachingManager.remove( CachingManager.CACHE_PAGES_HISTORY, to.toCacheName() );
        });
    }

}
