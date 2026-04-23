package com.aitest.plugin.idea;

import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.DatasourceDetectionResult;
import com.aitest.plugin.core.model.DatasourceConfig;
import com.aitest.plugin.core.model.EndpointTree;
import com.aitest.plugin.core.model.SchemaReadResult;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

final class IdeaProjectAnalysis {

    private final ApiAnalysisResult apiAnalysisResult;
    private final EndpointTree endpointTree;
    private final DatasourceDetectionResult datasourceResult;
    private final DatasourceConfig resolvedDatasourceConfig;
    private final SchemaReadResult schemaReadResult;
    private final IdeaServiceConfig serviceConfig;
    private final Set<String> applicationModuleNames;

    IdeaProjectAnalysis(ApiAnalysisResult apiAnalysisResult,
                        EndpointTree endpointTree,
                        DatasourceDetectionResult datasourceResult,
                        DatasourceConfig resolvedDatasourceConfig,
                        SchemaReadResult schemaReadResult,
                        IdeaServiceConfig serviceConfig,
                        Set<String> applicationModuleNames) {
        this.apiAnalysisResult = apiAnalysisResult;
        this.endpointTree = endpointTree;
        this.datasourceResult = datasourceResult;
        this.resolvedDatasourceConfig = resolvedDatasourceConfig;
        this.schemaReadResult = schemaReadResult;
        this.serviceConfig = serviceConfig;
        this.applicationModuleNames = applicationModuleNames == null
            ? Collections.<String>emptySet()
            : Collections.unmodifiableSet(new LinkedHashSet<String>(applicationModuleNames));
    }

    ApiAnalysisResult getApiAnalysisResult() {
        return apiAnalysisResult;
    }

    EndpointTree getEndpointTree() {
        return endpointTree;
    }

    DatasourceDetectionResult getDatasourceResult() {
        return datasourceResult;
    }

    DatasourceConfig getResolvedDatasourceConfig() {
        return resolvedDatasourceConfig;
    }

    SchemaReadResult getSchemaReadResult() {
        return schemaReadResult;
    }

    IdeaServiceConfig getServiceConfig() {
        return serviceConfig;
    }

    Set<String> getApplicationModuleNames() {
        return applicationModuleNames;
    }
}
