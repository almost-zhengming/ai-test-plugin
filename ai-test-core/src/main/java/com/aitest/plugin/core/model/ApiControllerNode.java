package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.List;

public final class ApiControllerNode {

    private final String packageName;
    private final String controllerClass;
    private final String displayName;
    private final List<ApiEndpoint> endpoints;

    public ApiControllerNode(String packageName,
                             String controllerClass,
                             String displayName,
                             List<ApiEndpoint> endpoints) {
        this.packageName = packageName == null ? "" : packageName;
        this.controllerClass = controllerClass == null ? "" : controllerClass;
        this.displayName = displayName == null ? "" : displayName;
        this.endpoints = endpoints == null ? Collections.<ApiEndpoint>emptyList() : Collections.unmodifiableList(endpoints);
    }

    public String getPackageName() {
        return packageName;
    }

    public String getControllerClass() {
        return controllerClass;
    }

    public String getDisplayName() {
        return displayName;
    }

    public List<ApiEndpoint> getEndpoints() {
        return endpoints;
    }
}
