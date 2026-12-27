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

import org.apache.wiki.TestEngine;
import org.apache.wiki.api.core.Session;
import org.apache.wiki.api.spi.Wiki;
import org.apache.wiki.auth.AuthenticationManager;
import org.apache.wiki.auth.Users;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicLong;

class DefaultApiTokenManagerTest {

    private static final long DAY = 24L * 60 * 60 * 1_000L;

    private TestEngine engine;

    @AfterEach
    void tearDown() {
        if( engine != null ) {
            engine.stop();
        }
    }

    private Properties props( final Path dir ) {
        final Properties props = TestEngine.getTestProperties();
        props.setProperty( "jspwiki.workDir", dir.toAbsolutePath().toString() );
        props.setProperty( ApiTokenManager.PROP_ENABLED, "true" );
        return props;
    }

    private DefaultApiTokenManager manager( final Properties props, final AtomicLong clock ) throws Exception {
        if( engine == null ) {
            engine = TestEngine.build( props );
        }
        final DefaultApiTokenManager manager = new DefaultApiTokenManager( clock::get );
        manager.initialize( engine, props );
        return manager;
    }

    private Session janne() throws Exception {
        final Session session = Wiki.session().guest( engine );
        engine.getManager( AuthenticationManager.class ).login( session, null, Users.JANNE, Users.JANNE_PASS );
        return session;
    }

    @Test
    void aTokenIsRefusedAfterItsLifetime(@TempDir final Path dir) throws Exception {
        final AtomicLong clock = new AtomicLong( 1_000_000_000_000L );
        final DefaultApiTokenManager tokens = manager( props( dir ), clock );
        final ApiTokenManager.IssuedToken issued = tokens.issue( janne(), Users.JANNE_PASS, "short", ApiToken.Scope.READ, 1 );
        Assertions.assertNotNull( tokens.verify( issued.raw() ) );

        clock.addAndGet( DAY + 1_000L );

        Assertions.assertNull( tokens.verify( issued.raw() ) );
        Assertions.assertTrue( tokens.list( Users.JANNE ).isEmpty() );
    }

    @Test
    void theSecretIsNotKeptAndAWrongSecretIsRefused(@TempDir final Path dir) throws Exception {
        final AtomicLong clock = new AtomicLong( 1_000_000_000_000L );
        final DefaultApiTokenManager tokens = manager( props( dir ), clock );
        final ApiTokenManager.IssuedToken issued = tokens.issue( janne(), Users.JANNE_PASS, "keep", ApiToken.Scope.READ, 30 );
        final String secret = issued.raw().substring( issued.raw().lastIndexOf( '_' ) + 1 );

        final String file = Files.readString( Path.of( engine.getWorkDir(), DefaultApiTokenManager.FILE_NAME ), StandardCharsets.UTF_8 );
        Assertions.assertFalse( file.contains( secret ) );
        Assertions.assertTrue( file.contains( issued.token().id() ) );
        Assertions.assertNull( tokens.verify( issued.token().id(), "0".repeat( 64 ) ) );
        Assertions.assertNull( tokens.verify( issued.raw().replace( secret, "0".repeat( 64 ) ) ) );
    }

    @Test
    void theFileIsOwnerOnlyOnPosixFileSystems(@TempDir final Path dir) throws Exception {
        final AtomicLong clock = new AtomicLong( 1_000_000_000_000L );
        final DefaultApiTokenManager tokens = manager( props( dir ), clock );
        tokens.issue( janne(), Users.JANNE_PASS, "perm", ApiToken.Scope.READ, 30 );

        final Path file = Path.of( engine.getWorkDir(), DefaultApiTokenManager.FILE_NAME );
        if( file.getFileSystem().supportedFileAttributeViews().contains( "posix" ) ) {
            Assertions.assertEquals( PosixFilePermissions.fromString( "rw-------" ), Files.getPosixFilePermissions( file ) );
        }
    }

    @Test
    void theTokensAreLoadedAgainAtStart(@TempDir final Path dir) throws Exception {
        final AtomicLong clock = new AtomicLong( 1_000_000_000_000L );
        final Properties props = props( dir );
        final ApiTokenManager.IssuedToken issued = manager( props, clock ).issue( janne(), Users.JANNE_PASS, "again",
                                                                                 ApiToken.Scope.WRITE, 30 );

        final DefaultApiTokenManager restarted = new DefaultApiTokenManager( clock::get );
        restarted.initialize( engine, props );

        final ApiToken verified = restarted.verify( issued.raw() );
        Assertions.assertNotNull( verified );
        Assertions.assertEquals( ApiToken.Scope.WRITE, verified.scope() );
        Assertions.assertEquals( Users.JANNE, verified.loginName() );
    }

    @Test
    void aRevokedTokenIsRefusedAndAnotherOwnerCannotRevokeIt(@TempDir final Path dir) throws Exception {
        final AtomicLong clock = new AtomicLong( 1_000_000_000_000L );
        final DefaultApiTokenManager tokens = manager( props( dir ), clock );
        final ApiTokenManager.IssuedToken issued = tokens.issue( janne(), Users.JANNE_PASS, "gone", ApiToken.Scope.READ, 30 );

        Assertions.assertFalse( tokens.revoke( "someone", issued.token().id() ) );
        Assertions.assertNotNull( tokens.verify( issued.raw() ) );

        Assertions.assertTrue( tokens.revoke( Users.JANNE, issued.token().id() ) );
        Assertions.assertNull( tokens.verify( issued.raw() ) );
    }

    @Test
    void aDisabledManagerIssuesNothing(@TempDir final Path dir) throws Exception {
        final Properties props = props( dir );
        props.setProperty( ApiTokenManager.PROP_ENABLED, "false" );
        final DefaultApiTokenManager tokens = manager( props, new AtomicLong( 1L ) );

        Assertions.assertFalse( tokens.isEnabled() );
        Assertions.assertFalse( Files.exists( Path.of( engine.getWorkDir(), DefaultApiTokenManager.FILE_NAME ) ) );
        Assertions.assertThrows( IllegalStateException.class,
                                 () -> tokens.issue( janne(), Users.JANNE_PASS, "off", ApiToken.Scope.READ, 1 ) );
    }

}
