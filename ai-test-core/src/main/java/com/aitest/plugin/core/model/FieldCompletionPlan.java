package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.List;

public final class FieldCompletionPlan {

    private final List<FieldCompletionSuggestion> suggestions;
    private final List<String> warnings;

    public FieldCompletionPlan(List<FieldCompletionSuggestion> suggestions, List<String> warnings) {
        this.suggestions = suggestions == null ? Collections.<FieldCompletionSuggestion>emptyList() : Collections.unmodifiableList(suggestions);
        this.warnings = warnings == null ? Collections.<String>emptyList() : Collections.unmodifiableList(warnings);
    }

    public List<FieldCompletionSuggestion> getSuggestions() {
        return suggestions;
    }

    public List<String> getWarnings() {
        return warnings;
    }
}
