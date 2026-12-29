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
package org.apache.wiki.forms;

import org.apache.wiki.api.plugin.Plugin;
import org.jdom2.Element;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;

public class FormSelectTest {

    private Element buildSelect( final Map< String, String > pluginParams, final Map< String, String > ctxValues ) throws Exception {
        final Method m = FormSelect.class.getDeclaredMethod( "buildSelect", Map.class, Map.class, ResourceBundle.class );
        m.setAccessible( true );
        return ( Element )m.invoke( new FormSelect(), pluginParams, ctxValues, ResourceBundle.getBundle( Plugin.CORE_PLUGINS_RESOURCEBUNDLE ) );
    }

    private List< String > optionTexts( final Element select ) {
        return select.getChildren( "option" ).stream().map( Element::getText ).toList();
    }

    @Test
    public void testDefaultSeparatorStillSplits() throws Exception {
        final Map< String, String > params = new HashMap<>();
        params.put( FormElement.PARAM_INPUTNAME, "colour" );
        params.put( FormElement.PARAM_VALUE, "red;green;blue" );

        final Element select = buildSelect( params, new HashMap<>() );

        Assertions.assertEquals( List.of( "red", "green", "blue" ), optionTexts( select ) );
    }

    @Test
    public void testRegexMetacharacterSeparatorIsTreatedLiterally() throws Exception {
        // a separator that happens to be a regex metacharacter must still split on the literal
        // character, not be interpreted as a regexp (e.g. "." as "split on every character")
        final Map< String, String > params = new HashMap<>();
        params.put( FormElement.PARAM_INPUTNAME, "colour" );
        params.put( FormElement.PARAM_VALUE, "red.green.blue" );
        params.put( "separator", "." );

        final Element select = buildSelect( params, new HashMap<>() );

        Assertions.assertEquals( List.of( "red", "green", "blue" ), optionTexts( select ) );
    }

    @Test
    public void testPathologicalRegexSeparatorIsTreatedLiterally() throws Exception {
        // a form submission can set "separator.<inputName>"; this must never be handed to
        // String.split() as a live regexp, whatever an end user types into it
        final Map< String, String > params = new HashMap<>();
        params.put( FormElement.PARAM_INPUTNAME, "colour" );
        params.put( FormElement.PARAM_VALUE, "red(a+)+green(a+)+blue" );
        params.put( "separator", "(a+)+" );

        final Element select = buildSelect( params, new HashMap<>() );

        Assertions.assertEquals( List.of( "red", "green", "blue" ), optionTexts( select ) );
    }

}
