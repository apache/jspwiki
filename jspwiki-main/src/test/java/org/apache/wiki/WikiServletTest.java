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
package org.apache.wiki;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.io.FileUtils;
import org.apache.wiki.auth.authorize.XMLGroupDatabase;
import org.apache.wiki.auth.user.XMLUserDatabase;
import org.apache.wiki.util.PropertyReader;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Properties;
import java.util.UUID;


class WikiServletTest {

    @Test
    void testDoGet() throws Exception {
        final HttpServletRequest req = HttpMockFactory.createHttpRequest( "/JSPWiki", "/wiki/Wiki.jsp" );
        final HttpServletResponse res = HttpMockFactory.createHttpResponse();
        final WikiServlet wikiServlet = new WikiServlet();
        final ServletConfig config = isolatedServletConfig( "/JSPWiki" );

        wikiServlet.init( config );
        wikiServlet.doGet( req, res );
        wikiServlet.destroy();

        Mockito.verify( req ).getRequestDispatcher( "/Wiki.jsp?page=Main&null" );
    }

    @Test
    void testNastyDoPost() throws Exception {
        final HttpServletRequest req = HttpMockFactory.createHttpRequest( "/JSPWiki", "/wiki/Edit.jsp" );
        final HttpServletResponse res = HttpMockFactory.createHttpResponse();
        final WikiServlet wikiServlet = new WikiServlet();
        final ServletConfig config = isolatedServletConfig( "/JSPWiki" );

        wikiServlet.init( config );
        wikiServlet.doPost( req, res );
        wikiServlet.destroy();

        Mockito.verify( req ).getRequestDispatcher( "/Wiki.jsp?page=Main&null" );
    }

    // WikiServlet.init() bootstraps a WikiEngine straight from the mock ServletContext, bypassing
    // TestEngine's isolation. Point it at its own copy of jspwiki-custom.properties, with the user and
    // group databases pointed at their own fresh copies, so it doesn't race another test's engine on
    // the shared target/test-classes/userdatabase.xml and groupdatabase.xml (surefire runs one thread per core).
    private static ServletConfig isolatedServletConfig( final String contextName ) throws Exception {
        final ServletConfig config = HttpMockFactory.createServletConfig( contextName );

        final Properties props = new Properties();
        try( final InputStream in = WikiServletTest.class.getResourceAsStream( "/jspwiki-custom.properties" ) ) {
            props.load( in );
        }
        props.setProperty( XMLUserDatabase.PROP_USERDATABASE, uniqueCopyOf( "userdatabase.xml" ).getAbsolutePath() );
        props.setProperty( XMLGroupDatabase.PROP_DATABASE, uniqueCopyOf( "groupdatabase.xml" ).getAbsolutePath() );

        final File customProps = new File( "target/" + UUID.randomUUID() + "-jspwiki-custom.properties" );
        try( final OutputStream out = Files.newOutputStream( customProps.toPath() ) ) {
            props.store( out, null );
        }
        final ServletContext context = config.getServletContext();
        Mockito.when( context.getInitParameter( PropertyReader.PARAM_CUSTOMCONFIG ) ).thenReturn( customProps.getAbsolutePath() );
        return config;
    }

    private static File uniqueCopyOf( final String resourceName ) throws Exception {
        final File target = new File( "target/" + UUID.randomUUID() + "-" + resourceName );
        try( final InputStream in = WikiServletTest.class.getResourceAsStream( "/" + resourceName ) ) {
            FileUtils.copyToFile( in, target );
        }
        return target;
    }

}
