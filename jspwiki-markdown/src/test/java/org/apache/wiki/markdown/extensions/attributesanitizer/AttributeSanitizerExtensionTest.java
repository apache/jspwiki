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
package org.apache.wiki.markdown.extensions.attributesanitizer;

import com.vladsch.flexmark.html.HtmlRenderer;
import com.vladsch.flexmark.util.data.MutableDataSet;
import com.vladsch.flexmark.util.html.MutableAttributes;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Regression tests for {@link AttributeSanitizerExtension} that do not go through a full markdown render, so they
 * can pin down the escapeHtml configuration itself rather than its effect on a particular page.
 */
public class AttributeSanitizerExtensionTest {

    @Test
    public void testOneInstanceConfiguredForRawHtmlDoesNotDisableAnother() {
        final AttributeSanitizerExtension sanitizedExtension = AttributeSanitizerExtension.create();
        sanitizedExtension.rendererOptions( optionsWithEscapeHtml( true ) );

        // a second, unrelated page is configured to allow raw, unsanitized HTML
        final AttributeSanitizerExtension rawHtmlExtension = AttributeSanitizerExtension.create();
        rawHtmlExtension.rendererOptions( optionsWithEscapeHtml( false ) );

        final MutableAttributes attributes = new MutableAttributes();
        attributes.addValue( "onclick", "alert(1)" );
        sanitizedExtension.sanitize( null, null, attributes );

        Assertions.assertFalse( attributes.contains( "onclick" ),
                "a page not configured for raw HTML must still have its event handler attributes stripped, "
                        + "regardless of what another page's extension instance was configured with" );
    }

    private static MutableDataSet optionsWithEscapeHtml( final boolean escapeHtml ) {
        final MutableDataSet options = new MutableDataSet();
        options.set( HtmlRenderer.ESCAPE_HTML, escapeHtml );
        return options;
    }

}
