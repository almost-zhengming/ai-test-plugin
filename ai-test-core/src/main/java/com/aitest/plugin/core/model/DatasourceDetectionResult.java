package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.List;

public final class DatasourceDetectionResult {

    private final List<DatasourceConfig> datasources;
    private final List<String> warnings;

    public DatasourceDetectionResult(List<DatasourceConfig> datasources, List<String> warnings) {
        this.datasources = datasources == null ? Collections.<DatasourceConfig>emptyList() : Collections.unmodifiableList(datasources);
        this.warnings = warnings == null ? Collections.<String>emptyList() : Collections.unmodifiableList(warnings);
    }

    public List<DatasourceConfig> getDatasources() {
        return datasources;
    }

    public List<String> getWarnings() {
        return warnings;
    }
}
