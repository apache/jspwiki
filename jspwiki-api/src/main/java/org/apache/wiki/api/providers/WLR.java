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
 * Wiki Locator Record. Used to uniquely identify a specific wiki page
 *
 * @since 4.0.0
 */
public class WLR {

    /**
     * i.e. the default space.
     */
    public static final String GLOAL_SPACE = "global";
    
    public WLR copy() {
        WLR r = new WLR(pageName, version);
        r.setSpace(space);
        return r;
    }

    public static WLR fromCacheName(String referredPageName) {
        WLR r = new WLR();
        if (referredPageName.indexOf(":") > 0) {
            r.setSpace(referredPageName.substring(0, referredPageName.indexOf(":")));
            r.setPageName(referredPageName.substring(referredPageName.indexOf(":") + 1));
        } else {
            r.setPageName(referredPageName);
        }
        return r;
    }

    public static WLR of(String name) {
        return new WLR(name);
    }

    @Override
    public String toString() {
        return "WLR{" + "pageName=" + pageName + ", version=" + version + ", space=" + space + '}';
    }

    public WLR() {
    }

    public WLR(String pageName) {
        this.pageName = pageName;
    }

    public WLR(String pageName, int version) {
        this.pageName = pageName;
        this.version = version;
    }
    private String pageName;
    private int version = PageProvider.LATEST_VERSION;
    private String space = GLOAL_SPACE;

    public String getSpace() {
        return space;
    }

    public WLR setSpace(String space) {
        this.space = space;
        return this;
    }

    public String getPageName() {
        return pageName;
    }

    public WLR setPageName(String pageName) {
        this.pageName = pageName;
        return this;
    }

    public int getVersion() {
        return version;
    }

    public WLR setVersion(int version) {
        this.version = version;
        return this;
    }

    public String toCacheName() {
        return this.space + ":" + this.pageName;
    }
}
