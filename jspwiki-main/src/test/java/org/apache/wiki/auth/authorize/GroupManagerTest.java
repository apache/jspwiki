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
package org.apache.wiki.auth.authorize;

import org.apache.commons.lang3.ArrayUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.wiki.HttpMockFactory;
import org.apache.wiki.TestEngine;
import org.apache.wiki.WikiSessionTest;
import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.ContextEnum;
import org.apache.wiki.api.core.Session;
import org.apache.wiki.api.spi.Wiki;
import org.apache.wiki.api.exceptions.WikiException;
import org.apache.wiki.auth.AuthenticationManager;
import org.apache.wiki.auth.GroupPrincipal;
import org.apache.wiki.auth.NoSuchPrincipalException;
import org.apache.wiki.auth.SecurityEventTrap;
import org.apache.wiki.auth.Users;
import org.apache.wiki.auth.WikiPrincipal;
import org.apache.wiki.auth.WikiSecurityException;
import org.apache.wiki.event.WikiSecurityEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.security.Principal;
import java.util.Properties;

public class GroupManagerTest
{
    private TestEngine        m_engine;

    private GroupManager      m_groupMgr;

    private final SecurityEventTrap m_trap = new SecurityEventTrap();

    private Session m_session;

    @BeforeEach
    public void setUp() throws Exception
    {
        final Properties props = TestEngine.getTestProperties();

        m_engine = new TestEngine( props );
        m_groupMgr = m_engine.getManager( GroupManager.class );
        m_session = WikiSessionTest.adminSession( m_engine );

        // Flush any pre-existing groups (left over from previous Assertions.failures, perhaps)
        try
        {
            m_groupMgr.removeGroup( "Test" );
            m_groupMgr.removeGroup( "Test2" );
            m_groupMgr.removeGroup( "Test3" );
        }
        catch ( final NoSuchPrincipalException e )
        {
            // It's not a problem if we can't find the principals...
        }

        m_groupMgr.addWikiEventListener( m_trap );
        m_trap.clearEvents();

        // Add 3 test groups
        Group group;
        group = m_groupMgr.parseGroup( "Test", "Alice \n Bob \n Charlie", true );
        m_groupMgr.setGroup( m_session, group );
        group = m_groupMgr.parseGroup( "Test2", "Bob", true );
        m_groupMgr.setGroup( m_session, group );
        group = m_groupMgr.parseGroup( "Test3", "Fred", true );
        m_groupMgr.setGroup( m_session, group );

        // We should see 3 events: 1 for each group add
        Assertions.assertEquals( 3, m_trap.events().length );
        m_trap.clearEvents();
    }

    @AfterEach
    public void tearDown() throws WikiException
    {
        m_groupMgr.removeGroup( "Test" );
        m_groupMgr.removeGroup( "Test2" );
        m_groupMgr.removeGroup( "Test3" );
   }

    @Test
    public void testAdminGroupCannotBeRemoved() throws WikiSecurityException
    {
        // other tests rely on a pre-existing Admin group, so it is only created, and later deleted, when it is missing
        Group created = null;
        try {
            m_groupMgr.getGroup( "Admin" );
        } catch( final NoSuchPrincipalException e ) {
            created = m_groupMgr.parseGroup( "Admin", "Alice", true );
            m_groupMgr.setGroup( m_session, created );
        }
        try {
            Assertions.assertThrows( WikiSecurityException.class, () -> m_groupMgr.removeGroup( "Admin" ) );
            Assertions.assertNotNull( m_groupMgr.getGroup( "Admin" ), "The Admin group must still exist" );
        } finally {
            if( created != null ) {
                m_groupMgr.getGroupDatabase().delete( created );
            }
        }
    }

    @Test
    public void testParseGroup() throws WikiSecurityException
    {
        String members = "Biff";
        Group group = m_groupMgr.parseGroup( "Group1", members, true );
        Assertions.assertEquals( 1, group.members().length );
        Assertions.assertTrue ( group.isMember( new WikiPrincipal( "Biff" ) ) );

        members = "Biff \n SteveAustin \n FredFlintstone";
        group = m_groupMgr.parseGroup( "Group2", members, true );
        Assertions.assertEquals( 3, group.members().length );
        Assertions.assertTrue ( group.isMember( new WikiPrincipal( "Biff" ) ) );
        Assertions.assertTrue ( group.isMember( new WikiPrincipal( "SteveAustin" ) ) );
        Assertions.assertTrue ( group.isMember( new WikiPrincipal( "FredFlintstone" ) ) );
    }

    @Test
    public void testGetRoles()
    {
        final Principal[] roles = m_groupMgr.getRoles();
        Assertions.assertTrue( ArrayUtils.contains( roles, new GroupPrincipal( "Test" ) ), "Found Test" );
        Assertions.assertTrue( ArrayUtils.contains( roles, new GroupPrincipal( "Test2" ) ), "Found Test2" );
        Assertions.assertTrue( ArrayUtils.contains( roles, new GroupPrincipal( "Test3" ) ), "Found Test3" );
    }

    @Test
    public void testGroupMembership() throws Exception
    {
        // Anonymous; should belong to NO groups
        Session s = WikiSessionTest.anonymousSession( m_engine );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test2" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test3" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "NonExistant" ) ) );

        // Alice is asserted; should belong to NO groups
        s = WikiSessionTest.assertedSession( m_engine, Users.ALICE );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test2" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test3" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "NonExistant" ) ) );

        // Alice is authenticated; should belong to Test
        s = WikiSessionTest.authenticatedSession( m_engine, Users.ALICE, Users.ALICE_PASS );
        Assertions.assertTrue( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test2" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test3" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "NonExistant" ) ) );

        // Bob is authenticated; should belong to Test & Test2
        s = WikiSessionTest.authenticatedSession( m_engine, Users.BOB, Users.BOB_PASS );
        Assertions.assertTrue( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test" ) ) );
        Assertions.assertTrue( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test2" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test3" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "NonExistant" ) ) );

        // Charlie is authenticated; should belong to Test
        s = WikiSessionTest.authenticatedSession( m_engine, Users.CHARLIE, Users.CHARLIE_PASS );
        Assertions.assertTrue( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test2" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test3" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "NonExistant" ) ) );

        // Fred is authenticated; should belong to Test3
        s = WikiSessionTest.authenticatedSession( m_engine, Users.FRED, Users.FRED_PASS );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test2" ) ) );
        Assertions.assertTrue( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test3" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "NonExistant" ) ) );

        // Nobody loves Biff!
        s = WikiSessionTest.authenticatedSession( m_engine, Users.BIFF, Users.BIFF_PASS );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test2" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "Test3" ) ) );
        Assertions.assertFalse( m_groupMgr.isUserInRole( s, new GroupPrincipal( "NonExistant" ) ) );
    }

    @Test
    public void testGroupAddEvents() throws Exception
    {
        // Flush any pre-existing groups (left over from previous Assertions.failures, perhaps)
        try
        {
            m_groupMgr.removeGroup( "Events" );
        }
        catch ( final NoSuchPrincipalException e )
        {
            // It's not a problem if we get here...
        }
        m_trap.clearEvents();

        Group group = m_groupMgr.parseGroup( "Events", "", true );
        m_groupMgr.setGroup( m_session, group );
        final WikiSecurityEvent event;
        group = m_groupMgr.getGroup( "Events" );
        group.add( new WikiPrincipal( "Alice" ) );
        group.add( new WikiPrincipal( "Bob" ) );
        group.add( new WikiPrincipal( "Charlie" ) );

        // We should see a GROUP_ADD event
        final WikiSecurityEvent[] events = m_trap.events();
        Assertions.assertEquals( 1, events.length );
        event = events[0];
        Assertions.assertEquals( m_groupMgr, event.getSrc() );
        Assertions.assertEquals( WikiSecurityEvent.GROUP_ADD, event.getType() );
        Assertions.assertEquals( group, event.getTarget() );

        // Clean up
        m_groupMgr.removeGroup( "Events" );
    }

    /** The page that creates a group runs the context version of parseGroup with the parameters of the request. */
    private Context contextOfLoggedInUser( final String login, final String password, final String group, final String members ) throws Exception {
        final HttpServletRequest request = HttpMockFactory.createHttpRequest();
        Mockito.doReturn( group ).when( request ).getParameter( "group" );
        Mockito.doReturn( members ).when( request ).getParameter( "members" );
        final Session session = Wiki.session().find( m_engine, request );
        m_engine.getManager( AuthenticationManager.class ).login( session, request, login, password );
        Assertions.assertTrue( session.isAuthenticated() );
        return Wiki.context().create( m_engine, request, ContextEnum.WIKI_CREATE_GROUP.getRequestContext() );
    }

    @Test
    public void testUserWithoutPrivilegesCannotCreateTheAdminGroupFromAPage() throws Exception
    {
        final Context context = contextOfLoggedInUser( Users.JANNE, Users.JANNE_PASS, "Admin", Users.JANNE );

        Assertions.assertThrows( WikiSecurityException.class, () -> m_groupMgr.parseGroup( context, true ) );
    }

    @Test
    public void testAdministratorCanCreateTheAdminGroupFromAPage() throws Exception
    {
        final Context context = contextOfLoggedInUser( Users.ADMIN, Users.ADMIN_PASS, "Admin", Users.ADMIN );

        Assertions.assertEquals( "Admin", m_groupMgr.parseGroup( context, true ).getName() );
    }

    @Test
    public void testUserWithoutPrivilegesCanCreateOtherGroupsFromAPage() throws Exception
    {
        final Context context = contextOfLoggedInUser( Users.JANNE, Users.JANNE_PASS, "Team", Users.JANNE );

        Assertions.assertEquals( "Team", m_groupMgr.parseGroup( context, true ).getName() );
    }

    @Test
    public void testInstallerCanStillCreateTheAdminGroup() throws Exception
    {
        // the installer has no logged in user and calls the version of parseGroup that takes the name
        Assertions.assertEquals( "Admin", m_groupMgr.parseGroup( "Admin", "Administrator", true ).getName() );
    }

    @Test
    public void testUserWithoutPrivilegesCannotHijackTheAdminGroupViaSetGroup() throws Exception
    {
        // other tests rely on a pre-existing Admin group, so it is only created, and later deleted, when it is missing
        Group created = null;
        try {
            m_groupMgr.getGroup( "Admin" );
        } catch( final NoSuchPrincipalException e ) {
            created = m_groupMgr.parseGroup( "Admin", "Administrator", true );
            m_groupMgr.setGroup( m_session, created );
        }

        try {
            final Session janne = WikiSessionTest.authenticatedSession( m_engine, Users.JANNE, Users.JANNE_PASS );
            Assertions.assertFalse( m_groupMgr.isUserInRole( janne, new GroupPrincipal( "Admin" ) ) );

            // Simulate what EditGroup.jsp does once it has a populated Group: parseGroup(context, false), then setGroup.
            // A non-member must not be able to overwrite the Admin group's membership this way.
            final Group hijacked = m_groupMgr.parseGroup( "Admin", Users.JANNE, false );
            Assertions.assertThrows( WikiSecurityException.class, () -> m_groupMgr.setGroup( janne, hijacked ) );
            Assertions.assertFalse( m_groupMgr.getGroup( "Admin" ).isMember( new WikiPrincipal( Users.JANNE ) ) );
        } finally {
            if( created != null ) {
                m_groupMgr.getGroupDatabase().delete( created );
            }
        }
    }

    @Test
    public void testGroupMemberCanStillEditTheirOwnGroupViaSetGroup() throws Exception
    {
        final Session bob = WikiSessionTest.authenticatedSession( m_engine, Users.BOB, Users.BOB_PASS );
        final Group group = m_groupMgr.parseGroup( "Test2", "Bob \n Charlie", false );

        Assertions.assertDoesNotThrow( () -> m_groupMgr.setGroup( bob, group ) );
        Assertions.assertTrue( m_groupMgr.getGroup( "Test2" ).isMember( new WikiPrincipal( "Charlie" ) ) );
    }

}
