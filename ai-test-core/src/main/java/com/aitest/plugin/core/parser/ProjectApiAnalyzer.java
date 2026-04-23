package com.aitest.plugin.core.parser;

import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.ApiEndpoint;
import com.aitest.plugin.core.model.DtoDefinition;
import com.aitest.plugin.core.model.DtoField;
import com.aitest.plugin.core.model.EndpointParameter;
import com.aitest.plugin.core.model.ParameterLocation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ProjectApiAnalyzer {

    private final ProjectClassIndex classIndex;
    private final SpringControllerParser controllerParser;
    private final DtoParser dtoParser;

    public ProjectApiAnalyzer(Path projectRoot) throws IOException {
        this.classIndex = ProjectClassIndex.build(projectRoot);
        this.controllerParser = new SpringControllerParser();
        this.dtoParser = new DtoParser();
    }

    public ApiAnalysisResult analyze() throws IOException {
        List<ApiEndpoint> endpoints = new ArrayList<ApiEndpoint>();
        for (Path file : classIndex.getAllJavaFiles()) {
            endpoints.addAll(controllerParser.parse(file));
        }

        Map<String, DtoDefinition> dtoDefinitions = new LinkedHashMap<String, DtoDefinition>();
        Set<String> unresolvedTypes = new LinkedHashSet<String>();
        resolveReferencedDtos(endpoints, dtoDefinitions, unresolvedTypes);

        return new ApiAnalysisResult(endpoints, dtoDefinitions, unresolvedTypes);
    }

    private void resolveReferencedDtos(List<ApiEndpoint> endpoints,
                                       Map<String, DtoDefinition> dtoDefinitions,
                                       Set<String> unresolvedTypes) throws IOException {
        Deque<String> queue = new ArrayDeque<String>();
        Set<String> queued = new LinkedHashSet<String>();

        for (ApiEndpoint endpoint : endpoints) {
            if (endpoint.getRequestBodyType() != null && !endpoint.getRequestBodyType().isEmpty()) {
                enqueueType(queue, queued, endpoint.getRequestBodyType());
            }
            for (EndpointParameter parameter : endpoint.getParameters()) {
                if (parameter.getLocation() == ParameterLocation.MODEL_ATTRIBUTE) {
                    enqueueType(queue, queued, JavaSourceUtils.simpleName(parameter.getJavaType()));
                }
            }
        }

        while (!queue.isEmpty()) {
            String typeName = queue.removeFirst();
            if (dtoDefinitions.containsKey(typeName) || unresolvedTypes.contains(typeName) || JavaSourceUtils.isSimpleType(typeName)) {
                continue;
            }
            Path file = classIndex.findBySimpleName(typeName);
            if (file == null) {
                unresolvedTypes.add(typeName);
                continue;
            }

            DtoDefinition definition = dtoParser.parse(file);
            dtoDefinitions.put(typeName, definition);
            for (DtoField field : definition.getFields()) {
                for (String nestedType : JavaSourceUtils.extractReferencedTypes(field.getJavaType())) {
                    enqueueType(queue, queued, nestedType);
                }
            }
        }
    }

    private void enqueueType(Deque<String> queue, Set<String> queued, String typeName) {
        String simpleName = JavaSourceUtils.simpleName(typeName);
        if (simpleName.isEmpty() || JavaSourceUtils.isSimpleType(simpleName)) {
            return;
        }
        if (queued.add(simpleName)) {
            queue.addLast(simpleName);
        }
    }
}
