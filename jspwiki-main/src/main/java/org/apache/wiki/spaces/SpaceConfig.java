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
package org.apache.wiki.spaces;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * A java pojo for the persistence of wiki space configuration objects.
 *
 * @since 4.0.0
 */
public class SpaceConfig {

    public static final int CURRENT_SCHEMA_VERSION = 1;

    private int schemaVersion = CURRENT_SCHEMA_VERSION;
    private String key;
    private String name;
    private String description;
    private String defaultPage = "Main";
    private String defaultLocale;
    private Instant createdAt;
    private Instant updatedAt;
    private String createdBy;
    /**
     * if true, an archived banner is displayed and all changes to pages are
     * prevented. allows for a safe decommissioning
     */
    private boolean archived = false;
    private AclMode aclMode = AclMode.OVERRIDE;
    private Map<String, PermissionGrant> permissions = new LinkedHashMap<>();
    /**
     * the intent is to provide an extensible key-value bag for optional,
     * space-scoped metadata that doesn't warrant a dedicated top-level field on
     * SpaceConfig or a schema bump.
     *
     * Here is how it is meant to be used:
     *
     * UI & Display Tweaks
     *
     * Space-specific visual cues or options, such as a theme override,
     * accent/banner hint, or whether to show a space indicator badge in certain
     * views.
     *
     * Policy / Behavior Flags Without Schema Churn
     *
     * Experimental or space-local toggles (like whether anonymous/public read
     * is permitted in that space, or whether new pages default to a specific
     * template) while iterating on the design.
     *
     * Plugin, Migration & Integration Metadata
     *
     * Storing importer provenance (such as the original Confluence space key or
     * import timestamp from a migration run) or custom plugin settings tied to
     * the space.
     */
    private Map<String, Object> attributes = new LinkedHashMap<>();

    public SpaceConfig() {
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(final int schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public String getKey() {
        return key;
    }

    public void setKey(final String key) {
        this.key = key;
    }

    public String getName() {
        return name;
    }

    public void setName(final String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(final String description) {
        this.description = description;
    }

    public String getDefaultPage() {
        return defaultPage;
    }

    public void setDefaultPage(final String defaultPage) {
        this.defaultPage = defaultPage;
    }

    public String getDefaultLocale() {
        return defaultLocale;
    }

    public void setDefaultLocale(final String defaultLocale) {
        this.defaultLocale = defaultLocale;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(final Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(final Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(final String createdBy) {
        this.createdBy = createdBy;
    }

    public boolean isArchived() {
        return archived;
    }

    public void setArchived(final boolean archived) {
        this.archived = archived;
    }

    public AclMode getAclMode() {
        return aclMode;
    }

    public void setAclMode(final AclMode aclMode) {
        this.aclMode = aclMode != null ? aclMode : AclMode.OVERRIDE;
    }

    public Map<String, PermissionGrant> getPermissions() {
        return permissions;
    }

    public void setPermissions(final Map<String, PermissionGrant> permissions) {
        this.permissions = permissions != null ? new LinkedHashMap<>(permissions) : new LinkedHashMap<>();
    }

    public PermissionGrant getPermission(final String action) {
        return permissions.get(action);
    }

    public void setPermission(final String action, final PermissionGrant grant) {
        if (action != null) {
            if (grant != null) {
                permissions.put(action, grant);
            } else {
                permissions.remove(action);
            }
        }
    }

    public Map<String, Object> getAttributes() {
        return attributes;
    }

    public void setAttributes(final Map<String, Object> attributes) {
        this.attributes = attributes != null ? new LinkedHashMap<>(attributes) : new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    public <T> T getAttribute(final String key) {
        return (T) attributes.get(key);
    }

    public void setAttribute(final String key, final Object value) {
        if (key != null) {
            if (value != null) {
                attributes.put(key, value);
            } else {
                attributes.remove(key);
            }
        }
    }

    public Map<String, PermissionGrant> unmodifiablePermissions() {
        return Collections.unmodifiableMap(permissions);
    }

    public Map<String, Object> unmodifiableAttributes() {
        return Collections.unmodifiableMap(attributes);
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SpaceConfig that)) {
            return false;
        }
        return schemaVersion == that.schemaVersion
                && archived == that.archived
                && Objects.equals(key, that.key)
                && Objects.equals(name, that.name)
                && Objects.equals(description, that.description)
                && Objects.equals(defaultPage, that.defaultPage)
                && Objects.equals(defaultLocale, that.defaultLocale)
                && Objects.equals(createdAt, that.createdAt)
                && Objects.equals(updatedAt, that.updatedAt)
                && Objects.equals(createdBy, that.createdBy)
                && aclMode == that.aclMode
                && Objects.equals(permissions, that.permissions)
                && Objects.equals(attributes, that.attributes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                schemaVersion, key, name, description, defaultPage, defaultLocale,
                createdAt, updatedAt, createdBy, archived, aclMode, permissions, attributes
        );
    }

    @Override
    public String toString() {
        return "SpaceConfig{"
                + "schemaVersion=" + schemaVersion
                + ", key='" + key + '\''
                + ", name='" + name + '\''
                + ", defaultPage='" + defaultPage + '\''
                + ", defaultLocale='" + defaultLocale + '\''
                + ", archived=" + archived
                + ", aclMode=" + aclMode
                + '}';
    }

}
