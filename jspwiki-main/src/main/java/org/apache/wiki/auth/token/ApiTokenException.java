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

/**
 * Tells why a token could not be issued or revoked.
 *
 * @since 3.0.4
 */
public class ApiTokenException extends Exception {

    private static final long serialVersionUID = 1L;

    /** The reason of the failure. */
    public enum Reason {
        /** The password of the owner is not the one of the user database. */
        WRONG_PASSWORD,
        /** The profile of the owner is locked. */
        LOCKED,
        /** The owner has no profile in the user database, so its tokens could not be checked. */
        NO_PROFILE,
        /** The owner already has the maximum number of live tokens. */
        TOO_MANY,
        /** The token store could not be written. */
        STORAGE
    }

    private final Reason reason;

    /**
     * Creates the exception.
     *
     * @param reason why the request failed
     * @param message a description for the log
     */
    public ApiTokenException( final Reason reason, final String message ) {
        super( message );
        this.reason = reason;
    }

    /**
     * Creates the exception.
     *
     * @param reason why the request failed
     * @param message a description for the log
     * @param cause the exception that caused the failure
     */
    public ApiTokenException( final Reason reason, final String message, final Throwable cause ) {
        super( message, cause );
        this.reason = reason;
    }

    /**
     * Returns why the request failed.
     *
     * @return the reason
     */
    public Reason getReason() {
        return reason;
    }

}
