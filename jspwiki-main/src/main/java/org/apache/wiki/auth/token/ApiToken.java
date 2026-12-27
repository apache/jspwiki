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
package org.apache.wiki.auth.token;

import java.time.Instant;

/**
 * An API token without its secret, as the wiki lists it.
 *
 * @param id the public part of the token, sixteen lowercase hex digits
 * @param loginName the login name of the owner
 * @param label the label that the owner gave the token
 * @param scope what the token may do
 * @param created when the token was issued
 * @param expires when the token stops working
 * @param lastUsed when the token last authenticated a request, or {@code null} if it never did
 * @since 3.0.4
 */
public record ApiToken( String id, String loginName, String label, Scope scope, Instant created, Instant expires, Instant lastUsed ) {

    /** What a token may do. A read token may only be used for GET and HEAD requests. */
    public enum Scope {

        READ( "read" ),
        WRITE( "write" );

        private final String value;

        Scope( final String value ) {
            this.value = value;
        }

        /**
         * Returns the name of the scope in the REST API.
         *
         * @return {@code read} or {@code write}
         */
        public String value() {
            return value;
        }

        /**
         * Returns the scope with the given name in the REST API.
         *
         * @param value {@code read} or {@code write}
         * @return the scope
         * @throws IllegalArgumentException if the name is neither
         */
        public static Scope of( final String value ) {
            for( final Scope scope : values() ) {
                if( scope.value.equals( value ) ) {
                    return scope;
                }
            }
            throw new IllegalArgumentException( "Unknown scope " + value );
        }
    }

}
