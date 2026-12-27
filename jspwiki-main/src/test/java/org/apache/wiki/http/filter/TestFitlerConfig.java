/*
 * Copyright 2026 The Apache Software Foundation.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.wiki.http.filter;

import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletContext;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import org.apache.commons.io.FileUtils;
import org.apache.wiki.HttpMockFactory;
import org.apache.wiki.auth.authorize.XMLGroupDatabase;
import org.apache.wiki.auth.user.XMLUserDatabase;
import org.apache.wiki.util.PropertyReader;
import static org.mockito.Mockito.when;

/**
 *
 * =
 */
public class TestFitlerConfig implements FilterConfig {

    public Map<String, String> settings = new HashMap<>();
    private ServletContext servletContext;

    @Override
    public String getFilterName() {
        return "Test";
    }

    @Override
    public ServletContext getServletContext() {
        if( servletContext == null ) {
            servletContext = isolatedServletContext( "wiki" );
        }
        return servletContext;
    }

    // ForwardedHeaderFilter.init() bootstraps a WikiEngine straight from this ServletContext, bypassing
    // TestEngine's isolation. Point it at its own copy of jspwiki-custom.properties, with the user and
    // group databases pointed at their own fresh copies, so it doesn't race another test's engine on
    // the shared target/test-classes/userdatabase.xml and groupdatabase.xml (surefire runs one thread per core).
    private static ServletContext isolatedServletContext( final String contextName ) {
        final ServletContext context = HttpMockFactory.createServletContext( contextName );
        try {
            final Properties props = new Properties();
            try( final InputStream in = TestFitlerConfig.class.getResourceAsStream( "/jspwiki-custom.properties" ) ) {
                props.load( in );
            }
            props.setProperty( XMLUserDatabase.PROP_USERDATABASE, uniqueCopyOf( "userdatabase.xml" ).getAbsolutePath() );
            props.setProperty( XMLGroupDatabase.PROP_DATABASE, uniqueCopyOf( "groupdatabase.xml" ).getAbsolutePath() );

            final File customProps = new File( "target/" + UUID.randomUUID() + "-jspwiki-custom.properties" );
            try( final OutputStream out = Files.newOutputStream( customProps.toPath() ) ) {
                props.store( out, null );
            }
            when( context.getInitParameter( PropertyReader.PARAM_CUSTOMCONFIG ) ).thenReturn( customProps.getAbsolutePath() );
        } catch( final IOException e ) {
            throw new UncheckedIOException( e );
        }
        return context;
    }

    private static File uniqueCopyOf( final String resourceName ) throws IOException {
        final File target = new File( "target/" + UUID.randomUUID() + "-" + resourceName );
        try( final InputStream in = TestFitlerConfig.class.getResourceAsStream( "/" + resourceName ) ) {
            FileUtils.copyToFile( in, target );
        }
        return target;
    }

    @Override
    public String getInitParameter(String name) {
        return settings.get(name);
    }

    @Override
    public Enumeration<String> getInitParameterNames() {
        throw new UnsupportedOperationException("Not supported yet."); // Generated from nbfs://nbhost/SystemFileSystem/Templates/Classes/Code/GeneratedMethodBody
    }

}
