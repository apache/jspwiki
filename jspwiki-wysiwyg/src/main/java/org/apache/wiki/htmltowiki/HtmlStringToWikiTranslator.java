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
package org.apache.wiki.htmltowiki;

import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.Engine;
import org.htmlunit.cyberneko.parsers.SAXParser;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.JDOMException;
import org.jdom2.input.SAXBuilder;
import org.jdom2.input.sax.XMLReaderJDOMFactory;
import org.jdom2.output.XMLOutputter;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.SAXNotRecognizedException;
import org.xml.sax.SAXNotSupportedException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.AttributesImpl;
import org.xml.sax.helpers.XMLFilterImpl;

import java.io.IOException;
import java.io.StringReader;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Converting Html to Wiki Markup with NekoHtml for converting html to xhtml and
 * Xhtml2WikiTranslator for converting xhtml to Wiki Markup.
 *
 */
public class HtmlStringToWikiTranslator {
    private static final Logger LOG = LoggerFactory.getLogger(HtmlStringToWikiTranslator.class);
    /** Hands JDOM the HTML parser directly, as it would set SAX features on it that the parser does not know about. */
    private static final XMLReaderJDOMFactory HTML_READER_FACTORY = new XMLReaderJDOMFactory() {
        @Override
        public XMLReader createXMLReader() {
            return new AttributeUriFilter( new SAXParser() );
        }

        @Override
        public boolean isValidating() {
            return false;
        }
    };

    private final Engine e;

    /**
     *  Create a new translator.
     */
    public HtmlStringToWikiTranslator( final Engine e ) {
        this.e = e;
    }

    /**
     *  Translates text from HTML into WikiMarkup without a WikiContext (meaning
     *  some things perhaps cannot be translated).  Uses the default configuration.
     *
     *  @param html HTML text to translate
     *  @return WikiMarkup
     *
     *  @throws JDOMException If parsing fails
     *  @throws IOException For other kinds of errors.
     */
    public String translate( final String html ) throws JDOMException, IOException, ReflectiveOperationException {
        return translate( html, new XHtmlToWikiConfig() );
    }

    /**
     *  Translates text from HTML into WikiMarkup with a WikiContext.  The translation
     *  accuracy is better.  Uses the default configuration.
     *
     *  @param html HTML text to translate
     *  @param wikiContext The WikiContext to use.
     *  @return WikiMarkup
     *
     *  @throws JDOMException If parsing fails
     *  @throws IOException For other kinds of errors.
     */
    public String translate( final String html, final Context wikiContext ) throws JDOMException, IOException, ReflectiveOperationException {
        return translate( html, new XHtmlToWikiConfig( wikiContext ) );
    }

    /**
     *  Translates text from HTML into WikiMarkup using a specified configuration.
     *
     *  @param html HTML text to translate
     *  @param config The configuration to use.
     *  @return WikiMarkup
     *
     *  @throws JDOMException If parsing fails
     *  @throws IOException For other kinds of errors.
     */
    public String translate( final String html, final XHtmlToWikiConfig config ) throws JDOMException, IOException, ReflectiveOperationException {
        final Element element = htmlStringToElement( html );
        final XHtmlElementToWikiTranslator xhtmlTranslator = new XHtmlElementToWikiTranslator( e, element, config );
        return xhtmlTranslator.getWikiString();
    }

    /**
     * Use NekoHtml to parse HTML like well-formed XHTML
     *
     * @param html HTML to parse.
     * @return xhtml jdom root element (node "html")
     * @throws JDOMException when errors occur in parsing
     * @throws IOException when an I/O error prevents a document from being fully parsed
     */
    private Element htmlStringToElement( final String html ) throws JDOMException, IOException {
        final SAXBuilder builder = new SAXBuilder( HTML_READER_FACTORY, null, null );
        
        try {
            // disallow DOCTYPE declarations
            builder.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        } catch (Exception ex) {
            LOG.debug(ex.getMessage());
        }
        try {
            // Disable external general and parameter entities
            builder.setFeature("http://xml.org/sax/features/external-general-entities", false);
        } catch (Exception ex) {
            LOG.debug(ex.getMessage());
        }
        try {
            builder.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        } catch (Exception ex) {
            LOG.debug(ex.getMessage());
        }

        try {
            // Disable external DTDs and entity expansion
            builder.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        } catch (Exception ex) {
            LOG.debug(ex.getMessage());
        }
        builder.setExpandEntities(false);
        final Document doc = builder.build( new StringReader( html ) );
        return doc.getRootElement();
    }

    /**
     *  A static helper method to create HTML from an Element.
     *
     *  @param element The element to get HTML from.
     *  @return HTML
     */
    public static String element2String( final Element element ) {
        final Document document = new Document( element );
        final XMLOutputter outputter = new XMLOutputter();
        return outputter.outputString( document );
    }

    /**
     *  The HTML parser reports {@code null} as the namespace URI of the attributes, where the SAX contract says it is the empty string,
     *  and JDOM cannot handle that.
     */
    private static final class AttributeUriFilter extends XMLFilterImpl {

        private static final Set< String > EXTERNAL_ENTITY_FEATURES = new HashSet<>( Arrays.asList(
                "http://apache.org/xml/features/disallow-doctype-decl",
                "http://xml.org/sax/features/external-general-entities",
                "http://xml.org/sax/features/external-parameter-entities",
                "http://apache.org/xml/features/nonvalidating/load-external-dtd") );

        AttributeUriFilter( final XMLReader parent ) {
            super( parent );
        }

        /**
         * JDOM sets the features of its reader that handle external entities. The HTML parser never resolves them, and does not
         * know those features, so whatever JDOM asks for is not an error.
         */
        @Override
        public void setFeature( final String name, final boolean value ) throws SAXNotRecognizedException, SAXNotSupportedException {
            try {
                super.setFeature( name, value );
            } catch( final SAXNotRecognizedException | SAXNotSupportedException e ) {
                if( !EXTERNAL_ENTITY_FEATURES.contains( name ) ) {
                    throw e;
                }
            }
        }

        @Override
        public void startElement( final String uri, final String localName, final String qName, final Attributes atts ) throws SAXException {
            final AttributesImpl attributes = new AttributesImpl( atts );
            for( int i = 0; i < attributes.getLength(); i++ ) {
                if( attributes.getURI( i ) == null ) {
                    attributes.setURI( i, "" );
                }
            }
            super.startElement( uri, localName, qName, attributes );
        }

    }

}
