package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ApiAnalysisResult {

    private final List<ApiEndpoint> endpoints;
    private final Map<String, DtoDefinition> dtoDefinitions;
    private final Set<String> unresolvedTypes;

    public ApiAnalysisResult(List<ApiEndpoint> endpoints,
                             Map<String, DtoDefinition> dtoDefinitions,
                             Set<String> unresolvedTypes) {
        this.endpoints = endpoints == null ? Collections.<ApiEndpoint>emptyList() : Collections.unmodifiableList(endpoints);
        this.dtoDefinitions = dtoDefinitions == null ? Collections.<String, DtoDefinition>emptyMap() : Collections.unmodifiableMap(dtoDefinitions);
        this.unresolvedTypes = unresolvedTypes == null ? Collections.<String>emptySet() : Collections.unmodifiableSet(unresolvedTypes);
    }

    public List<ApiEndpoint> getEndpoints() {
        return endpoints;
    }

    public Map<String, DtoDefinition> getDtoDefinitions() {
        return dtoDefinitions;
    }

    public Set<String> getUnresolvedTypes() {
        return unresolvedTypes;
    }
}
