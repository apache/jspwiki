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

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Properties;
import org.apache.commons.io.FileUtils;
import org.apache.wiki.api.core.Engine;
import org.apache.wiki.api.exceptions.ProviderException;
import org.apache.wiki.providers.AbstractFileProvider;
import org.apache.wiki.providers.VersioningFileProvider;
import tools.jackson.databind.ObjectMapper;

/**
 *
 * @since 4.0.0
 */
public class FileSystemSpaceConfigProvider implements SpaceConfigProvider {

    public static final String PROP_SPACES_DIR = "jspwiki.spaces.dir";
    protected Engine engine;
    protected File storageDir;
    protected static final ObjectMapper mapper = new ObjectMapper();

    @Override
    public void initialize(Engine engine, Properties props) throws ProviderException {
        storageDir = new File(props.getProperty(PROP_SPACES_DIR), props.getProperty(AbstractFileProvider.PROP_PAGEDIR) + "/spaces");

        if (!storageDir.exists()) {
            if (!storageDir.mkdirs()) {
                throw new ProviderException(storageDir.getAbsolutePath() + " does not exist and i can't mkdirs. Storage of space configurations is not possible");
            }
        }
        if (!storageDir.isDirectory()) {
            throw new ProviderException(storageDir.getAbsolutePath() + " is not a directory. Storage of space configurations is not possible");

        }
        this.engine = engine;
    }

    @Override
    public Collection<String> getSpaceKeys() throws ProviderException {
        List<String> keys = new ArrayList<>();

        File[] files = storageDir.listFiles();
        for (File f : files) {
            if (!f.isDirectory() && f.getName().endsWith(".json")) {
                keys.add(f.getName().replace(".json", ""));
            }
        }
        return keys;
    }

    @Override
    public SpaceConfig getSpace(String spaceKey) throws ProviderException {
        Collection<String> keys = getSpaceKeys();
        if (keys.contains(spaceKey)) {
            File target = new File(storageDir, spaceKey + ".json");
            SpaceConfig cfg = mapper.readValue(target, SpaceConfig.class);
            return cfg;
        }
        throw new ProviderException(spaceKey + " is not known");
    }

    @Override
    public List<SpaceConfig> listSpaces(SpaceQuery query) throws ProviderException {
        List<SpaceConfig> spaces = new ArrayList<>();
        Collection<String> keys = getSpaceKeys();
        int offset = query.getOffset();
        for (String key : keys) {
            File target = new File(storageDir, key + ".json");
            SpaceConfig cfg = mapper.readValue(target, SpaceConfig.class);

            boolean keep = false;
            if (query.isIncludeArchived() && cfg.isArchived()) {
                keep = true;
            } else if (query.isIncludeArchived() && !cfg.isArchived()) {
                //do nothing
            } else if (!query.isIncludeArchived() && cfg.isArchived()) {
                //do nothing
            } else {
                //!includeArchived and !cfg.isArchived
                keep = true;
            }
            if (query.getKeyword() != null) {
                boolean match = false;
                if (cfg.getKey().equalsIgnoreCase(query.getKeyword())) {
                    match = true;
                }
                if (cfg.getName().toLowerCase().contains(query.getKeyword().toLowerCase())) {
                    match = true;
                }
                if (cfg.getDescription().toLowerCase().contains(query.getKeyword().toLowerCase())) {
                    match = true;
                }
                if (match) {
                    keep = keep && true;
                } else {
                    keep = false;
                }
            }
            if (keep) {
                if (offset > 0) {
                    offset--;
                } else {
                    spaces.add(cfg);
                }
            }
            if (spaces.size() == query.getLimit()) {
                break;
            }
        }
        return spaces;
    }

    @Override
    public SpaceConfig upsertSpace(SpaceConfig space) throws ProviderException {
        if (spaceExists(space.getKey())) {
            SpaceConfig existing = getSpace(space.getKey());
            space.setCreatedAt(existing.getCreatedAt());
            space.setCreatedBy(existing.getCreatedBy());
        }

        space.setUpdatedAt(Instant.now());
        File target = new File(storageDir, space.getKey() + ".json");
        mapper.writeValue(target, space);
        return space;
    }

    @Override
    public void deleteSpace(String spaceKey) throws ProviderException {
        File target = new File(storageDir, spaceKey + ".json");
        if (target.exists()) {
            try {
                FileUtils.deleteDirectory(target);
            } catch (IOException ex) {
                throw new ProviderException("failed to delete space", ex);
            }
        } else {
            throw new ProviderException("space not found");
        }
    }

    @Override
    public boolean spaceExists(String spaceKey) throws ProviderException {
        Collection<String> keys = getSpaceKeys();
        return (keys.contains(spaceKey));
    }

}
