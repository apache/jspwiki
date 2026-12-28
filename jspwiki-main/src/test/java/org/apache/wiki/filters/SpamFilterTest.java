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

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.apache.oro.text.regex.Perl5Compiler;
import org.apache.wiki.TestEngine;
import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.ContextEnum;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.api.spi.Wiki;
import org.apache.wiki.auth.user.UserProfile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Covers JSPWIKI-117: when a Context has no real WikiPage behind it (e.g. the WIKI_PREFS context used by
 * UserPreferences.jsp for account creation), the spam log should not misreport the engine's front page as the
 * page being acted upon.
 */
public class SpamFilterTest {

    private final TestEngine m_engine = TestEngine.build();
    private CapturingAppender m_appender;
    private Logger m_spamLogger;

    @BeforeEach
    public void setUp() {
        m_spamLogger = ( Logger )LogManager.getLogger( "SpamLog" );
        m_appender = new CapturingAppender( "SpamFilterTestAppender" );
        m_appender.start();
        m_spamLogger.addAppender( m_appender );
        m_spamLogger.setLevel( Level.ALL );
    }

    @AfterEach
    public void tearDown() {
        m_spamLogger.removeAppender( m_appender );
        m_appender.stop();
    }

    @Test
    public void testAccountCreationRejectionLogsRequestContextNotFrontPage() throws Exception {
        final Context prefsContext = Wiki.context().create( m_engine, null, ContextEnum.WIKI_PREFS.getRequestContext() );
        Assertions.assertNull( prefsContext.getTarget(), "WIKI_PREFS has no real page target" );
        Assertions.assertEquals( "Main", prefsContext.getPage().getName(), "falls back to the front page to avoid NPEs" );

        rejectWithSpamPattern( prefsContext );

        final String logged = lastLoggedLine();
        Assertions.assertTrue( logged.contains( "\"prefs\"" ), "should log the request context, not a page: " + logged );
        Assertions.assertFalse( logged.contains( "\"Main\"" ), "must not misreport the front page fallback: " + logged );
    }

    @Test
    public void testRealPageEditRejectionStillLogsThatPage() throws Exception {
        final Page mainPage = Wiki.contents().page( m_engine, "Main" );
        final Context editContext = Wiki.context().create( m_engine, mainPage );
        editContext.setRequestContext( ContextEnum.PAGE_EDIT.getRequestContext() );
        Assertions.assertNotNull( editContext.getTarget(), "a real page edit is targeted at a WikiPage" );

        rejectWithSpamPattern( editContext );

        final String logged = lastLoggedLine();
        Assertions.assertTrue( logged.contains( "\"Main\"" ), "a real edit of Main must still log Main: " + logged );
    }

    /** Rejects a bogus user profile via the spam word list, exercising SpamFilter#log() through the real call path. */
    private void rejectWithSpamPattern( final Context context ) throws Exception {
        final SpamFilter filter = new SpamFilter();
        final Field spamPatterns = SpamFilter.class.getDeclaredField( "m_spamPatterns" );
        spamPatterns.setAccessible( true );
        spamPatterns.set( filter, Collections.singletonList( new Perl5Compiler().compile( "badspammer" ) ) );

        final UserProfile profile = mock( UserProfile.class );
        when( profile.getEmail() ).thenReturn( "badspammer@example.com" );
        when( profile.getFullname() ).thenReturn( "Spammer" );
        when( profile.getLoginName() ).thenReturn( "spammer" );

        Assertions.assertFalse( filter.isValidUserProfile( context, profile ), "profile should have been rejected" );
    }

    private String lastLoggedLine() {
        final List< String > messages = m_appender.getMessages();
        Assertions.assertFalse( messages.isEmpty(), "SpamLog should have received a REJECTED entry" );
        return messages.get( messages.size() - 1 );
    }

    /** Minimal in-memory appender used to inspect what SpamFilter actually writes to the "SpamLog" logger. */
    private static final class CapturingAppender extends AbstractAppender {

        private final List< String > m_messages = new ArrayList<>();

        CapturingAppender( final String name ) {
            super( name, null, PatternLayout.createDefaultLayout(), false, Property.EMPTY_ARRAY );
        }

        @Override
        public void append( final LogEvent event ) {
            m_messages.add( event.getMessage().getFormattedMessage() );
        }

        List< String > getMessages() {
            return m_messages;
        }
    }

}
