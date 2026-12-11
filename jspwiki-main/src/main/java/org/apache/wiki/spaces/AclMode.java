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

/**
 * Access control list mode for the space
 */
public enum AclMode {
    /**
     * the spaces permissions override all page level ACLs within the space
     */
    OVERRIDE,
    /**
     * Default setting, the global space for jspwiki applies, followed by space
     * level restrictions, followed by page level restrictions
     */
    INHERIT_OR_FALLBACK,
    /**
     * logical AND operation between the space level permissions and page level
     * ACLs (if defined)
     */
    RESTRICT_ONLY

}
