package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.List;

public final class SchemaReadResult {

    private final SchemaSnapshot snapshot;
    private final List<String> warnings;

    public SchemaReadResult(SchemaSnapshot snapshot, List<String> warnings) {
        this.snapshot = snapshot;
        this.warnings = warnings == null ? Collections.<String>emptyList() : Collections.unmodifiableList(warnings);
    }

    public SchemaSnapshot getSnapshot() {
        return snapshot;
    }

    public List<String> getWarnings() {
        return warnings;
    }
}
