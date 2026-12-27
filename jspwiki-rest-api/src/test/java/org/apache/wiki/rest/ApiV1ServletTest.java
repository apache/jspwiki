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
package org.apache.wiki.rest;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.wiki.HttpMockFactory;
import org.apache.wiki.TestEngine;
import org.apache.wiki.api.core.Attachment;
import org.apache.wiki.api.core.Session;
import org.apache.wiki.api.spi.Wiki;
import org.apache.wiki.api.exceptions.FilterException;
import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.filters.BasePageFilter;
import org.apache.wiki.attachment.AttachmentManager;
import org.apache.wiki.auth.AuthenticationManager;
import org.apache.wiki.auth.AuthorizationManager;
import org.apache.wiki.auth.UserManager;
import org.apache.wiki.auth.Users;
import org.apache.wiki.auth.token.ApiTokenManager;
import org.apache.wiki.auth.user.UserDatabase;
import org.apache.wiki.auth.user.UserProfile;
import org.apache.wiki.auth.permissions.PagePermission;
import org.apache.wiki.auth.permissions.PermissionFactory;
import org.apache.wiki.auth.permissions.WikiPermission;
import org.apache.wiki.http.filter.CsrfProtectionFilter;
import org.apache.wiki.filters.FilterManager;
import org.apache.wiki.pages.PageManager;
import org.apache.wiki.search.SearchManager;
import org.apache.wiki.workflow.WorkflowManager;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

class ApiV1ServletTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Map< String, Object > CONTRACT = contract();
    private static final String VIEW_ALL = "grant principal org.apache.wiki.auth.authorize.Role \"All\" {\n"
                                          + "    permission org.apache.wiki.auth.permissions.PagePermission \"*:*\", \"view\";\n};\n";
    private static final String EDIT_AUTHENTICATED = "grant principal org.apache.wiki.auth.authorize.Role \"Authenticated\" {\n"
                                                    + "    permission org.apache.wiki.auth.permissions.PagePermission \"*:*\", \"edit\";\n};\n";

    private TestEngine engine;

    @AfterEach
    void tearDown() {
        if( engine != null ) {
            engine.stop();
        }
    }

    @Test
    void searchAnswersWithTheContract() throws Exception {
        startEngine( null );
        engine.saveText( "ApiSearchPage", "The dawn of the third age of mankind." );
        engine.saveText( "ApiSearchOther", "Another page about mankind." );

        final Reply[] reply = new Reply[ 1 ];
        Awaitility.await( "both pages are indexed" ).ignoreExceptions().until( () -> {
            reply[ 0 ] = search( null, "query", "mankind" );
            return reply[ 0 ].json().size() == 2;
        } );

        assertMatchesContract( "get", "/search", reply[ 0 ] );
        Assertions.assertEquals( 200, reply[ 0 ].status );
        final JsonNode first = reply[ 0 ].json().get( 0 );
        Assertions.assertTrue( first.get( "page" ).asString().startsWith( "ApiSearch" ) );
    }

    @Test
    void searchWithoutMatchesAnswersWithAnEmptyList() throws Exception {
        startEngine( null );

        final Reply[] answer = new Reply[ 1 ];
        Awaitility.await( "the index is built" ).until( () -> {
            answer[ 0 ] = search( null, "query", "nothingwillmatchthis" );
            return answer[ 0 ].status != 503;
        } );
        final Reply reply = answer[ 0 ];

        assertMatchesContract( "get", "/search", reply );
        Assertions.assertEquals( 200, reply.status );
        Assertions.assertEquals( 0, reply.json().size() );
    }

    @Test
    void searchReturnsAtMostMaxEntries() throws Exception {
        startEngine( null );
        engine.saveText( "ApiMaxOne", "common words here" );
        engine.saveText( "ApiMaxTwo", "common words there" );
        Awaitility.await( "both pages are indexed" ).ignoreExceptions().until( () -> search( null, "query", "common" ).json().size() == 2 );

        final Reply reply = search( null, "query", "common", "max", "1" );

        assertMatchesContract( "get", "/search", reply );
        Assertions.assertEquals( 1, reply.json().size() );
    }

    @Test
    void searchWithoutQueryIsABadRequest() throws Exception {
        startEngine( null );

        final Reply reply = search( null );

        assertMatchesContract( "get", "/search", reply );
        Assertions.assertEquals( 400, reply.status );
    }

    @Test
    void searchWithAQueryThatCannotBeParsedIsABadRequest() throws Exception {
        startEngine( null );

        final Reply[] answer = new Reply[ 1 ];
        Awaitility.await( "the index is built" ).until( () -> {
            answer[ 0 ] = search( null, "query", "\"unbalanced" );
            return answer[ 0 ].status != 503;
        } );
        final Reply reply = answer[ 0 ];

        assertMatchesContract( "get", "/search", reply );
        Assertions.assertEquals( 400, reply.status );
    }

    @Test
    void searchWithAMaxThatIsNotAPositiveIntegerIsABadRequest() throws Exception {
        startEngine( null );

        for( final String max : new String[] { "0", "-3", "many", "" } ) {
            final Reply reply = search( null, "query", "mankind", "max", max );

            assertMatchesContract( "get", "/search", reply );
            Assertions.assertEquals( 400, reply.status, "max=" + max );
        }
    }

    @Test
    void searchByAnAnonymousCallerWithoutPermissionIs401( @TempDir final Path dir ) throws Exception {
        startEngine( policy( dir, "Authenticated" ) );

        final Reply reply = search( null, "query", "mankind" );

        assertMatchesContract( "get", "/search", reply );
        Assertions.assertEquals( 401, reply.status );
    }

    @Test
    void searchByALoggedInCallerWithoutPermissionIs403( @TempDir final Path dir ) throws Exception {
        startEngine( policy( dir, "Admin" ) );
        final HttpServletRequest request = request( "query", "mankind" );
        final Session session = Wiki.session().find( engine, request );
        engine.getManager( AuthenticationManager.class ).login( session, request, Users.JANNE, Users.JANNE_PASS );
        Assertions.assertTrue( session.isAuthenticated() );

        final Reply reply = call( request );

        assertMatchesContract( "get", "/search", reply );
        Assertions.assertEquals( 403, reply.status );
    }

    @Test
    void searchBeforeTheIndexIsBuiltIs503() throws Exception {
        startEngine( null, "600" );

        final Reply reply = search( null, "query", "mankind" );

        assertMatchesContract( "get", "/search", reply );
        Assertions.assertEquals( 503, reply.status );
    }

    @Test
    void suggestionsAnswerWithTheContract() throws Exception {
        startEngine( null );
        engine.saveText( "ApiSugOne", "one" );
        engine.saveText( "ApiSugTwo", "two" );
        engine.saveText( "ApiOther", "other" );

        final Reply reply = call( requestTo( "/search/suggestions", "query", "ApiSug" ) );

        assertMatchesContract( "get", "/search/suggestions", reply );
        Assertions.assertEquals( 200, reply.status );
        Assertions.assertEquals( Set.of( "ApiSugOne", "ApiSugTwo" ), names( reply ) );
    }

    @Test
    void suggestionsReturnAtMostMaxEntries() throws Exception {
        startEngine( null );
        engine.saveText( "ApiSugOne", "one" );
        engine.saveText( "ApiSugTwo", "two" );

        final Reply reply = call( requestTo( "/search/suggestions", "query", "ApiSug", "max", "1" ) );

        assertMatchesContract( "get", "/search/suggestions", reply );
        Assertions.assertEquals( 1, reply.json().size() );
    }

    @Test
    void suggestionsLeaveOutThePagesTheCallerMayNotView() throws Exception {
        startEngine( null );
        engine.saveText( "ApiSugOpen", "open" );
        engine.saveText( "ApiSugSecret", "[{ALLOW view Admin}] secret" );

        final Reply reply = call( requestTo( "/search/suggestions", "query", "ApiSug" ) );

        assertMatchesContract( "get", "/search/suggestions", reply );
        Assertions.assertEquals( Set.of( "ApiSugOpen" ), names( reply ) );
    }

    @Test
    void suggestionsWithoutQueryAreABadRequest() throws Exception {
        startEngine( null );

        final Reply reply = call( requestTo( "/search/suggestions" ) );

        assertMatchesContract( "get", "/search/suggestions", reply );
        Assertions.assertEquals( 400, reply.status );
    }

    @Test
    void suggestionsByAnAnonymousCallerWithoutPermissionAre401( @TempDir final Path dir ) throws Exception {
        startEngine( policy( dir, "Authenticated" ) );

        final Reply reply = call( requestTo( "/search/suggestions", "query", "Api" ) );

        assertMatchesContract( "get", "/search/suggestions", reply );
        Assertions.assertEquals( 401, reply.status );
    }

    @Test
    void pluginsAnswerWithTheContractSortedByDisplayName() throws Exception {
        startEngine( null );

        final Reply reply = call( requestTo( "/plugins" ) );

        assertMatchesContract( "get", "/plugins", reply );
        Assertions.assertEquals( 200, reply.status );
        final List< String > displayNames = new ArrayList<>();
        reply.json().forEach( entry -> displayNames.add( entry.get( "displayName" ).asString() ) );
        Assertions.assertFalse( displayNames.isEmpty(), "the wiki has plugins" );
        final List< String > sorted = new ArrayList<>( displayNames );
        sorted.sort( null );
        Assertions.assertEquals( sorted, displayNames );
    }

    @Test
    void pluginsByALoggedInCallerWithoutPermissionAre403( @TempDir final Path dir ) throws Exception {
        startEngine( policy( dir, "Admin" ) );
        final HttpServletRequest request = requestTo( "/plugins" );
        final Session session = Wiki.session().find( engine, request );
        engine.getManager( AuthenticationManager.class ).login( session, request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( request );

        assertMatchesContract( "get", "/plugins", reply );
        Assertions.assertEquals( 403, reply.status );
    }

    @Test
    void anUnknownResourceIs404() throws Exception {
        startEngine( null );
        final HttpServletRequest request = request();
        Mockito.doReturn( "/nothing" ).when( request ).getPathInfo();

        final Reply reply = call( request );

        Assertions.assertEquals( 404, reply.status );
        Assertions.assertEquals( 404, reply.json().get( "status" ).asInt() );
    }

    @Test
    void pageAnswersWithTheContract() throws Exception {
        startEngine( null );
        engine.saveText( "ApiReadPage", "Some *markup* here." );

        final Reply reply = call( requestTo( "/pages/ApiReadPage" ) );

        assertMatchesContract( "get", "/pages/{name}", reply );
        Assertions.assertEquals( 200, reply.status );
        final JsonNode page = reply.json();
        Assertions.assertEquals( "ApiReadPage", page.get( "name" ).asString() );
        Assertions.assertEquals( 1, page.get( "version" ).asInt() );
        Assertions.assertTrue( page.get( "text" ).asString().contains( "Some *markup* here." ) );
    }

    @Test
    void pageInAnOlderVersionAnswersWithThatText() throws Exception {
        startEngine( null, "0", "VersioningFileProvider" );
        engine.saveText( "ApiReadVersions", "first text" );
        engine.saveText( "ApiReadVersions", "second text" );

        final Reply latest = call( requestTo( "/pages/ApiReadVersions" ) );
        final Reply first = call( requestTo( "/pages/ApiReadVersions", "version", "1" ) );

        assertMatchesContract( "get", "/pages/{name}", first );
        Assertions.assertEquals( 2, latest.json().get( "version" ).asInt() );
        Assertions.assertTrue( latest.json().get( "text" ).asString().contains( "second text" ) );
        Assertions.assertEquals( 1, first.json().get( "version" ).asInt() );
        Assertions.assertTrue( first.json().get( "text" ).asString().contains( "first text" ) );
    }

    @Test
    void pageThatDoesNotExistIs404() throws Exception {
        startEngine( null );

        final Reply reply = call( requestTo( "/pages/ApiNoSuchPage" ) );

        assertMatchesContract( "get", "/pages/{name}", reply );
        Assertions.assertEquals( 404, reply.status );
    }

    @Test
    void pageWithAVersionThatIsNotAPositiveIntegerIsABadRequest() throws Exception {
        startEngine( null );
        engine.saveText( "ApiReadBadVersion", "text" );

        for( final String version : new String[] { "0", "-1", "last", "" } ) {
            final Reply reply = call( requestTo( "/pages/ApiReadBadVersion", "version", version ) );

            assertMatchesContract( "get", "/pages/{name}", reply );
            Assertions.assertEquals( 400, reply.status, "version=" + version );
        }
    }

    @Test
    void pageTheCallerMayNotViewIs401ForAnAnonymousCallerAnd403ForALoggedInOne() throws Exception {
        startEngine( null );
        engine.saveText( "ApiReadSecret", "[{ALLOW view Admin}] secret" );

        final Reply anonymous = call( requestTo( "/pages/ApiReadSecret" ) );
        final HttpServletRequest request = requestTo( "/pages/ApiReadSecret" );
        final Session session = Wiki.session().find( engine, request );
        engine.getManager( AuthenticationManager.class ).login( session, request, Users.JANNE, Users.JANNE_PASS );
        final Reply loggedIn = call( request );

        assertMatchesContract( "get", "/pages/{name}", anonymous );
        assertMatchesContract( "get", "/pages/{name}", loggedIn );
        Assertions.assertEquals( 401, anonymous.status );
        Assertions.assertEquals( 403, loggedIn.status );
        Assertions.assertFalse( anonymous.body.toString().contains( "secret" ) );
        Assertions.assertFalse( loggedIn.body.toString().contains( "secret" ) );
    }

    @Test
    void historyAnswersWithTheVersionsLatestFirst() throws Exception {
        startEngine( null, "0", "VersioningFileProvider" );
        engine.saveText( "ApiReadHistory", "one" );
        engine.saveText( "ApiReadHistory", "two" );
        engine.saveText( "ApiReadHistory", "three" );

        final Reply reply = call( requestTo( "/pages/ApiReadHistory/history" ) );

        assertMatchesContract( "get", "/pages/{name}/history", reply );
        Assertions.assertEquals( 200, reply.status );
        final List< Integer > versions = new ArrayList<>();
        reply.json().forEach( entry -> versions.add( entry.get( "version" ).asInt() ) );
        Assertions.assertEquals( List.of( 3, 2, 1 ), versions );
    }

    @Test
    void historyOfAPageWithoutOldVersionsListsTheCurrentOne() throws Exception {
        startEngine( null, "0", "VersioningFileProvider" );
        Files.write( Path.of( engine.getWikiProperties().getProperty( "jspwiki.fileSystemProvider.pageDir" ), "ApiReadByHand.txt" ),
                     "put here by hand".getBytes( StandardCharsets.UTF_8 ) );

        final Reply reply = call( requestTo( "/pages/ApiReadByHand/history" ) );

        assertMatchesContract( "get", "/pages/{name}/history", reply );
        Assertions.assertEquals( 200, reply.status );
        Assertions.assertEquals( 1, reply.json().size() );
        Assertions.assertEquals( 1, reply.json().get( 0 ).get( "version" ).asInt() );
    }

    @Test
    void historyOfAPageThatDoesNotExistIs404() throws Exception {
        startEngine( null );

        final Reply reply = call( requestTo( "/pages/ApiNoSuchPage/history" ) );

        assertMatchesContract( "get", "/pages/{name}/history", reply );
        Assertions.assertEquals( 404, reply.status );
    }

    @Test
    void historyOfAPageTheCallerMayNotViewIs401() throws Exception {
        startEngine( null );
        engine.saveText( "ApiReadSecretHistory", "[{ALLOW view Admin}] secret" );

        final Reply reply = call( requestTo( "/pages/ApiReadSecretHistory/history" ) );

        assertMatchesContract( "get", "/pages/{name}/history", reply );
        Assertions.assertEquals( 401, reply.status );
    }

    @Test
    void attachmentsAnswerWithTheContract() throws Exception {
        startEngine( null );
        engine.saveText( "ApiReadAttachments", "text" );
        final Attachment attachment = Wiki.contents().attachment( engine, "ApiReadAttachments", "b.txt" );
        engine.getManager( AttachmentManager.class ).storeAttachment( attachment, new ByteArrayInputStream( "hello".getBytes( StandardCharsets.UTF_8 ) ) );
        final Attachment other = Wiki.contents().attachment( engine, "ApiReadAttachments", "a.txt" );
        engine.getManager( AttachmentManager.class ).storeAttachment( other, new ByteArrayInputStream( "hi".getBytes( StandardCharsets.UTF_8 ) ) );

        final Reply reply = call( requestTo( "/pages/ApiReadAttachments/attachments" ) );

        assertMatchesContract( "get", "/pages/{name}/attachments", reply );
        Assertions.assertEquals( 200, reply.status );
        final JsonNode entries = reply.json();
        Assertions.assertEquals( 2, entries.size() );
        Assertions.assertEquals( "a.txt", entries.get( 0 ).get( "name" ).asString() );
        Assertions.assertEquals( 2, entries.get( 0 ).get( "size" ).asInt() );
        Assertions.assertEquals( "b.txt", entries.get( 1 ).get( "name" ).asString() );
    }

    @Test
    void attachmentsOfAPageWithoutAttachmentsAreAnEmptyList() throws Exception {
        startEngine( null );
        engine.saveText( "ApiReadNoAttachments", "text" );

        final Reply reply = call( requestTo( "/pages/ApiReadNoAttachments/attachments" ) );

        assertMatchesContract( "get", "/pages/{name}/attachments", reply );
        Assertions.assertEquals( 200, reply.status );
        Assertions.assertEquals( 0, reply.json().size() );
    }

    @Test
    void attachmentsOfAPageTheCallerMayNotViewAre401() throws Exception {
        startEngine( null );
        engine.saveText( "ApiReadSecretAttachments", "[{ALLOW view Admin}] secret" );

        final Reply reply = call( requestTo( "/pages/ApiReadSecretAttachments/attachments" ) );

        assertMatchesContract( "get", "/pages/{name}/attachments", reply );
        Assertions.assertEquals( 401, reply.status );
    }

    @Test
    void attachmentsOfAPageThatDoesNotExistAre404() throws Exception {
        startEngine( null );

        final Reply reply = call( requestTo( "/pages/ApiNoSuchPage/attachments" ) );

        assertMatchesContract( "get", "/pages/{name}/attachments", reply );
        Assertions.assertEquals( 404, reply.status );
    }

    private void store( final String page, final String file, final String content ) throws Exception {
        final Attachment attachment = Wiki.contents().attachment( engine, page, file );
        engine.getManager( AttachmentManager.class ).storeAttachment( attachment, new ByteArrayInputStream( content.getBytes( StandardCharsets.UTF_8 ) ) );
    }

    @Test
    void anAttachmentIsDownloadedWithItsContentAndTypeAsADownload() throws Exception {
        startEngine( null );
        engine.saveText( "ApiDownload", "text" );
        store( "ApiDownload", "b.txt", "hello" );
        Mockito.doReturn( "text/plain" ).when( engine.getServletContext() ).getMimeType( "b.txt" );

        final Reply reply = call( requestTo( "/pages/ApiDownload/attachments/b.txt" ) );

        Assertions.assertEquals( 200, reply.status );
        Assertions.assertEquals( "text/plain", reply.contentType );
        Assertions.assertEquals( "hello", reply.bytes.toString( StandardCharsets.UTF_8 ) );
        Assertions.assertEquals( 5, reply.length );
        Assertions.assertEquals( "attachment; filename=\"b.txt\";", reply.headers.get( "Content-Disposition" ) );
        Assertions.assertEquals( "nosniff", reply.headers.get( "X-Content-Type-Options" ) );
    }

    @Test
    void anAttachmentOfAnUnknownTypeIsSentAsOctetStream() throws Exception {
        startEngine( null );
        engine.saveText( "ApiDownloadType", "text" );
        store( "ApiDownloadType", "data.zzzz", "1234" );

        final Reply reply = call( requestTo( "/pages/ApiDownloadType/attachments/data.zzzz" ) );

        Assertions.assertEquals( 200, reply.status );
        Assertions.assertEquals( "application/octet-stream", reply.contentType );
    }

    @Test
    void aWebPageAsAttachmentIsNeverSentInline() throws Exception {
        startEngine( null );
        engine.saveText( "ApiDownloadHtml", "text" );
        store( "ApiDownloadHtml", "x.html", "<script>alert(1)</script>" );
        Mockito.doReturn( "text/html" ).when( engine.getServletContext() ).getMimeType( "x.html" );

        final Reply reply = call( requestTo( "/pages/ApiDownloadHtml/attachments/x.html" ) );

        Assertions.assertEquals( 200, reply.status );
        Assertions.assertTrue( reply.headers.get( "Content-Disposition" ).startsWith( "attachment;" ), reply.headers.toString() );
        Assertions.assertEquals( "nosniff", reply.headers.get( "X-Content-Type-Options" ) );
    }

    @Test
    void aVersionOfAnAttachmentCanBeDownloaded() throws Exception {
        startEngine( null );
        engine.saveText( "ApiDownloadVersions", "text" );
        store( "ApiDownloadVersions", "v.txt", "first" );
        store( "ApiDownloadVersions", "v.txt", "second" );

        final Reply latest = call( requestTo( "/pages/ApiDownloadVersions/attachments/v.txt" ) );
        final Reply first = call( requestTo( "/pages/ApiDownloadVersions/attachments/v.txt", "version", "1" ) );

        Assertions.assertEquals( "second", latest.bytes.toString( StandardCharsets.UTF_8 ) );
        Assertions.assertEquals( "first", first.bytes.toString( StandardCharsets.UTF_8 ) );
    }

    @Test
    void anAttachmentThatDoesNotExistIs404() throws Exception {
        startEngine( null );
        engine.saveText( "ApiDownloadMissing", "text" );

        final Reply reply = call( requestTo( "/pages/ApiDownloadMissing/attachments/none.txt" ) );

        assertMatchesContract( "get", "/pages/{name}/attachments/{file}", reply );
        Assertions.assertEquals( 404, reply.status );
    }

    @Test
    void anAttachmentOfAPageThatDoesNotExistIs404() throws Exception {
        startEngine( null );

        final Reply reply = call( requestTo( "/pages/ApiDownloadNoPage/attachments/a.txt" ) );

        assertMatchesContract( "get", "/pages/{name}/attachments/{file}", reply );
        Assertions.assertEquals( 404, reply.status );
    }

    @Test
    void anAttachmentOfAPageTheCallerMayNotViewIs401AndItsContentIsNotSent() throws Exception {
        startEngine( null );
        engine.saveText( "ApiDownloadSecret", "[{ALLOW view Admin}] secret" );
        store( "ApiDownloadSecret", "s.txt", "secret content" );

        final Reply reply = call( requestTo( "/pages/ApiDownloadSecret/attachments/s.txt" ) );

        assertMatchesContract( "get", "/pages/{name}/attachments/{file}", reply );
        Assertions.assertEquals( 401, reply.status );
        Assertions.assertEquals( 0, reply.bytes.size() );
    }

    @Test
    void aFileNameThatLeavesTheDirectoryIs400() throws Exception {
        startEngine( null );
        engine.saveText( "ApiDownloadDots", "text" );

        final Reply reply = call( requestTo( "/pages/ApiDownloadDots/attachments/..", "version", "1" ) );

        assertMatchesContract( "get", "/pages/{name}/attachments/{file}", reply );
        Assertions.assertEquals( 400, reply.status );
    }

    @Test
    void aVersionThatIsNotANumberIs400() throws Exception {
        startEngine( null );
        engine.saveText( "ApiDownloadBadVersion", "text" );
        store( "ApiDownloadBadVersion", "a.txt", "a" );

        final Reply reply = call( requestTo( "/pages/ApiDownloadBadVersion/attachments/a.txt", "version", "x" ) );

        assertMatchesContract( "get", "/pages/{name}/attachments/{file}", reply );
        Assertions.assertEquals( 400, reply.status );
    }

    @Test
    void theDifferenceBetweenTwoVersionsAnswersWithTheContract() throws Exception {
        startEngine( null, "0", "VersioningFileProvider" );
        engine.saveText( "ApiDiff", "first line" );
        engine.saveText( "ApiDiff", "first line\nsecond added line" );

        final Reply reply = call( requestTo( "/pages/ApiDiff/diff", "from", "1", "to", "2" ) );

        assertMatchesContract( "get", "/pages/{name}/diff", reply );
        Assertions.assertEquals( 200, reply.status );
        Assertions.assertEquals( "ApiDiff", reply.json().get( "name" ).asString() );
        Assertions.assertEquals( 1, reply.json().get( "from" ).asInt() );
        Assertions.assertEquals( 2, reply.json().get( "to" ).asInt() );
        Assertions.assertTrue( reply.json().get( "html" ).asString().contains( "second added line" ), reply.body.toString() );
        Assertions.assertTrue( reply.json().get( "html" ).asString().contains( "diffadd" ), "an added line is marked: " + reply.body );
    }

    @Test
    void theDifferenceGoesToTheLatestVersionWhenToIsAbsent() throws Exception {
        startEngine( null, "0", "VersioningFileProvider" );
        engine.saveText( "ApiDiffLatest", "one" );
        engine.saveText( "ApiDiffLatest", "one two" );
        engine.saveText( "ApiDiffLatest", "one two three" );

        final Reply reply = call( requestTo( "/pages/ApiDiffLatest/diff", "from", "1" ) );

        Assertions.assertEquals( 200, reply.status );
        Assertions.assertEquals( 3, reply.json().get( "to" ).asInt() );
    }

    @Test
    void theDifferenceOfAVersionWithItselfHasNoMarkedChange() throws Exception {
        startEngine( null, "0", "VersioningFileProvider" );
        engine.saveText( "ApiDiffSame", "one" );
        engine.saveText( "ApiDiffSame", "one two" );

        final Reply reply = call( requestTo( "/pages/ApiDiffSame/diff", "from", "2", "to", "2" ) );

        assertMatchesContract( "get", "/pages/{name}/diff", reply );
        Assertions.assertEquals( 200, reply.status );
        final String html = reply.json().get( "html" ).asString();
        Assertions.assertFalse( html.contains( "diffadd" ) || html.contains( "diffrem" ) || html.contains( "diffchange" ), html );
    }

    @Test
    void theDifferenceNeedsTheParameterFrom() throws Exception {
        startEngine( null, "0", "VersioningFileProvider" );
        engine.saveText( "ApiDiffNoFrom", "one" );

        final Reply reply = call( requestTo( "/pages/ApiDiffNoFrom/diff" ) );

        assertMatchesContract( "get", "/pages/{name}/diff", reply );
        Assertions.assertEquals( 400, reply.status );
    }

    @Test
    void aVersionThatIsNotANumberInTheDifferenceIs400() throws Exception {
        startEngine( null, "0", "VersioningFileProvider" );
        engine.saveText( "ApiDiffBad", "one" );

        final Reply reply = call( requestTo( "/pages/ApiDiffBad/diff", "from", "1", "to", "x" ) );

        assertMatchesContract( "get", "/pages/{name}/diff", reply );
        Assertions.assertEquals( 400, reply.status );
    }

    @Test
    void theDifferenceWithAVersionThatDoesNotExistIs404() throws Exception {
        startEngine( null, "0", "VersioningFileProvider" );
        engine.saveText( "ApiDiffMissing", "one" );
        engine.saveText( "ApiDiffMissing", "one two" );

        final Reply reply = call( requestTo( "/pages/ApiDiffMissing/diff", "from", "1", "to", "9" ) );

        assertMatchesContract( "get", "/pages/{name}/diff", reply );
        Assertions.assertEquals( 404, reply.status );
    }

    @Test
    void theDifferenceOfAPageThatDoesNotExistIs404() throws Exception {
        startEngine( null, "0", "VersioningFileProvider" );

        final Reply reply = call( requestTo( "/pages/ApiDiffNoPage/diff", "from", "1" ) );

        assertMatchesContract( "get", "/pages/{name}/diff", reply );
        Assertions.assertEquals( 404, reply.status );
    }

    @Test
    void theDifferenceOfAPageTheCallerMayNotViewIs401() throws Exception {
        startEngine( null, "0", "VersioningFileProvider" );
        engine.saveText( "ApiDiffSecret", "[{ALLOW view Admin}] secret" );
        engine.saveText( "ApiDiffSecret", "[{ALLOW view Admin}] secret changed" );

        final Reply reply = call( requestTo( "/pages/ApiDiffSecret/diff", "from", "1", "to", "2" ) );

        assertMatchesContract( "get", "/pages/{name}/diff", reply );
        Assertions.assertEquals( 401, reply.status );
        Assertions.assertFalse( reply.body.toString().contains( "changed" ), reply.body.toString() );
    }

    @Test
    void theDifferenceOnAProviderWithoutVersionsKnowsOnlyVersionOne() throws Exception {
        startEngine( null );
        engine.saveText( "ApiDiffNoVersions", "one" );

        final Reply known = call( requestTo( "/pages/ApiDiffNoVersions/diff", "from", "1" ) );
        final Reply unknown = call( requestTo( "/pages/ApiDiffNoVersions/diff", "from", "2" ) );

        Assertions.assertEquals( 200, known.status );
        Assertions.assertEquals( 404, unknown.status );
    }

    @Test
    void pagesListTheNamesSortedAndLeaveOutTheOnesTheCallerMayNotView() throws Exception {
        startEngine( null );
        engine.saveText( "ApiListB", "b" );
        engine.saveText( "ApiListA", "a" );
        engine.saveText( "ApiListSecret", "[{ALLOW view Admin}] secret" );

        final Reply reply = call( requestTo( "/pages", "max", "1000" ) );

        assertMatchesContract( "get", "/pages", reply );
        Assertions.assertEquals( 200, reply.status );
        final List< String > names = new ArrayList<>();
        reply.json().forEach( name -> names.add( name.asString() ) );
        Assertions.assertTrue( names.indexOf( "ApiListA" ) >= 0 && names.indexOf( "ApiListA" ) < names.indexOf( "ApiListB" ) );
        Assertions.assertFalse( names.contains( "ApiListSecret" ) );
    }

    @Test
    void pagesListInChunksWithMaxAndOffset() throws Exception {
        startEngine( null );
        engine.saveText( "ApiChunkA", "a" );
        engine.saveText( "ApiChunkB", "b" );
        engine.saveText( "ApiChunkC", "c" );
        final List< String > all = new ArrayList<>();
        call( requestTo( "/pages", "max", "1000" ) ).json().forEach( name -> all.add( name.asString() ) );

        final Reply second = call( requestTo( "/pages", "max", "2", "offset", "1" ) );

        assertMatchesContract( "get", "/pages", second );
        final List< String > chunk = new ArrayList<>();
        second.json().forEach( name -> chunk.add( name.asString() ) );
        Assertions.assertEquals( all.subList( 1, 3 ), chunk );
        final Reply beyond = call( requestTo( "/pages", "offset", "100000" ) );
        Assertions.assertEquals( 0, beyond.json().size() );
    }

    @Test
    void pagesWithAnOffsetThatIsNotAnIntegerOfZeroOrMoreIsABadRequest() throws Exception {
        startEngine( null );

        for( final String offset : new String[] { "-1", "x", "" } ) {
            final Reply reply = call( requestTo( "/pages", "offset", offset ) );

            assertMatchesContract( "get", "/pages", reply );
            Assertions.assertEquals( 400, reply.status, "offset=" + offset );
        }
    }

    @Test
    void pagesListByAnAnonymousCallerWithoutPermissionIs401( @TempDir final Path dir ) throws Exception {
        startEngine( policy( dir, "Authenticated" ) );

        final Reply reply = call( requestTo( "/pages" ) );

        assertMatchesContract( "get", "/pages", reply );
        Assertions.assertEquals( 401, reply.status );
    }

    @Test
    void referencesListTheLinksInBothDirectionsWithoutTheSecretOnes() throws Exception {
        startEngine( null );
        engine.saveText( "ApiRefTarget", "the target" );
        engine.saveText( "ApiRefSource", "links to [ApiRefTarget] and to [ApiRefNotWritten]" );
        engine.saveText( "ApiRefSecret", "[{ALLOW view Admin}] links to [ApiRefTarget]" );

        final Reply target = call( requestTo( "/pages/ApiRefTarget/references" ) );
        final Reply source = call( requestTo( "/pages/ApiRefSource/references" ) );

        assertMatchesContract( "get", "/pages/{name}/references", target );
        assertMatchesContract( "get", "/pages/{name}/references", source );
        final List< String > referredBy = new ArrayList<>();
        target.json().get( "referredBy" ).forEach( name -> referredBy.add( name.asString() ) );
        Assertions.assertEquals( List.of( "ApiRefSource" ), referredBy );
        final List< String > refersTo = new ArrayList<>();
        source.json().get( "refersTo" ).forEach( name -> refersTo.add( name.asString() ) );
        Assertions.assertEquals( List.of( "ApiRefNotWritten", "ApiRefTarget" ), refersTo );
    }

    @Test
    void referencesOfAPageThatDoesNotExistAre404AndOfASecretPageAre401() throws Exception {
        startEngine( null );
        engine.saveText( "ApiRefHidden", "[{ALLOW view Admin}] hidden" );

        final Reply missing = call( requestTo( "/pages/ApiRefNone/references" ) );
        final Reply hidden = call( requestTo( "/pages/ApiRefHidden/references" ) );

        assertMatchesContract( "get", "/pages/{name}/references", missing );
        assertMatchesContract( "get", "/pages/{name}/references", hidden );
        Assertions.assertEquals( 404, missing.status );
        Assertions.assertEquals( 401, hidden.status );
    }

    @Test
    void htmlAnswersWithThePageRendered() throws Exception {
        startEngine( null );
        engine.saveText( "ApiHtmlPage", "Some __bold__ text." );

        final Reply reply = call( requestTo( "/pages/ApiHtmlPage/html" ) );

        assertMatchesContract( "get", "/pages/{name}/html", reply );
        Assertions.assertEquals( 200, reply.status );
        final JsonNode page = reply.json();
        Assertions.assertEquals( "ApiHtmlPage", page.get( "name" ).asString() );
        Assertions.assertTrue( page.get( "html" ).asString().contains( "<b>bold</b>" ), page.get( "html" ).asString() );
    }

    @Test
    void htmlOfAPageThatDoesNotExistIs404AndOfASecretPageIs401() throws Exception {
        startEngine( null );
        engine.saveText( "ApiHtmlHidden", "[{ALLOW view Admin}] hidden" );

        final Reply missing = call( requestTo( "/pages/ApiHtmlNone/html" ) );
        final Reply hidden = call( requestTo( "/pages/ApiHtmlHidden/html" ) );

        assertMatchesContract( "get", "/pages/{name}/html", missing );
        assertMatchesContract( "get", "/pages/{name}/html", hidden );
        Assertions.assertEquals( 404, missing.status );
        Assertions.assertEquals( 401, hidden.status );
        Assertions.assertFalse( hidden.body.toString().contains( "hidden" ) );
    }

    @Test
    void aNameThatCouldLeaveTheDirectoryOfThePagesIsABadRequest() throws Exception {
        startEngine( null );

        for( final String name : new String[] { "..", "a..b", "a\\b", "a\u0000b", "a\nb" } ) {
            for( final String suffix : new String[] { "", "/history", "/attachments" } ) {
                final Reply reply = call( requestTo( "/pages/" + name + suffix ) );

                assertMatchesContract( "get", "/pages/{name}" + suffix, reply );
                Assertions.assertEquals( 400, reply.status, name + suffix );
            }
        }
    }

    @Test
    void pagesWithoutANameIs404() throws Exception {
        startEngine( null );

        final Reply reply = call( requestTo( "/pages/" ) );

        Assertions.assertEquals( 404, reply.status );
    }

    @Test
    void sessionOfAnAnonymousCallerIsGuestWithAToken() throws Exception {
        startEngine( null );

        final Reply reply = call( requestTo( "/session" ) );

        assertMatchesContract( "get", "/session", reply );
        Assertions.assertEquals( 200, reply.status );
        Assertions.assertEquals( "Guest", reply.json().get( "user" ).asString() );
        Assertions.assertFalse( reply.json().get( "authenticated" ).asBoolean() );
        Assertions.assertFalse( reply.json().get( "csrfToken" ).asString().isEmpty() );
    }

    @Test
    void sessionOfAnAuthenticatedCallerIsTheLoginName() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( request );

        assertMatchesContract( "get", "/session", reply );
        Assertions.assertEquals( Users.JANNE, reply.json().get( "user" ).asString() );
        Assertions.assertTrue( reply.json().get( "authenticated" ).asBoolean() );
    }

    @Test
    void loginWithTheRightPasswordAuthenticatesAndAnswersTheSession() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        final String token = call( request ).json().get( "csrfToken" ).asString();

        final Reply reply = call( change( request, "/login", token, "application/json", credentials( Users.JANNE, Users.JANNE_PASS ) ) );

        assertMatchesContract( "post", "/login", reply );
        Assertions.assertEquals( 200, reply.status );
        Assertions.assertEquals( Users.JANNE, reply.json().get( "user" ).asString() );
        Assertions.assertTrue( reply.json().get( "authenticated" ).asBoolean() );
    }

    @Test
    void loginWithAWrongPasswordIs401() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        final String token = call( request ).json().get( "csrfToken" ).asString();

        final Reply reply = call( change( request, "/login", token, "application/json", credentials( Users.JANNE, "wrong" ) ) );

        assertMatchesContract( "post", "/login", reply );
        Assertions.assertEquals( 401, reply.status );
        Assertions.assertFalse( reply.body.toString().contains( "wrong" ) );
    }

    @Test
    void loginWithoutTheCsrfHeaderIs403() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        call( request );

        final Reply reply = call( change( request, "/login", null, "application/json", credentials( Users.JANNE, Users.JANNE_PASS ) ) );

        assertMatchesContract( "post", "/login", reply );
        Assertions.assertEquals( 403, reply.status );
        Assertions.assertFalse( call( read( request, "/session" ) ).json().get( "authenticated" ).asBoolean() );
    }

    @Test
    void loginWithAnotherCsrfHeaderIs403() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        call( request );

        final Reply reply = call( change( request, "/login", "not-the-token", "application/json", credentials( Users.JANNE, Users.JANNE_PASS ) ) );

        assertMatchesContract( "post", "/login", reply );
        Assertions.assertEquals( 403, reply.status );
    }

    @Test
    void loginWithAnotherContentTypeIs400() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        final String token = call( request ).json().get( "csrfToken" ).asString();

        final Reply reply = call( change( request, "/login", token, "text/plain", credentials( Users.JANNE, Users.JANNE_PASS ) ) );

        assertMatchesContract( "post", "/login", reply );
        Assertions.assertEquals( 400, reply.status );
    }

    @Test
    void loginWithoutBothCredentialsIs400() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        final String token = call( request ).json().get( "csrfToken" ).asString();

        for( final String body : new String[] { "{\"username\":\"janne\"}", "{\"username\":\"\",\"password\":\"x\"}",
                                                "{\"username\":1,\"password\":\"x\"}", "[]", "{" } ) {
            final Reply reply = call( change( request, "/login", token, "application/json", body ) );

            assertMatchesContract( "post", "/login", reply );
            Assertions.assertEquals( 400, reply.status, body );
        }
    }

    @Test
    void loginWithABodyLargerThan64KiBIs413() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        final String token = call( request ).json().get( "csrfToken" ).asString();
        final String body = credentials( Users.JANNE, "x".repeat( 64 * 1024 ) );

        final Reply reply = call( change( request, "/login", token, "application/json", body ) );

        assertMatchesContract( "post", "/login", reply );
        Assertions.assertEquals( 413, reply.status );
        Assertions.assertFalse( Wiki.session().find( engine, request ).isAuthenticated() );
    }

    @Test
    void loginWhenTheSessionIsAlreadyAuthenticatedIs409() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        final String token = call( request ).json().get( "csrfToken" ).asString();

        final Reply reply = call( change( request, "/login", token, "application/json", credentials( Users.JANNE, Users.JANNE_PASS ) ) );

        assertMatchesContract( "post", "/login", reply );
        Assertions.assertEquals( 409, reply.status );
    }

    @Test
    void loginWhenTheContainerAuthenticatesIs409() throws Exception {
        startEngine( null );
        final AuthenticationManager container = Mockito.spy( engine.getManager( AuthenticationManager.class ) );
        Mockito.doReturn( true ).when( container ).isContainerAuthenticated();
        engine = Mockito.spy( engine );
        Mockito.doReturn( container ).when( engine ).getManager( AuthenticationManager.class );
        final HttpServletRequest request = requestTo( "/session" );
        final String token = call( request ).json().get( "csrfToken" ).asString();

        final Reply reply = call( change( request, "/login", token, "application/json", credentials( Users.JANNE, Users.JANNE_PASS ) ) );

        assertMatchesContract( "post", "/login", reply );
        Assertions.assertEquals( 409, reply.status );
    }

    @Test
    void logoutWithTheCsrfHeaderEndsTheSession() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        final String token = call( request ).json().get( "csrfToken" ).asString();

        final Reply reply = call( change( request, "/logout", token, null, "" ) );

        assertMatchesContract( "post", "/logout", reply );
        Assertions.assertEquals( 204, reply.status );
        final Reply session = call( read( request, "/session" ) );
        Assertions.assertFalse( session.json().get( "authenticated" ).asBoolean() );
        Assertions.assertEquals( "Guest", session.json().get( "user" ).asString() );
    }

    @Test
    void logoutOfAnAnonymousCallerIs204() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        final String token = call( request ).json().get( "csrfToken" ).asString();

        final Reply reply = call( change( request, "/logout", token, null, "" ) );

        assertMatchesContract( "post", "/logout", reply );
        Assertions.assertEquals( 204, reply.status );
    }

    @Test
    void logoutWithoutTheCsrfHeaderIs403() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( change( request, "/logout", null, null, "" ) );

        assertMatchesContract( "post", "/logout", reply );
        Assertions.assertEquals( 403, reply.status );
        Assertions.assertTrue( call( read( request, "/session" ) ).json().get( "authenticated" ).asBoolean() );
    }

    @Test
    void putCreatesThePageWith201AndItsLocation() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( put( request, "/pages/ApiCreated", token( request ), "Created *text*.", 0, null ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 201, reply.status );
        Assertions.assertTrue( reply.headers.get( "Location" ).endsWith( "/api/v1/pages/ApiCreated" ) );
        Assertions.assertEquals( 1, reply.json().get( "version" ).asInt() );
        Assertions.assertEquals( "Created *text*.", reply.json().get( "text" ).asString().trim() );
        Assertions.assertEquals( Wiki.session().find( engine, request ).getUserPrincipal().getName(), reply.json().get( "author" ).asString() );
        Assertions.assertEquals( "Created *text*.", call( requestTo( "/pages/ApiCreated" ) ).json().get( "text" ).asString().trim() );
    }

    @Test
    void putSavesANewVersionWith200AndTheChangeNoteEscaped() throws Exception {
        startEngine( null, "0", "VersioningFileProvider" );
        engine.saveText( "ApiEdited", "first text" );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( put( request, "/pages/ApiEdited", token( request ), "second text", 1, "fixes <b>" ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 200, reply.status );
        Assertions.assertNull( reply.headers.get( "Location" ) );
        Assertions.assertEquals( 2, reply.json().get( "version" ).asInt() );
        Assertions.assertEquals( "second text", reply.json().get( "text" ).asString().trim() );
        final JsonNode latest = call( requestTo( "/pages/ApiEdited/history" ) ).json().get( 0 );
        Assertions.assertEquals( 2, latest.get( "version" ).asInt() );
        Assertions.assertEquals( "fixes &lt;b&gt;", latest.get( "changeNote" ).asString() );
    }

    @Test
    void putWithAStaleBaseVersionIs409NamingTheCurrentVersion() throws Exception {
        startEngine( null, "0", "VersioningFileProvider" );
        engine.saveText( "ApiStale", "first text" );
        engine.saveText( "ApiStale", "second text" );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( put( request, "/pages/ApiStale", token( request ), "mine", 1, null ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 409, reply.status );
        Assertions.assertTrue( reply.json().get( "message" ).asString().contains( "is 2" ) );
        Assertions.assertEquals( "second text", call( requestTo( "/pages/ApiStale" ) ).json().get( "text" ).asString().trim() );
    }

    @Test
    void putWithABaseVersionOfAMissingPageIs409() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( put( request, "/pages/ApiMissingBase", token( request ), "text", 3, null ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 409, reply.status );
        Assertions.assertTrue( reply.json().get( "message" ).asString().contains( "is 0" ) );
    }

    @Test
    void putSavingTheSameTextAnswers200WithoutANewVersion() throws Exception {
        startEngine( null, "0", "VersioningFileProvider" );
        engine.saveText( "ApiSameText", "same text" );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( put( request, "/pages/ApiSameText", token( request ), "same text", 1, null ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 200, reply.status );
        Assertions.assertEquals( 1, reply.json().get( "version" ).asInt() );
        Assertions.assertEquals( 1, call( requestTo( "/pages/ApiSameText/history" ) ).json().size() );
    }

    @Test
    void putByAnAnonymousCallerIs401EvenWhereThePolicyAllowsTheChange() throws Exception {
        startEngine( null );
        engine.saveText( "ApiAnonymousEdit", "text" );
        final HttpServletRequest request = requestTo( "/session" );
        final String token = token( request );
        final Session anonymous = Wiki.session().find( engine, request );
        final AuthorizationManager authorization = engine.getManager( AuthorizationManager.class );
        Assertions.assertTrue( authorization.checkPermission( anonymous, PermissionFactory.getPagePermission(
                Wiki.contents().page( engine, "ApiAnonymousCreated" ), PagePermission.EDIT_ACTION ) ) );
        Assertions.assertTrue( authorization.checkPermission( anonymous,
                new WikiPermission( engine.getApplicationName(), WikiPermission.CREATE_PAGES_ACTION ) ) );

        final Reply created = call( put( request, "/pages/ApiAnonymousCreated", token, "text", 0, null ) );
        final Reply edited = call( put( request, "/pages/ApiAnonymousEdit", token, "other", 1, null ) );

        assertMatchesContract( "put", "/pages/{name}", created );
        assertMatchesContract( "put", "/pages/{name}", edited );
        Assertions.assertEquals( 401, created.status );
        Assertions.assertEquals( 401, edited.status );
        Assertions.assertFalse( engine.getManager( PageManager.class ).pageExists( "ApiAnonymousCreated" ) );
        Assertions.assertEquals( "text", call( requestTo( "/pages/ApiAnonymousEdit" ) ).json().get( "text" ).asString().trim() );
    }

    @Test
    void putByALoggedInCallerWithoutEditPermissionIs403( @TempDir final Path dir ) throws Exception {
        startEngine( policyFile( dir, VIEW_ALL ) );
        engine.saveText( "ApiNoEdit", "text" );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( put( request, "/pages/ApiNoEdit", token( request ), "changed", 1, null ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 403, reply.status );
        Assertions.assertEquals( "text", call( requestTo( "/pages/ApiNoEdit" ) ).json().get( "text" ).asString().trim() );
    }

    @Test
    void putByALoggedInCallerWithoutCreatePagesPermissionIs403( @TempDir final Path dir ) throws Exception {
        startEngine( policyFile( dir, VIEW_ALL, EDIT_AUTHENTICATED ) );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( put( request, "/pages/ApiNoCreate", token( request ), "text", 0, null ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 403, reply.status );
        Assertions.assertFalse( engine.getManager( PageManager.class ).pageExists( "ApiNoCreate" ) );
    }

    @Test
    void putWithoutTheCsrfHeaderOrWithAnotherOneIs403() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply missing = call( put( request, "/pages/ApiNoToken", null, "text", 0, null ) );
        final Reply another = call( put( request, "/pages/ApiNoToken", "not-the-token", "text", 0, null ) );

        assertMatchesContract( "put", "/pages/{name}", missing );
        assertMatchesContract( "put", "/pages/{name}", another );
        Assertions.assertEquals( 403, missing.status );
        Assertions.assertEquals( 403, another.status );
        Assertions.assertFalse( engine.getManager( PageManager.class ).pageExists( "ApiNoToken" ) );
    }

    @Test
    void putWithABodyLargerThan2MiBIs413() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        final String token = token( request );
        final String large = "{\"text\":\"" + "a".repeat( 2 * 1024 * 1024 ) + "\",\"baseVersion\":0}";

        final Reply reply = call( change( request, "PUT", "/pages/ApiLarge", token, "application/json", large ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 413, reply.status );
        Assertions.assertFalse( engine.getManager( PageManager.class ).pageExists( "ApiLarge" ) );
    }

    @Test
    void putWithAContentLengthLargerThan2MiBIs413BeforeReadingTheBody() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        final String token = token( request );
        Mockito.doReturn( 3L * 1024 * 1024 ).when( request ).getContentLengthLong();

        final Reply reply = call( change( request, "PUT", "/pages/ApiDeclared", token, "application/json", "{\"text\":\"x\",\"baseVersion\":0}" ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 413, reply.status );
    }

    @Test
    void putWithAMalformedBodyIs400() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        final String token = token( request );

        for( final String body : new String[] { "{", "", "[]", "\"text\"",
                                                "{\"baseVersion\":0}",
                                                "{\"text\":\"x\"}",
                                                "{\"text\":\"x\",\"baseVersion\":\"0\"}",
                                                "{\"text\":\"x\",\"baseVersion\":-1}",
                                                "{\"text\":\"x\",\"baseVersion\":1.5}",
                                                "{\"text\":1,\"baseVersion\":0}",
                                                "{\"text\":\"x\",\"baseVersion\":0,\"author\":\"someone\"}",
                                                "{\"text\":\"x\",\"baseVersion\":0,\"changeNote\":5}",
                                                "{\"text\":\"x\",\"baseVersion\":0,\"changeNote\":\"" + "a".repeat( 201 ) + "\"}",
                                                "{\"text\":\"a\\u0001b\",\"baseVersion\":0}" } ) {
            final Reply reply = call( change( request, "PUT", "/pages/ApiBad", token, "application/json", body ) );

            assertMatchesContract( "put", "/pages/{name}", reply );
            Assertions.assertEquals( 400, reply.status, body );
        }
        Assertions.assertFalse( engine.getManager( PageManager.class ).pageExists( "ApiBad" ) );
    }

    @Test
    void putWithAnotherContentTypeIs400() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( change( request, "PUT", "/pages/ApiPlain", token( request ), "text/plain",
                                          "{\"text\":\"x\",\"baseVersion\":0}" ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 400, reply.status );
    }

    @Test
    void putOfASpecialPageIs400() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( put( request, "/pages/RecentChanges", token( request ), "text", 0, null ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 400, reply.status );
    }

    @Test
    void putOfANameThatIsNotCleanIs400() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( put( request, "/pages/Api!Unclean", token( request ), "text", 0, null ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 400, reply.status );
        Assertions.assertFalse( engine.getManager( PageManager.class ).pageExists( "ApiUnclean" ) );
    }

    @Test
    void putOfAnEmptyNewPageIs400WhenEmptyPagesAreNotAllowed() throws Exception {
        startEngine( null );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( put( request, "/pages/ApiEmpty", token( request ), "  ", 0, null ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 400, reply.status );
        Assertions.assertFalse( engine.getManager( PageManager.class ).pageExists( "ApiEmpty" ) );
    }

    @Test
    void putRejectedByAPageFilterIs422WithoutItsMessage() throws Exception {
        startEngine( null );
        engine.getManager( FilterManager.class ).addPageFilter( new RejectingFilter(), 0 );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( put( request, "/pages/ApiFiltered", token( request ), "text", 0, null ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 422, reply.status );
        Assertions.assertFalse( reply.body.toString().contains( RejectingFilter.REASON ) );
        Assertions.assertFalse( engine.getManager( PageManager.class ).pageExists( "ApiFiltered" ) );
    }

    @Test
    void putThatNeedsTheApprovalOfTheWorkflowIs202AndSavesNothingYet() throws Exception {
        final Properties approval = new Properties();
        approval.setProperty( "jspwiki.approver." + WorkflowManager.WF_WP_SAVE_APPROVER, "Admin" );
        startEngine( null, "0", null, approval );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = call( put( request, "/pages/ApiApproval", token( request ), "Waits for the approval.", 0, null ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 202, reply.status );
        Assertions.assertFalse( engine.getManager( PageManager.class ).pageExists( "ApiApproval" ) );
    }

    @Test
    void contractDeclaresTheParametersTheServletEnforces() {
        final Map< String, Object > get = map( map( map( CONTRACT, "paths" ), "/search" ), "get" );
        final List< Object > parameters = list( get, "parameters" );

        final Map< String, Object > query = map( parameters.get( 0 ), null );
        Assertions.assertEquals( "query", query.get( "name" ) );
        Assertions.assertEquals( Boolean.TRUE, query.get( "required" ) );

        final Map< String, Object > max = resolve( parameters.get( 1 ) );
        Assertions.assertEquals( "max", max.get( "name" ) );
        Assertions.assertEquals( ApiV1Servlet.DEFAULT_MAX, map( max, "schema" ).get( "default" ) );
        Assertions.assertEquals( 1, map( max, "schema" ).get( "minimum" ) );
    }

    private static Properties tokensEnabled() {
        final Properties props = new Properties();
        props.setProperty( ApiTokenManager.PROP_ENABLED, "true" );
        return props;
    }

    @Test
    void aTokenIsIssuedWithItsTextAndTheContract() throws Exception {
        startEngine( null, "0", null, tokensEnabled() );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = issue( request, Users.JANNE_PASS, "write" );

        assertMatchesContract( "post", "/tokens", reply );
        Assertions.assertEquals( 201, reply.status );
        Assertions.assertTrue( reply.json().get( "token" ).asString().matches( "jwk_[0-9a-f]{16}_[0-9a-f]{64}" ) );
        Assertions.assertEquals( "write", reply.json().get( "scope" ).asString() );
    }

    @Test
    void theListOfTokensNeverHoldsTheSecret() throws Exception {
        startEngine( null, "0", null, tokensEnabled() );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        final String raw = issue( request, Users.JANNE_PASS, null ).json().get( "token" ).asString();

        final Reply reply = call( read( request, "/tokens" ) );

        assertMatchesContract( "get", "/tokens", reply );
        Assertions.assertEquals( 1, reply.json().size() );
        Assertions.assertEquals( "read", reply.json().get( 0 ).get( "scope" ).asString() );
        Assertions.assertFalse( reply.json().get( 0 ).has( "token" ) );
        Assertions.assertFalse( reply.body.toString().contains( raw.substring( raw.lastIndexOf( '_' ) + 1 ) ) );
    }

    @Test
    void aBearerTokenAuthenticatesWithoutACookieAndNeverTouchesTheHttpSession() throws Exception {
        startEngine( null, "0", null, tokensEnabled() );
        engine.saveText( "ApiTokenPage", "Text of the page." );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        final String readToken = issue( request, Users.JANNE_PASS, "read" ).json().get( "token" ).asString();
        final String writeToken = issue( request, Users.JANNE_PASS, "write" ).json().get( "token" ).asString();

        final HttpServletRequest page = bearer( readToken, "GET", "/pages/ApiTokenPage" );
        final Reply read = call( page );
        assertMatchesContract( "get", "/pages/{name}", read );
        Assertions.assertEquals( 200, read.status );

        final HttpServletRequest who = bearer( readToken, "GET", "/session" );
        final Reply session = call( who );
        Assertions.assertEquals( Users.JANNE, session.json().get( "user" ).asString() );
        Assertions.assertTrue( session.json().get( "authenticated" ).asBoolean() );

        final HttpServletRequest save = put( bearer( writeToken, "PUT", "/pages/ApiTokenWritten" ), "/pages/ApiTokenWritten", null,
                                             "Written with a token.", 0, null );
        final Reply written = call( save );
        assertMatchesContract( "put", "/pages/{name}", written );
        Assertions.assertEquals( 201, written.status );
        Assertions.assertEquals( Users.JANNE, written.json().get( "author" ).asString() );

        for( final HttpServletRequest used : new HttpServletRequest[] { page, who, save } ) {
            Mockito.verify( used, Mockito.never() ).getSession();
            Mockito.verify( used, Mockito.never() ).getSession( Mockito.anyBoolean() );
        }
    }

    @Test
    void aReadTokenCannotChangeAPage() throws Exception {
        startEngine( null, "0", null, tokensEnabled() );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        final String raw = issue( request, Users.JANNE_PASS, "read" ).json().get( "token" ).asString();

        final Reply reply = call( put( bearer( raw, "PUT", "/pages/ApiReadOnly" ), "/pages/ApiReadOnly", null, "text", 0, null ) );

        assertMatchesContract( "put", "/pages/{name}", reply );
        Assertions.assertEquals( 403, reply.status );
        Assertions.assertFalse( engine.getManager( PageManager.class ).pageExists( "ApiReadOnly" ) );
    }

    @Test
    void aRevokedTokenIsRefusedAtOnce() throws Exception {
        startEngine( null, "0", null, tokensEnabled() );
        engine.saveText( "ApiRevoked", "Text." );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        final Reply issued = issue( request, Users.JANNE_PASS, null );
        final String raw = issued.json().get( "token" ).asString();
        final String id = issued.json().get( "id" ).asString();
        Assertions.assertEquals( 200, call( bearer( raw, "GET", "/pages/ApiRevoked" ) ).status );

        final Reply missing = call( change( request, "DELETE", "/tokens/0123456789abcdef", token( request ), null, "" ) );
        assertMatchesContract( "delete", "/tokens/{id}", missing );
        Assertions.assertEquals( 404, missing.status );

        final Reply revoked = call( change( request, "DELETE", "/tokens/" + id, token( request ), null, "" ) );
        assertMatchesContract( "delete", "/tokens/{id}", revoked );
        Assertions.assertEquals( 204, revoked.status );

        final Reply after = call( bearer( raw, "GET", "/pages/ApiRevoked" ) );
        assertMatchesContract( "get", "/pages/{name}", after );
        Assertions.assertEquals( 401, after.status );
        Assertions.assertEquals( "Bearer error=\"invalid_token\"", after.headers.get( "WWW-Authenticate" ) );
    }

    @Test
    void aWrongPasswordIssuesNoTokenIs401() throws Exception {
        startEngine( null, "0", null, tokensEnabled() );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        final Reply reply = issue( request, "not the password", null );

        assertMatchesContract( "post", "/tokens", reply );
        Assertions.assertEquals( 401, reply.status );
        Assertions.assertEquals( 0, call( read( request, "/tokens" ) ).json().size() );
    }

    @Test
    void anOwnerWithoutAProfileGetsNoTokenIs409() throws Exception {
        startEngine( null, "0", null, tokensEnabled() );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        engine.getManager( UserManager.class ).getUserDatabase().deleteByLoginName( Users.JANNE );

        final Reply reply = issue( request, Users.JANNE_PASS, null );

        assertMatchesContract( "post", "/tokens", reply );
        Assertions.assertEquals( 409, reply.status );
    }

    @Test
    void anOwnerHasAtMostTenLiveTokensIs409ForTheEleventh() throws Exception {
        startEngine( null, "0", null, tokensEnabled() );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        for( int i = 0; i < ApiTokenManager.MAX_LIVE_TOKENS; i++ ) {
            Assertions.assertEquals( 201, issue( request, Users.JANNE_PASS, null ).status );
        }

        final Reply reply = issue( request, Users.JANNE_PASS, null );

        assertMatchesContract( "post", "/tokens", reply );
        Assertions.assertEquals( 409, reply.status );
    }

    @Test
    void theLifetimeMustBeBetweenOneDayAndTheLongestAllowedIs400Outside() throws Exception {
        startEngine( null, "0", null, tokensEnabled() );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        for( final int days : new int[] { 0, 366 } ) {
            final Map< String, Object > body = new HashMap<>();
            body.put( "label", "test" );
            body.put( "password", Users.JANNE_PASS );
            body.put( "expiresInDays", days );
            final Reply reply = issue( request, body );
            assertMatchesContract( "post", "/tokens", reply );
            Assertions.assertEquals( 400, reply.status );
        }
    }

    @Test
    void aMalformedBearerHeaderIs401() throws Exception {
        startEngine( null, "0", null, tokensEnabled() );
        final String valid = "jwk_0123456789abcdef_" + "0".repeat( 64 );
        for( final String header : new String[] { "Bearer", "bearer  ", "Bearer not-a-token", "Bearer " + valid + " " + valid } ) {
            final HttpServletRequest request = requestTo( "/session" );
            Mockito.doReturn( header ).when( request ).getHeader( "Authorization" );

            final Reply reply = call( request );

            assertMatchesContract( "get", "/session", reply );
            Assertions.assertEquals( 401, reply.status, header );
        }
    }

    @Test
    void anAuthorizationHeaderOfAnotherSchemeIsLeftAloneAndAChangeStillNeedsTheCsrfHeader() throws Exception {
        startEngine( null, "0", null, tokensEnabled() );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        // A browser sends the Basic credentials of the container, or of a proxy in front of it, on every request on its own
        Mockito.doReturn( "Basic dXNlcjpwYXNz" ).when( request ).getHeader( "Authorization" );

        final Reply session = call( request );
        Assertions.assertEquals( 200, session.status );
        Assertions.assertEquals( Users.JANNE, session.json().get( "user" ).asString() );

        final Reply logout = call( change( request, "/logout", null, null, "" ) );
        assertMatchesContract( "post", "/logout", logout );
        Assertions.assertEquals( 403, logout.status );
        Assertions.assertTrue( Wiki.session().find( engine, request ).isAuthenticated() );
    }

    @Test
    void withTheTokensDisabledThePathsAreNotFoundAndTheAuthorizationHeaderIsNotRead() throws Exception {
        startEngine( null, "0" );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );

        Assertions.assertEquals( 404, issue( request, Users.JANNE_PASS, null ).status );
        Assertions.assertEquals( 404, call( read( request, "/tokens" ) ).status );
        Assertions.assertEquals( 404, call( change( request, "DELETE", "/tokens/0123456789abcdef", token( request ), null, "" ) ).status );
        // The bearer credential may be the one of a proxy in front of the wiki, so the caller is the one of the cookie
        final Reply reply = call( bearer( "jwk_0123456789abcdef_" + "0".repeat( 64 ), "GET", "/session" ) );
        Assertions.assertEquals( 200, reply.status );
        Assertions.assertFalse( reply.json().get( "authenticated" ).asBoolean() );
    }

    @Test
    void logoutWithATokenIs409AndTheTokenStillWorks() throws Exception {
        startEngine( null, "0", null, tokensEnabled() );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        final String raw = issue( request, Users.JANNE_PASS, "write" ).json().get( "token" ).asString();

        final Reply reply = call( bearer( raw, "POST", "/logout" ) );

        assertMatchesContract( "post", "/logout", reply );
        Assertions.assertEquals( 409, reply.status );
        Assertions.assertTrue( call( bearer( raw, "GET", "/session" ) ).json().get( "authenticated" ).asBoolean() );
    }

    @Test
    void aTokenCannotManageTokensIs403() throws Exception {
        startEngine( null, "0", null, tokensEnabled() );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        final String raw = issue( request, Users.JANNE_PASS, null ).json().get( "token" ).asString();

        final Reply created = call( change( bearer( raw, "POST", "/tokens" ), "POST", "/tokens", null, "application/json",
                                            JSON.writeValueAsString( Map.of( "label", "x", "password", Users.JANNE_PASS ) ) ) );
        assertMatchesContract( "post", "/tokens", created );
        Assertions.assertEquals( 403, created.status );
        Assertions.assertEquals( 403, call( bearer( raw, "GET", "/tokens" ) ).status );
    }

    @Test
    void aTokenStopsWorkingWhenThePasswordChangesAndKeepsWorkingOtherwise() throws Exception {
        startEngine( null, "0", null, tokensEnabled() );
        engine.saveText( "ApiPasswordPage", "Text." );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        final String raw = issue( request, Users.JANNE_PASS, null ).json().get( "token" ).asString();
        final UserDatabase database = engine.getManager( UserManager.class ).getUserDatabase();

        final UserProfile profile = database.findByLoginName( Users.JANNE );
        profile.setFullname( "Janne Changed" );
        database.save( profile );
        Assertions.assertEquals( 200, call( bearer( raw, "GET", "/pages/ApiPasswordPage" ) ).status );

        final UserProfile changed = database.findByLoginName( Users.JANNE );
        changed.setPassword( "Changed.Password1" );
        database.save( changed );
        final Reply reply = call( bearer( raw, "GET", "/pages/ApiPasswordPage" ) );
        assertMatchesContract( "get", "/pages/{name}", reply );
        Assertions.assertEquals( 401, reply.status );
    }

    @Test
    void aTokenStopsWorkingWhenTheProfileIsLocked() throws Exception {
        startEngine( null, "0", null, tokensEnabled() );
        engine.saveText( "ApiLockedPage", "Text." );
        final HttpServletRequest request = requestTo( "/session" );
        login( request, Users.JANNE, Users.JANNE_PASS );
        final String raw = issue( request, Users.JANNE_PASS, null ).json().get( "token" ).asString();
        final UserDatabase database = engine.getManager( UserManager.class ).getUserDatabase();
        final UserProfile profile = database.findByLoginName( Users.JANNE );
        profile.setLockExpiry( new Date( System.currentTimeMillis() + 3_600_000L ) );
        database.save( profile );

        final Reply reply = call( bearer( raw, "GET", "/pages/ApiLockedPage" ) );

        assertMatchesContract( "get", "/pages/{name}", reply );
        Assertions.assertEquals( 401, reply.status );
    }

    /** Issues a token for the caller, with the password and the scope given, and returns the answer. */
    private Reply issue( final HttpServletRequest cookie, final String password, final String scope ) throws Exception {
        final Map< String, Object > body = new HashMap<>();
        body.put( "label", "test token" );
        body.put( "password", password );
        if( scope != null ) {
            body.put( "scope", scope );
        }
        return issue( cookie, body );
    }

    private Reply issue( final HttpServletRequest cookie, final Map< String, Object > body ) throws Exception {
        return call( change( cookie, "POST", "/tokens", token( cookie ), "application/json", JSON.writeValueAsString( body ) ) );
    }

    /** Returns a request that carries the token as its bearer credential and no session cookie. */
    private HttpServletRequest bearer( final String raw, final String method, final String pathInfo ) {
        final HttpServletRequest request = requestWith( method, pathInfo );
        Mockito.doReturn( "Bearer " + raw ).when( request ).getHeader( "Authorization" );
        return request;
    }

    private void startEngine( final String policy ) {
        startEngine( policy, "0" );
    }

    private void startEngine( final String policy, final String initialIndexDelay ) {
        startEngine( policy, initialIndexDelay, null );
    }

    private void startEngine( final String policy, final String initialIndexDelay, final String pageProvider ) {
        startEngine( policy, initialIndexDelay, pageProvider, new Properties() );
    }

    private void startEngine( final String policy, final String initialIndexDelay, final String pageProvider, final Properties extra ) {
        final Properties props = TestEngine.getTestProperties();
        props.putAll( extra );
        props.setProperty( SearchManager.PROP_SEARCHPROVIDER, "LuceneSearchProvider" );
        props.setProperty( "jspwiki.lucene.indexdelay", "0" );
        props.setProperty( "jspwiki.lucene.initialdelay", initialIndexDelay );
        props.setProperty( "jspwiki.workDir", props.getProperty( "jspwiki.workDir" ) + System.currentTimeMillis() );
        props.setProperty( "jspwiki.fileSystemProvider.pageDir", props.getProperty( "jspwiki.fileSystemProvider.pageDir" ) + System.currentTimeMillis() );
        if( pageProvider != null ) {
            props.setProperty( PageManager.PROP_PAGEPROVIDER, pageProvider );
        }
        if( policy != null ) {
            props.setProperty( AuthorizationManager.POLICY, policy );
        }
        engine = TestEngine.build( props );
    }

    /** Writes a policy file that lets only the given role view the pages. */
    private static String policy( final Path dir, final String role ) throws Exception {
        final Path file = dir.resolve( "api.policy" );
        Files.write( file, ( "grant principal org.apache.wiki.auth.authorize.Role \"" + role + "\" {\n"
                           + "    permission org.apache.wiki.auth.permissions.PagePermission \"*:*\", \"view\";\n"
                           + "};\n" ).getBytes( StandardCharsets.UTF_8 ) );
        return file.toAbsolutePath().toString();
    }

    private HttpServletRequest request( final String... parameters ) {
        return requestTo( "/search", parameters );
    }

    private HttpServletRequest requestTo( final String pathInfo, final String... parameters ) {
        return requestWith( "GET", pathInfo, parameters );
    }

    private HttpServletRequest requestWith( final String method, final String pathInfo, final String... parameters ) {
        final HttpServletRequest request = HttpMockFactory.createHttpRequest( "/JSPWiki", "/api/v1" + pathInfo );
        Mockito.doReturn( method ).when( request ).getMethod();
        Mockito.doReturn( pathInfo ).when( request ).getPathInfo();
        for( int i = 0; i < parameters.length; i += 2 ) {
            Mockito.doReturn( parameters[ i + 1 ] ).when( request ).getParameter( parameters[ i ] );
        }
        final Map< String, Object > attributes = new HashMap<>();
        Mockito.doAnswer( invocation -> attributes.get( invocation.getArgument( 0 ) ) ).when( request ).getAttribute( Mockito.anyString() );
        Mockito.doAnswer( invocation -> attributes.put( invocation.getArgument( 0 ), invocation.getArgument( 1 ) ) )
               .when( request ).setAttribute( Mockito.anyString(), Mockito.any() );
        return request;
    }

    private Reply search( final HttpServletRequest request, final String... parameters ) throws Exception {
        return call( request != null ? request : request( parameters ) );
    }

    private Reply call( final HttpServletRequest request ) throws Exception {
        // The context is a mock, so the engine that TestEngine stashed in it has to be handed over again
        final ServletContext context = engine.getServletContext();
        Mockito.doReturn( engine ).when( context ).getAttribute( "org.apache.wiki.WikiEngine" );
        final ServletConfig config = Mockito.mock( ServletConfig.class );
        Mockito.doReturn( context ).when( config ).getServletContext();
        final ApiV1Servlet servlet = new ApiV1Servlet();
        servlet.init( config );

        final Reply reply = new Reply();
        final HttpServletResponse response = Mockito.mock( HttpServletResponse.class );
        Mockito.doAnswer( invocation -> reply.status = invocation.getArgument( 0 ) ).when( response ).setStatus( Mockito.anyInt() );
        Mockito.doAnswer( invocation -> reply.contentType = invocation.getArgument( 0 ) ).when( response ).setContentType( Mockito.anyString() );
        Mockito.doReturn( new PrintWriter( reply.body ) ).when( response ).getWriter();
        Mockito.doReturn( new ServletOutputStream() {
            @Override
            public void write( final int b ) {
                reply.bytes.write( b );
            }

            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setWriteListener( final WriteListener listener ) {
                // writes never block here
            }
        } ).when( response ).getOutputStream();
        Mockito.doAnswer( invocation -> reply.headers.put( invocation.getArgument( 0 ), invocation.getArgument( 1 ) ) )
               .when( response ).setHeader( Mockito.anyString(), Mockito.anyString() );
        Mockito.doAnswer( invocation -> reply.length = invocation.getArgument( 0 ) ).when( response ).setContentLengthLong( Mockito.anyLong() );
        servlet.service( request, response );
        return reply;
    }

    /** Checks the status, the content type and the shape of the body against what the contract declares for the operation. */
    private static void assertMatchesContract( final String method, final String path, final Reply reply ) {
        final Map< String, Object > responses = map( map( map( map( CONTRACT, "paths" ), path ), method ), "responses" );
        final Object declared = responses.get( String.valueOf( reply.status ) );
        Assertions.assertNotNull( declared, "the contract has no response " + reply.status + " for " + method + " " + path );

        if( reply.contentType == null ) {
            Assertions.assertFalse( resolve( declared ).containsKey( "content" ), "the contract declares a body for " + reply.status );
            return;
        }
        final Map< String, Object > content = map( resolve( declared ), "content" );
        Assertions.assertTrue( content.containsKey( reply.contentType ), "content type " + reply.contentType + " is not declared" );
        assertMatchesSchema( resolve( map( content, reply.contentType ).get( "schema" ) ), reply.json(), "body" );
    }

    private static void assertMatchesSchema( final Map< String, Object > schema, final JsonNode value, final String where ) {
        if( schema.containsKey( "allOf" ) ) {
            assertMatchesSchema( flatten( schema ), value, where );
            return;
        }
        switch( String.valueOf( schema.get( "type" ) ) ) {
            case "array":
                Assertions.assertTrue( value.isArray(), where + " must be an array" );
                value.forEach( item -> assertMatchesSchema( resolve( schema.get( "items" ) ), item, where + "[]" ) );
                break;
            case "object":
                Assertions.assertTrue( value.isObject(), where + " must be an object" );
                final JsonNode object = value;
                for( final Object required : list( schema, "required" ) ) {
                    Assertions.assertTrue( object.has( required.toString() ), where + " lacks " + required );
                }
                final Map< String, Object > properties = map( schema, "properties" );
                for( final String name : object.propertyNames() ) {
                    Assertions.assertTrue( properties.containsKey( name ), where + "." + name + " is not in the contract" );
                    assertMatchesSchema( resolve( properties.get( name ) ), object.get( name ), where + "." + name );
                }
                break;
            case "string":
                Assertions.assertTrue( value.isString(), where + " must be a string" );
                break;
            case "boolean":
                Assertions.assertTrue( value.isBoolean(), where + " must be a boolean" );
                break;
            case "integer":
                Assertions.assertTrue( value.isNumber()
                                       && value.asDouble() == Math.rint( value.asDouble() ), where + " must be an integer" );
                break;
            default:
                Assertions.fail( "the test does not know the type of " + where );
        }
    }

    /** Joins the parts of an allOf into one object schema, with the properties and the required fields of all of them. */
    private static Map< String, Object > flatten( final Map< String, Object > schema ) {
        final Map< String, Object > properties = new HashMap<>();
        final List< Object > required = new ArrayList<>();
        for( final Object part : list( schema, "allOf" ) ) {
            final Map< String, Object > sub = resolve( part );
            if( sub.containsKey( "properties" ) ) {
                properties.putAll( map( sub, "properties" ) );
            }
            if( sub.containsKey( "required" ) ) {
                required.addAll( list( sub, "required" ) );
            }
        }
        final Map< String, Object > flat = new HashMap<>();
        flat.put( "type", "object" );
        flat.put( "properties", properties );
        flat.put( "required", required );
        return flat;
    }

    /** Turns the request into a change of the given path, with the anti-CSRF header, the content type and the body. */
    private static HttpServletRequest change( final HttpServletRequest request, final String pathInfo, final String token,
                                              final String contentType, final String body ) throws IOException {
        return change( request, "POST", pathInfo, token, contentType, body );
    }

    private static HttpServletRequest change( final HttpServletRequest request, final String method, final String pathInfo, final String token,
                                              final String contentType, final String body ) throws IOException {
        Mockito.doReturn( method ).when( request ).getMethod();
        Mockito.doReturn( pathInfo ).when( request ).getPathInfo();
        Mockito.doReturn( new StringBuffer( "http://localhost:8080/JSPWiki/api/v1" + pathInfo ) ).when( request ).getRequestURL();
        Mockito.doReturn( token ).when( request ).getHeader( CsrfProtectionFilter.ANTICSRF_PARAM );
        Mockito.doReturn( contentType ).when( request ).getContentType();
        Mockito.doReturn( stream( body ) ).when( request ).getInputStream();
        return request;
    }

    /** Turns the request into a save of the page, with the given text, base version and change note, and the token of the session. */
    private static HttpServletRequest put( final HttpServletRequest request, final String pathInfo, final String token, final String text,
                                           final int baseVersion, final String changeNote ) throws IOException {
        final Map< String, Object > body = new HashMap<>();
        body.put( "text", text );
        body.put( "baseVersion", baseVersion );
        if( changeNote != null ) {
            body.put( "changeNote", changeNote );
        }
        return change( request, "PUT", pathInfo, token, "application/json", JSON.writeValueAsString( body ) );
    }

    /** Returns the anti-CSRF token of the session of the request. */
    private String token( final HttpServletRequest request ) throws Exception {
        return call( read( request, "/session" ) ).json().get( "csrfToken" ).asString();
    }

    /** Writes a policy file made of the given grants and returns its path. */
    private static String policyFile( final Path dir, final String... grants ) throws Exception {
        final Path file = dir.resolve( "api.policy" );
        Files.write( file, String.join( "", grants ).getBytes( StandardCharsets.UTF_8 ) );
        return file.toAbsolutePath().toString();
    }

    /** Turns the request into a read of the given path. */
    private static HttpServletRequest read( final HttpServletRequest request, final String pathInfo ) {
        Mockito.doReturn( "GET" ).when( request ).getMethod();
        Mockito.doReturn( pathInfo ).when( request ).getPathInfo();
        return request;
    }

    private static ServletInputStream stream( final String body ) {
        final InputStream in = new ByteArrayInputStream( body.getBytes( StandardCharsets.UTF_8 ) );
        return new ServletInputStream() {
            @Override
            public int read() throws IOException {
                return in.read();
            }

            @Override
            public boolean isFinished() {
                return false;
            }

            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setReadListener( final ReadListener listener ) {
                // reads never block here
            }
        };
    }

    private static String credentials( final String username, final String password ) {
        return JSON.writeValueAsString( Map.of( "username", username, "password", password ) );
    }

    /** Logs in through the session of the request, as Login.jsp does. */
    private void login( final HttpServletRequest request, final String username, final String password ) throws Exception {
        engine.getManager( AuthenticationManager.class ).login( Wiki.session().find( engine, request ), request, username, password );
    }

    private static Map< String, Object > contract() {
        try( InputStream in = ApiV1Servlet.class.getResourceAsStream( "openapi.yaml" ) ) {
            return new Yaml().load( in );
        } catch( final java.io.IOException e ) {
            throw new IllegalStateException( e );
        }
    }

    /** Follows a local reference such as #/components/schemas/Error. */
    private static Map< String, Object > resolve( final Object node ) {
        Map< String, Object > current = map( node, null );
        while( current.containsKey( "$ref" ) ) {
            Object target = CONTRACT;
            for( final String part : current.get( "$ref" ).toString().substring( 2 ).split( "/" ) ) {
                target = map( target, null ).get( part );
            }
            current = map( target, null );
        }
        return current;
    }

    @SuppressWarnings( "unchecked" )
    private static Map< String, Object > map( final Object node, final String key ) {
        return ( Map< String, Object > )( key == null ? node : ( ( Map< String, Object > )node ).get( key ) );
    }

    @SuppressWarnings( "unchecked" )
    private static List< Object > list( final Map< String, Object > node, final String key ) {
        return ( List< Object > )node.get( key );
    }

    private static Set< String > names( final Reply reply ) {
        final Set< String > names = new HashSet<>();
        reply.json().forEach( name -> names.add( name.asString() ) );
        return names;
    }

    /** A page filter that rejects every save, with a reason that must not reach the client. */
    public static class RejectingFilter extends BasePageFilter {
        static final String REASON = "rejected for a reason of the filter";

        @Override
        public String preSave( final Context context, final String content ) throws FilterException {
            throw new FilterException( REASON );
        }
    }

    /** What the servlet wrote to a mock response. */
    private static final class Reply {
        int status;
        String contentType;
        long length = -1;
        final StringWriter body = new StringWriter();
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        final Map< String, String > headers = new HashMap<>();

        JsonNode json() {
            return JSON.readTree( body.toString() );
        }
    }

}
