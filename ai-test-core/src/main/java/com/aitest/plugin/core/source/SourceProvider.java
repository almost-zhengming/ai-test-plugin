package com.aitest.plugin.core.source;

import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.ApiEndpoint;

import java.io.IOException;
import java.util.Map;

public interface SourceProvider {

    String readEndpointMethod(ApiEndpoint endpoint) throws IOException;

    String readClass(String className) throws IOException;

    String readClassBySimpleName(String className) throws IOException;

    String readMethod(String className, String methodName) throws IOException;

    String readClassStructure(String className) throws IOException;

    String readDto(String className, ApiAnalysisResult analysisResult, int maxDepth) throws IOException;

    String readConfig(String fileNameFilter) throws IOException;

    String readMapperXml(String className) throws IOException;

    String readCallChain(String className, String methodName, int maxDepth) throws IOException;

    Map<String, String> readEndpointContext(ApiEndpoint endpoint,
                                            ApiAnalysisResult analysisResult,
                                            int maxRelatedClasses,
                                            int maxDepth) throws IOException;
}
