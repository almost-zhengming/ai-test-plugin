package com.aitest.plugin.core.parser;

import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.ApiControllerNode;
import com.aitest.plugin.core.model.ApiEndpoint;
import com.aitest.plugin.core.model.ApiPackageNode;
import com.aitest.plugin.core.model.EndpointTree;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class EndpointTreeBuilder {

    public EndpointTree build(ApiAnalysisResult analysisResult) {
        if (analysisResult == null) {
            return new EndpointTree(Collections.<ApiPackageNode>emptyList());
        }

        Map<String, Map<String, List<ApiEndpoint>>> grouped = new LinkedHashMap<String, Map<String, List<ApiEndpoint>>>();
        for (ApiEndpoint endpoint : analysisResult.getEndpoints()) {
            String packageName = emptyToDefault(endpoint.getPackageName(), "<default>");
            String controllerName = emptyToDefault(endpoint.getControllerClass(), "<unknown>");

            Map<String, List<ApiEndpoint>> controllers = grouped.get(packageName);
            if (controllers == null) {
                controllers = new LinkedHashMap<String, List<ApiEndpoint>>();
                grouped.put(packageName, controllers);
            }

            List<ApiEndpoint> endpoints = controllers.get(controllerName);
            if (endpoints == null) {
                endpoints = new ArrayList<ApiEndpoint>();
                controllers.put(controllerName, endpoints);
            }
            endpoints.add(endpoint);
        }

        List<ApiPackageNode> packages = new ArrayList<ApiPackageNode>();
        List<String> packageNames = new ArrayList<String>(grouped.keySet());
        Collections.sort(packageNames);
        for (String packageName : packageNames) {
            Map<String, List<ApiEndpoint>> controllers = grouped.get(packageName);
            List<ApiControllerNode> controllerNodes = new ArrayList<ApiControllerNode>();
            List<String> controllerNames = new ArrayList<String>(controllers.keySet());
            Collections.sort(controllerNames);
            for (String controllerName : controllerNames) {
                List<ApiEndpoint> endpoints = new ArrayList<ApiEndpoint>(controllers.get(controllerName));
                Collections.sort(endpoints, new Comparator<ApiEndpoint>() {
                    @Override
                    public int compare(ApiEndpoint left, ApiEndpoint right) {
                        int pathCompare = left.getPath().compareTo(right.getPath());
                        if (pathCompare != 0) {
                            return pathCompare;
                        }
                        return left.getMethodName().compareTo(right.getMethodName());
                    }
                });
                controllerNodes.add(new ApiControllerNode(packageName, controllerName, controllerName, endpoints));
            }
            packages.add(new ApiPackageNode(packageName, controllerNodes));
        }
        return new EndpointTree(packages);
    }

    private String emptyToDefault(String value, String defaultValue) {
        return value == null || value.trim().isEmpty() ? defaultValue : value.trim();
    }
}
