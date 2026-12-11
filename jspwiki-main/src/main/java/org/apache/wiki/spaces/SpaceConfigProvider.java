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

import org.apache.wiki.api.core.Engine;
import org.apache.wiki.api.exceptions.ProviderException;

import java.util.Collection;
import java.util.List;
import java.util.Properties;
import org.apache.wiki.api.engine.Initializable;
import org.apache.wiki.api.providers.WLR;

/**
 * Wiki Space configuration provider. CRUD (create read update delete)
 * operations for space configurations. This is similar in concept to a Java
 * namespace/package name.
 *
 * @since 4.0.0
 * @see FileSystemSpaceConfigProvider
 * @see WLR
 */
public interface SpaceConfigProvider extends Initializable {

    @Override
    void initialize(Engine engine, Properties props) throws ProviderException;

    Collection<String> getSpaceKeys() throws ProviderException;

    SpaceConfig getSpace(String spaceKey) throws ProviderException;

    List<SpaceConfig> listSpaces(boolean includeArchived) throws ProviderException;

    /**
     * writes the space config to disk after validating it. caller should be
     * prevalidated for permissions against the space. Either a site admin or
     * the owner(s) of the space should be allowed to alter the config for it.
     *
     * @param space
     * @return
     * @throws ProviderException
     */
    SpaceConfig upsertSpace(SpaceConfig space) throws ProviderException;

    /**
     * deletes the space, all wiki pages, attachments and historical change log.
     * There's no undo button for this.
     *
     * @param spaceKey
     * @throws ProviderException
     */
    void deleteSpace(String spaceKey) throws ProviderException;

    boolean spaceExists(String spaceKey) throws ProviderException;

}
