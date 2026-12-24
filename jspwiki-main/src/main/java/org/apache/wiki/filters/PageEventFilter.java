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

package org.apache.wiki.filters;

import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.Engine;
import org.apache.wiki.api.exceptions.FilterException;
import org.apache.wiki.api.filters.BasePageFilter;
import org.apache.wiki.event.WikiEventListener;
import org.apache.wiki.event.WikiEventManager;
import org.apache.wiki.event.WikiPageEvent;
import org.apache.wiki.util.Synchronizer;

import java.util.Properties;
import org.apache.wiki.security.EventUtil;
import java.util.concurrent.locks.ReentrantLock;

/**
  * Fires WikiPageEvents for page events.
  * <p>
  * Adding a PageEventFilter to the FilterManager will automatically attach an event delegate with the WikiEventManager to provide for
  * firing and listener management. All that remains is then adding the listener to the filter via the WikiEventManager. This is quite
  * simple:
  * </p>
  * <pre>
  *    PageEventFilter filter = new PageEventFilter();
  *    engine.getFilterManager().addPageFilter(filter,5000);
  *    // attach listener to filter
  *    WikiEventManager.addWikiEventListener(filter,listener);
  * </pre>
  * <p>
  * This class provides convenience methods for adding and removing WikiEventListeners.
  * </p>
  *
  * @see org.apache.wiki.event.WikiEventManager
  */
public class PageEventFilter extends BasePageFilter {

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
     * Called whenever a new PageFilter is instantiated and reset.
     */
    @Override
    public void initialize( final Engine engine, final Properties properties ) throws FilterException {
        super.initialize( engine, properties );
    }

    /**
     * This method is called whenever a page has been loaded from the provider, but not yet been sent through the TranslatorReader.
     * Note that you cannot do HTML translation here, because TranslatorReader is likely to escape it.
     *
     * @param wikiContext The current wikicontext.
     * @param content WikiMarkup.
     */
    @Override
    public String preTranslate( final Context wikiContext, final String content ) {
        fireEvent( WikiPageEvent.PRE_TRANSLATE, wikiContext );
        return content;
    }


    /**
     * This method is called after a page has been fed through the TranslatorReader, so anything you are seeing here is translated content.
     * If you want to do any of your own WikiMarkup2HTML translation, do it here.
     */
    @Override
    public String postTranslate( final Context wikiContext, final String htmlContent ) {
        fireEvent( WikiPageEvent.POST_TRANSLATE, wikiContext );
        return htmlContent;
    }


    /**
      * This method is called before the page has been saved to the PageProvider.
      */
    @Override
    public String preSave( final Context wikiContext, final String content ) {
        fireEvent( WikiPageEvent.PRE_SAVE, wikiContext );
        return content;
    }


    /**
      * This method is called after the page has been successfully saved. If the saving fails for any reason, then this method will not
      * be called.
      * <p>
      * Since the result is discarded from this method, this is only useful for things like counters, etc.
      */
    @Override
    public void postSave( final Context wikiContext, final String content ) {
        fireEvent( WikiPageEvent.POST_SAVE, wikiContext );
    }


    // events processing .......................................................

    /**
     *  Registers a WikiEventListener with this instance. This is a convenience method.
     *
     * @param listener the event listener
     */
    public final void addWikiEventListener( final WikiEventListener listener ) {
        Synchronizer.synchronize(lock, () -> {
            WikiEventManager.addWikiEventListener( this, listener );
        });
    }

    /**
     *  Un-registers a WikiEventListener with this instance. This is a convenience method.
     *
     * @param listener the event listener
     */
    public final void removeWikiEventListener( final WikiEventListener listener ) {
        Synchronizer.synchronize(lock, () -> {
            WikiEventManager.removeWikiEventListener( this, listener );
        });
    }

    /**
     *  Fires a WikiPageEvent of the provided type and page name to all registered listeners. Only <tt>PAGE_LOCK</tt> and
     *  <tt>PAGE_UNLOCK</tt> event types will fire an event; other event types are ignored.
     *
     * @see org.apache.wiki.event.WikiPageEvent
     * @param type      the WikiPageEvent type to be fired.
     * @param context   the WikiContext of the event.
     */
    protected final void fireEvent( final int type, final Context context ) {
        if( WikiEventManager.isListening(this ) && WikiPageEvent.isValidType( type ) ) {
            final WikiPageEvent event = new WikiPageEvent( context.getEngine(), type, context.getPage().toLocator().toCacheName() );
            EventUtil.applyFrom(event, context);
            WikiEventManager.fireEvent(this, event );
        }
    }

}
