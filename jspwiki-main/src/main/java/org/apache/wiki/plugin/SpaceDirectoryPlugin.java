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
package org.apache.wiki.plugin;

import org.apache.wiki.api.core.Context;
import org.apache.wiki.api.core.Engine;
import org.apache.wiki.api.exceptions.PluginException;
import org.apache.wiki.api.exceptions.ProviderException;
import org.apache.wiki.api.plugin.Plugin;
import org.apache.wiki.spaces.SpaceConfig;
import org.apache.wiki.spaces.SpaceConfigProvider;
import org.apache.wiki.util.TextUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.wiki.WikiContext;
import org.apache.wiki.spaces.PermissionGrant;
import org.apache.wiki.spaces.SpaceQuery;

/**
 * Renders a directory of wiki spaces from {@link SpaceConfigProvider}.
 *
 * <p>
 * Supported parameters:
 * <ul>
 * <li>{@code includeArchived} - {@code true|false} (default {@code false})</li>
 * <li>{@code sortBy} - {@code name|key|updatedAt} (default {@code name})</li>
 * <li>{@code order} - {@code asc|desc} (default {@code asc})</li>
 * <li>{@code filter} - optional substring filter matched against key, name, or
 * description</li>
 * <li>{@code style} - {@code table|cards} (default {@code table})</li>
 * <li>{@code showPermissions} - {@code true|false} (default {@code false})</li>
 * </ul>
 */
public class SpaceDirectoryPlugin implements Plugin {

    public static final String PARAM_INCLUDE_ARCHIVED = "includeArchived";
    public static final String PARAM_SORT_BY = "sortBy";
    public static final String PARAM_ORDER = "order";
    public static final String PARAM_FILTER = "filter";
    public static final String PARAM_STYLE = "style";
    public static final String PARAM_SHOW_PERMISSIONS = "showPermissions";
    public static final String PARAM_ADMIN_URL = "adminUrl";
    public static final String PARAM_SHOW_ADMIN_LINKS = "showAdminLinks";

    @Override
    public String execute(final Context context, final Map< String, String> params) throws PluginException {
        final Engine engine = context.getEngine();
        final SpaceConfigProvider provider = engine.getManager(SpaceConfigProvider.class);
        if (provider == null) {
            throw new PluginException("SpaceConfigProvider is not registered on the Engine.");
        }

        final boolean includeArchived = Boolean.parseBoolean(params.getOrDefault(PARAM_INCLUDE_ARCHIVED, "false"));
        final boolean showPermissions = Boolean.parseBoolean(params.getOrDefault(PARAM_SHOW_PERMISSIONS, "false"));
        final String sortBy = params.getOrDefault(PARAM_SORT_BY, "name").trim().toLowerCase(Locale.ROOT);
        final String order = params.getOrDefault(PARAM_ORDER, "asc").trim().toLowerCase(Locale.ROOT);
        final String filter = params.getOrDefault(PARAM_FILTER, "").trim().toLowerCase(Locale.ROOT);
        final String style = params.getOrDefault(PARAM_STYLE, "table").trim().toLowerCase(Locale.ROOT);
        final String adminUrl = params.getOrDefault(PARAM_ADMIN_URL, "SpaceAdmin.jsp").trim();
        final boolean showAdminLinks = Boolean.parseBoolean(params.getOrDefault(PARAM_SHOW_ADMIN_LINKS, "true"));
        final List< SpaceConfig> spaces;
        try {
            SpaceQuery query = new SpaceQuery();
            query.setIncludeArchived(includeArchived);
            spaces = new ArrayList<>(provider.listSpaces(query));
        } catch (final ProviderException e) {
            throw new PluginException("Failed to load spaces: " + e.getMessage(), e);
        }

        if (!filter.isEmpty()) {
            spaces.removeIf(s -> !matchesFilter(s, filter));
        }

        spaces.sort(buildComparator(sortBy, "desc".equals(order)));
         StringBuilder sb = new StringBuilder();
        if (spaces.isEmpty()) {
           

            if (showAdminLinks && canManageSpaces(context, null)) {
                final String createHref = TextUtil.replaceEntities(buildCreateSpaceUrl(context, adminUrl));
                sb.append("<div class=\"space-directory-toolbar\">");
                sb.append("<a class=\"btn btn-primary space-create-link\" href=\"")
                        .append(createHref)
                        .append("\">+ Create Space</a>");
                sb.append("</div>\n");
            }
            sb.append("<div class=\"jspwiki-space-directory empty\"><p>No matching spaces found.</p></div>");
            return sb.toString();
        }

        if ("cards".equals(style)) {
            sb.append( renderCards(context, spaces, showPermissions));
            return sb.toString();
        }
        sb.append(renderTable(context, spaces, showPermissions, adminUrl, showAdminLinks));
        return sb.toString();
    }

    private boolean canManageSpaces(final Context context, final SpaceConfig space) {
        // Wire this to your AuthorizationManager / Space permission check:
        // e.g. return authorizationManager.checkPermission( context.getWikiSession(), ... );
        return true;
    }

    private String buildCreateSpaceUrl(final Context context, final String adminUrl) {
        final String sep = adminUrl.contains("?") ? "&" : "?";
        return adminUrl + sep + "mode=create";
    }

    private String buildEditSpaceUrl(final Context context, final String adminUrl, final SpaceConfig space) {
        final String sep = adminUrl.contains("?") ? "&" : "?";
        return adminUrl + sep + "mode=edit&space=" + TextUtil.urlEncode(space.getKey(), "UTF-8");
    }

    private boolean matchesFilter(final SpaceConfig space, final String filter) {
        return containsIgnoreCase(space.getKey(), filter)
                || containsIgnoreCase(space.getName(), filter)
                || containsIgnoreCase(space.getDescription(), filter);
    }

    private boolean containsIgnoreCase(final String value, final String needle) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needle);
    }

    private Comparator< SpaceConfig> buildComparator(final String sortBy, final boolean descending) {
        Comparator< SpaceConfig> cmp = switch (sortBy) {
            case "key" ->
                Comparator.comparing(
                s -> nullToEmpty(s.getKey()), String.CASE_INSENSITIVE_ORDER);
            case "updatedat", "updated" ->
                Comparator.comparing(
                s -> s.getUpdatedAt() != null ? s.getUpdatedAt() : java.time.Instant.EPOCH);
            default ->
                Comparator.comparing(
                s -> nullToEmpty(s.getName()), String.CASE_INSENSITIVE_ORDER);
        };
        return descending ? cmp.reversed() : cmp;
    }

    private String nullToEmpty(final String s) {
        return s != null ? s : "";
    }

    private String buildSpaceUrl(final Context context, final SpaceConfig space) {
        final String defaultPage = (space.getDefaultPage() != null && !space.getDefaultPage().isBlank())
                ? space.getDefaultPage()
                : "Main";
        // Adjust to your space-aware URL / WLR link builder as needed
        return context.getURL(WikiContext.VIEW, defaultPage) + "?space=" + TextUtil.urlEncode(space.getKey(), "UTF-8");
    }

    private String renderTable(final Context context, final List< SpaceConfig> spaces,
            final boolean showPermissions, final String adminUrl, final boolean showAdminLinks) {
        final StringBuilder sb = new StringBuilder();

        sb.append("<div class=\"jspwiki-space-directory\">\n");
        sb.append("<table class=\"table wikitable space-directory-table\">\n");
        sb.append("<thead><tr>");
        sb.append("<th>Space</th>");
        sb.append("<th>Key</th>");
        sb.append("<th>Description</th>");
        sb.append("<th>ACL Mode</th>");
        sb.append("<th>Status</th>");
        if (showPermissions) {
            sb.append("<th>Permissions</th>");
        }
        sb.append("<th>Actions</th>");
        sb.append("</tr></thead>\n<tbody>\n");

        for (final SpaceConfig space : spaces) {
            final String href = TextUtil.replaceEntities(buildSpaceUrl(context, space));
            final String name = TextUtil.replaceEntities(
                    (space.getName() != null && !space.getName().isBlank()) ? space.getName() : space.getKey());
            final String key = TextUtil.replaceEntities(nullToEmpty(space.getKey()));
            final String desc = TextUtil.replaceEntities(nullToEmpty(space.getDescription()));
            final String aclMode = space.getAclMode() != null ? space.getAclMode().name() : "";

            sb.append("<tr>");
            sb.append("<td><a href=\"").append(href).append("\"><strong>").append(name).append("</strong></a></td>");
            sb.append("<td><code>").append(key).append("</code></td>");
            sb.append("<td>").append(desc).append("</td>");
            sb.append("<td><span class=\"badge\">").append(TextUtil.replaceEntities(aclMode)).append("</span></td>");
            sb.append("<td>").append(space.isArchived() ? "<span class=\"badge archived\">Archived</span>" : "<span class=\"badge active\">Active</span>").append("</td>");
            if (showPermissions) {
                sb.append("<td>").append(formatPermissionSummary(space)).append("</td>");
            }
            if (showAdminLinks) {
                sb.append("<td>");
                if (canManageSpaces(context, space)) {
                    final String editHref = TextUtil.replaceEntities(buildEditSpaceUrl(context, adminUrl, space));
                    sb.append("<a class=\"space-edit-link\" href=\"").append(editHref).append("\">Edit</a>");
                }
                sb.append("</td>");
            }
            if (showAdminLinks && canManageSpaces(context, space)) {
                final String editHref = TextUtil.replaceEntities(buildEditSpaceUrl(context, adminUrl, space));
                sb.append(" <a class=\"space-edit-link\" href=\"").append(editHref).append("\">Edit</a>");
            }

            sb.append("</tr>\n");
        }

        sb.append("</tbody></table>\n</div>");
        return sb.toString();
    }

    private String renderCards(final Context context, final List< SpaceConfig> spaces, final boolean showPermissions) {
        final StringBuilder sb = new StringBuilder();
        sb.append("<div class=\"jspwiki-space-directory space-cards\">\n");

        for (final SpaceConfig space : spaces) {
            final String href = TextUtil.replaceEntities(buildSpaceUrl(context, space));
            final String name = TextUtil.replaceEntities(
                    (space.getName() != null && !space.getName().isBlank()) ? space.getName() : space.getKey());
            final String key = TextUtil.replaceEntities(nullToEmpty(space.getKey()));
            final String desc = TextUtil.replaceEntities(nullToEmpty(space.getDescription()));
            final String aclMode = space.getAclMode() != null ? space.getAclMode().name() : "";

            sb.append("<div class=\"space-card\">\n");
            sb.append("  <div class=\"space-card-header\">");
            sb.append("<a href=\"").append(href).append("\"><strong>").append(name).append("</strong></a>");
            sb.append(" <code>").append(key).append("</code>");
            if (space.isArchived()) {
                sb.append(" <span class=\"badge archived\">Archived</span>");
            }
            sb.append("</div>\n");

            if (!desc.isEmpty()) {
                sb.append("  <p class=\"space-card-desc\">").append(desc).append("</p>\n");
            }
            sb.append("  <div class=\"space-card-meta\">ACL Mode: <code>")
                    .append(TextUtil.replaceEntities(aclMode))
                    .append("</code></div>\n");

            if (showPermissions) {
                sb.append("  <div class=\"space-card-perms\">").append(formatPermissionSummary(space)).append("</div>\n");
            }
            sb.append("</div>\n");
        }

        sb.append("</div>");
        return sb.toString();
    }

    private String formatPermissionSummary(final SpaceConfig space) {
        if (space.getPermissions() == null || space.getPermissions().isEmpty()) {
            return "<em>Default</em>";
        }
        final List< String> parts = new ArrayList<>();
        for (final Map.Entry< String, PermissionGrant> entry : space.getPermissions().entrySet()) {
            final PermissionGrant g = entry.getValue();
            int count = (g != null)
                    ? g.getRoles().size() + g.getGroups().size() + g.getUsers().size()
                    : 0;
            if (count > 0) {
                parts.add(TextUtil.replaceEntities(entry.getKey()) + " (" + count + ")");
            }
        }
        return parts.isEmpty() ? "<em>None</em>" : String.join(", ", parts);
    }
}
