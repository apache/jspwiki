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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * for wiki spaces
 *
 * @since 4.0.0
 */
public class PermissionGrant {

    private List<String> roles = new ArrayList<>();
    private List<String> groups = new ArrayList<>();
    private List<String> users = new ArrayList<>();

    public PermissionGrant() {
    }

    public PermissionGrant(final List<String> roles, final List<String> groups, final List<String> users) {
        setRoles(roles);
        setGroups(groups);
        setUsers(users);
    }

    public List<String> getRoles() {
        return roles;
    }

    public void setRoles(final List<String> roles) {
        this.roles = roles != null ? new ArrayList<>(roles) : new ArrayList<>();
    }

    public List<String> getGroups() {
        return groups;
    }

    public void setGroups(final List<String> groups) {
        this.groups = groups != null ? new ArrayList<>(groups) : new ArrayList<>();
    }

    public List<String> getUsers() {
        return users;
    }

    public void setUsers(final List<String> users) {
        this.users = users != null ? new ArrayList<>(users) : new ArrayList<>();
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof PermissionGrant that)) {
            return false;
        }
        return Objects.equals(roles, that.roles) && Objects.equals(groups, that.groups) && Objects.equals(users, that.users);
    }

    @Override
    public int hashCode() {
        return Objects.hash(roles, groups, users);
    }

    @Override
    public String toString() {
        return "PermissionGrant{" + "roles=" + roles + ", groups=" + groups + ", users=" + users + '}';
    }

}
