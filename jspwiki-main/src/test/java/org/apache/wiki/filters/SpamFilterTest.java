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

import jakarta.servlet.http.HttpServletRequest;
import org.apache.wiki.HttpMockFactory;
import org.apache.wiki.api.core.Page;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class SpamFilterTest {

    @Test
    void getSpamHashIsUnaffectedByRemoteAddressChange() {
        final Page page = Mockito.mock( Page.class );
        Mockito.when( page.getLastModified() ).thenReturn( new Date( 1_700_000_000_000L ) );

        final HttpServletRequest requestFromEditLoad = HttpMockFactory.createHttpRequest();
        Mockito.doReturn( "203.0.113.10" ).when( requestFromEditLoad ).getRemoteAddr();

        final HttpServletRequest requestFromSave = HttpMockFactory.createHttpRequest();
        Mockito.doReturn( "203.0.113.99" ).when( requestFromSave ).getRemoteAddr();

        final String hashAtEditLoad = SpamFilter.getSpamHash( page, requestFromEditLoad );
        final String hashAtSave = SpamFilter.getSpamHash( page, requestFromSave );

        assertEquals( hashAtEditLoad, hashAtSave );
    }

    @Test
    void getSpamHashChangesWhenPageIsActuallyModified() {
        final Page unmodified = Mockito.mock( Page.class );
        Mockito.when( unmodified.getLastModified() ).thenReturn( new Date( 1_700_000_000_000L ) );

        final Page modified = Mockito.mock( Page.class );
        Mockito.when( modified.getLastModified() ).thenReturn( new Date( 1_700_000_001_000L ) );

        final HttpServletRequest request = HttpMockFactory.createHttpRequest();

        assertNotEquals( SpamFilter.getSpamHash( unmodified, request ), SpamFilter.getSpamHash( modified, request ) );
    }

}
