package org.acme.claims.documents;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Configuration of the fake Documents service.
 */
@ConfigMapping(prefix = "acme.documents.fake")
public interface DocumentsFakeConfig {

    /**
     * Classpath location of the documents index JSON file.
     */
    @WithDefault("sample/documents.json")
    String indexResource();
}
