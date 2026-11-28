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
package org.apache.wiki.api.providers;

/**
 * Information about a specific <i>space</i> in JSPWIKI. A space is collection
 * of pages that are stored separately from the {@link WLR#GLOAL_SPACE} scoped
 * pages (prior to 4.x this was the default and only choice). With spaces, each
 * project or team can have it's own set of acl rules. This provides logical and
 * physical separation of pages.
 *
 * @since 4.0.0
 */
public class SpaceMetadata {

    private String spaceKey;
    private String name;
    private String description;
    private String homePage;
    private String aclRules;

    public String getSpaceKey() {
        return spaceKey;
    }

    /**
     * the space key must be file name space in order to support
     * the file based storage mechanisms.
     * @param spaceKey 
     */
    public void setSpaceKey(String spaceKey) {
        this.spaceKey = spaceKey;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getHomePage() {
        return homePage;
    }

    public void setHomePage(String homePage) {
        this.homePage = homePage;
    }

    public String getAclRules() {
        return aclRules;
    }

    public void setAclRules(String aclRules) {
        this.aclRules = aclRules;
    }
}
