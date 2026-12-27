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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The text form of an API token, {@code jwk_<id>_<secret>}. The id is public. The secret is only kept as its SHA-256 hash. The
 * encoding is hex because the underscore separator could also occur in base64url.
 *
 * @since 3.0.4
 */
public final class ApiTokenFormat {

    /** Prefix of every token. */
    public static final String PREFIX = "jwk_";

    private static final int ID_BYTES = 8;
    private static final int SECRET_BYTES = 32;
    private static final Pattern FORMAT = Pattern.compile( PREFIX + "([0-9a-f]{" + 2 * ID_BYTES + "})_([0-9a-f]{" + 2 * SECRET_BYTES + "})" );
    private static final SecureRandom RANDOM = new SecureRandom();

    private ApiTokenFormat() {
    }

    /**
     * Splits a token into its id and its secret.
     *
     * @param raw the token as the client sent it
     * @return the id and the secret, or {@code null} if the text does not have the form of a token
     */
    public static String[] split( final String raw ) {
        if( raw == null ) {
            return null;
        }
        final Matcher matcher = FORMAT.matcher( raw );
        return matcher.matches() ? new String[] { matcher.group( 1 ), matcher.group( 2 ) } : null;
    }

    /**
     * Returns the token made of an id and a secret.
     *
     * @param id the public id
     * @param secret the secret
     * @return the token
     */
    static String format( final String id, final String secret ) {
        return PREFIX + id + "_" + secret;
    }

    /**
     * Returns a new random id.
     *
     * @return sixteen lowercase hex digits
     */
    static String newId() {
        return randomHex( ID_BYTES );
    }

    /**
     * Returns a new random secret.
     *
     * @return sixty-four lowercase hex digits
     */
    static String newSecret() {
        return randomHex( SECRET_BYTES );
    }

    /**
     * Returns the SHA-256 hash of the secret, as the store keeps it.
     *
     * @param secret the secret
     * @return the hash
     */
    static byte[] hash( final String secret ) {
        try {
            return MessageDigest.getInstance( "SHA-256" ).digest( secret.getBytes( StandardCharsets.UTF_8 ) );
        } catch( final NoSuchAlgorithmException e ) {
            throw new IllegalStateException( "JVM without SHA-256 support", e );
        }
    }

    static String toHex( final byte[] bytes ) {
        final StringBuilder sb = new StringBuilder( bytes.length * 2 );
        for( final byte b : bytes ) {
            sb.append( Character.forDigit( ( b >> 4 ) & 0x0F, 16 ) ).append( Character.forDigit( b & 0x0F, 16 ) );
        }
        return sb.toString();
    }

    static byte[] fromHex( final String hex ) {
        final byte[] bytes = new byte[ hex.length() / 2 ];
        for( int i = 0; i < bytes.length; i++ ) {
            bytes[ i ] = ( byte )( ( Character.digit( hex.charAt( 2 * i ), 16 ) << 4 ) + Character.digit( hex.charAt( 2 * i + 1 ), 16 ) );
        }
        return bytes;
    }

    private static String randomHex( final int bytes ) {
        final byte[] random = new byte[ bytes ];
        RANDOM.nextBytes( random );
        return toHex( random );
    }

}
