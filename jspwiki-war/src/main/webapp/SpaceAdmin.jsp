<%--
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
--%>
<%@page import="java.net.URLEncoder"%>
<%@page import="org.apache.wiki.api.core.ContextEnum"%>
<%@page import="tools.jackson.databind.node.ObjectNode"%>
<%@page import="tools.jackson.databind.ObjectMapper"%>
<%@page import="tools.jackson.databind.JsonNode"%>
<%@page import="java.util.ArrayList"%>
<%@page import="java.util.Iterator"%>
<%@page import="org.apache.wiki.spaces.PermissionGrant"%>
<%@page import="java.time.Instant"%>
<%@page import="org.apache.wiki.spaces.AclMode"%>
<%@page import="java.util.Map"%>
<%@page import="java.util.LinkedHashMap"%>
<%@page import="java.util.List"%>
<%@page import="org.apache.wiki.WikiContext"%>
<%@ page import="org.apache.wiki.api.core.Context" %>
<%@ page import="org.apache.wiki.api.core.Engine" %>
<%@ page import="org.apache.wiki.api.exceptions.ProviderException" %>
<%@ page import="org.apache.wiki.api.spi.Wiki" %>
<%@ page import="org.apache.wiki.spaces.SpaceConfig" %>
<%@ page import="org.apache.wiki.spaces.SpaceConfigProvider" %>
<%@ page import="org.apache.wiki.ui.TemplateManager" %>
<%@ page errorPage="/Error.jsp" %>
<%@ taglib uri="http://jspwiki.apache.org/tags" prefix="wiki" %>
<%!
 

  private static final List< String > SPACE_ACTIONS = List.of(
      "view", "edit", "createPage", "deletePage", "upload", "admin"
  );

  private SpaceConfig buildSpaceConfigFromRequest( final HttpServletRequest request,
                                                   final SpaceConfig existing,
                                                   final String mode ) throws Exception {
      final SpaceConfig config = ( existing != null ) ? existing : new SpaceConfig();
      final String paramsJson = request.getParameter( "params" );

      if ( paramsJson != null && !paramsJson.isBlank() ) {
          populateFromJson( config, paramsJson );
      } else {
          populateFromFormFields( config, request );
      }

      // Preserve immutable key in edit mode if already present
      if ( "edit".equalsIgnoreCase( mode ) && existing != null && existing.getKey() != null ) {
          config.setKey( existing.getKey() );
      }

      if ( config.getDefaultPage() == null || config.getDefaultPage().isBlank() ) {
          config.setDefaultPage( "Main" );
      }
      if ( config.getSchemaVersion() <= 0 ) {
          config.setSchemaVersion( SpaceConfig.CURRENT_SCHEMA_VERSION );
      }

      final Instant now = Instant.now();
      if ( existing == null || !"edit".equalsIgnoreCase( mode ) ) {
          config.setCreatedAt( now );
          if ( request.getRemoteUser() != null ) {
              config.setCreatedBy( request.getRemoteUser() );
          }
      }
      config.setUpdatedAt( now );

      return config;
  }

  private void populateFromJson( final SpaceConfig config, final String jsonText ) throws Exception {
      // Example using Jackson ObjectMapper (replace with your JSON library if using Gson/org.json)
      final ObjectMapper mapper =
          new ObjectMapper();
      final JsonNode root = mapper.readTree( jsonText );

      if ( root.hasNonNull( "schemaVersion" ) ) {
          config.setSchemaVersion( root.get( "schemaVersion" ).asInt( SpaceConfig.CURRENT_SCHEMA_VERSION ) );
      }
      if ( root.hasNonNull( "key" ) ) {
          config.setKey( root.get( "key" ).asString().trim() );
      }
      if ( root.hasNonNull( "name" ) ) {
          config.setName( root.get( "name" ).asString().trim() );
      }
      config.setDescription( root.hasNonNull( "description" ) ? root.get( "description" ).asString().trim() : "" );
      config.setDefaultPage( root.hasNonNull( "defaultPage" ) ? root.get( "defaultPage" ).asString().trim() : "Main" );
      config.setDefaultLocale(
          root.hasNonNull( "defaultLocale" ) && !root.get( "defaultLocale" ).asString().isBlank()
              ? root.get( "defaultLocale" ).asString().trim()
              : null
      );
      config.setArchived( root.path( "archived" ).asBoolean( false ) );

      if ( root.hasNonNull( "aclMode" ) ) {
          config.setAclMode( AclMode.valueOf( root.get( "aclMode" ).asString().trim() ) );
      }

      final Map< String, PermissionGrant > perms = new LinkedHashMap<>();
      final JsonNode permsNode = root.path( "permissions" );
      for ( final String action : SPACE_ACTIONS ) {
          final PermissionGrant grant = new PermissionGrant();
          final JsonNode grantNode = permsNode.path( action );
          if ( grantNode.isObject() ) {
              grant.setRoles( readStringList( grantNode.path( "roles" ) ) );
              grant.setGroups( readStringList( grantNode.path( "groups" ) ) );
              grant.setUsers( readStringList( grantNode.path( "users" ) ) );
          }
          perms.put( action, grant );
      }
      config.setPermissions( perms );

      final Map< String, Object > attrs = new LinkedHashMap<>();
      final JsonNode attrsNode = root.path( "attributes" );
      if ( attrsNode.isObject() ) {
          final Iterator< String > fields = ((ObjectNode)attrsNode).propertyNames().iterator();
          while ( fields.hasNext() ) {
              String fieldName = fields.next();
              attrs.put( fieldName, mapper.convertValue( attrsNode.get(fieldName),  Object.class ) );
          }
      }
      config.setAttributes( attrs );
  }

  private List< String > readStringList( final JsonNode arrayNode ) {
      final List< String > list = new ArrayList<>();
      if ( arrayNode != null && arrayNode.isArray() ) {
          for ( final JsonNode item : arrayNode ) {
              if ( item != null && !item.isNull() ) {
                  final String val = item.asText().trim();
                  if ( !val.isEmpty() ) {
                      list.add( val );
                  }
              }
          }
      }
      return list;
  }

  private void populateFromFormFields( final SpaceConfig config, final HttpServletRequest request ) {
      final String key = request.getParameter( "key" );
      final String name = request.getParameter( "name" );
      final String description = request.getParameter( "description" );
      final String defaultPage = request.getParameter( "defaultPage" );
      final String defaultLocale = request.getParameter( "defaultLocale" );
      final String archivedParam = request.getParameter( "archived" );
      final String aclModeParam = request.getParameter( "aclMode" );

      if ( key != null ) {
          config.setKey( key.trim() );
      }
      if ( name != null ) {
          config.setName( name.trim() );
      }
      config.setDescription( description != null ? description.trim() : "" );
      config.setDefaultPage( ( defaultPage != null && !defaultPage.isBlank() ) ? defaultPage.trim() : "Main" );
      config.setDefaultLocale( ( defaultLocale != null && !defaultLocale.isBlank() ) ? defaultLocale.trim() : null );
      config.setArchived( "on".equalsIgnoreCase( archivedParam ) || "true".equalsIgnoreCase( archivedParam ) );

      if ( aclModeParam != null && !aclModeParam.isBlank() ) {
          config.setAclMode( AclMode.valueOf( aclModeParam.trim() ) );
      }
  }
   
  %>
  
  <%
  Engine wiki = Wiki.engine().find( getServletConfig() );
    // Create wiki context and check for authorization
  Context wikiContext = Wiki.context().create( wiki, request, ContextEnum.PAGE_VIEW.getRequestContext() );
  request.setAttribute( Context.ATTR_CONTEXT, wikiContext );
  final SpaceConfigProvider provider = wiki.getManager( SpaceConfigProvider.class );

  String mode = request.getParameter( "mode" );
  final String spaceParam = request.getParameter( "space" );
  SpaceConfig space = null;
  String errorMessage = null;
  if ( "POST".equalsIgnoreCase( request.getMethod() ) ) {
            // CsrfProtectionFilter runs prior to JSP; read & validate params / SpaceConfig payload here

      mode = ( mode != null && !mode.isBlank() ) ? mode : "create";
      try {
          if ( provider == null ) {
              throw new IllegalStateException( "SpaceConfigProvider is not initialized." );
          }

          final String targetKey = ( spaceParam != null && !spaceParam.isBlank() )
              ? spaceParam.trim()
              : request.getParameter( "key" );
          final SpaceConfig existing = ( targetKey != null && !targetKey.isBlank() )
              ? provider.getSpace( targetKey )
              : null;

          final SpaceConfig toSave = buildSpaceConfigFromRequest( request, existing, mode );

          if ( toSave.getKey() == null || !toSave.getKey().matches( "[A-Za-z0-9_-]{1,64}" ) ) {
              throw new IllegalArgumentException( "Invalid space key." );
          }
          if ( toSave.getName() == null || toSave.getName().isBlank() ) {
              throw new IllegalArgumentException( "Space display name is required." );
          }

          if ( "edit".equalsIgnoreCase( mode ) ) {
              if ( existing == null ) {
                  throw new ProviderException( "Cannot update non-existent space: " + toSave.getKey() );
              }
              space = provider.upsertSpace( toSave );
          } else {
              if ( provider.spaceExists( toSave.getKey() ) ) {
                  throw new ProviderException( "Space already exists: " + toSave.getKey() );
              }
              space = provider.upsertSpace( toSave );
          }

          // If called via fetch() (ajax/params), return clean JSON status and stop rendering HTML
          if ( request.getParameter( "params" ) != null ) {
              response.setContentType( "application/json;charset=UTF-8" );
              response.setStatus( HttpServletResponse.SC_OK );
              out.print( "{\"status\":\"ok\",\"key\":\"" + space.getKey()
                  + "\",\"redirectUrl\":\"" + request.getContextPath() + "/Spaces.jsp\"}" );
              return;
          }
          if (space!=null)
            response.sendRedirect( request.getContextPath() + "/Wiki.jsp?page=" +URLEncoder.encode( space.getDefaultPage()) + "&space=" + URLEncoder.encode(space.getKey()) );

          response.sendRedirect( request.getContextPath() + "/Wiki.jsp" );
          return;
      } catch ( final Exception ex ) {
          errorMessage = ex.getMessage();
          if ( request.getParameter( "params" ) != null ) {
              response.setContentType( "application/json;charset=UTF-8" );
              response.setStatus( HttpServletResponse.SC_BAD_REQUEST );
              final String escaped = errorMessage != null
                  ? errorMessage.replace( "\\", "\\\\" ).replace( "\"", "\\\"" )
                  : "Failed to save space.";
              out.print( "{\"error\":\"" + escaped + "\"}" );
              return;
          }
      }
  }

  if ( space == null && spaceParam != null && !spaceParam.isBlank() && provider != null ) {
      try {
          space = provider.getSpace( spaceParam );
          if ( space != null && ( mode == null || mode.isBlank() ) ) {
              mode = "edit";
          }
      } catch ( final ProviderException ex ) {
          errorMessage = ex.getMessage();
      }
  }

  if ( mode == null || mode.isBlank() ) {
      mode = ( space != null ) ? "edit" : "create";
  }

  request.setAttribute( "spaceAdminMode", mode );
  request.setAttribute( "spaceConfig", space );
  request.setAttribute( "spaceAdminError", errorMessage );
  if (space!=null)
      request.setAttribute( "backToSpacesUrl", request.getContextPath() +  "/Wiki.jsp?page=" +URLEncoder.encode( space.getDefaultPage()) + "&space=" + URLEncoder.encode(space.getKey())  );
  else   
      request.setAttribute( "backToSpacesUrl", request.getContextPath() +  "/SpaceAdmin.jsp");

  final String contentPage = wiki.getManager( TemplateManager.class )
      .findJSP( pageContext, wikiContext.getTemplate(), "SpaceAdminTemplate.jsp" );
%>
<wiki:Include page="<%=contentPage%>" />