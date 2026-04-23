package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.List;

public final class ApiPackageNode {

    private final String packageName;
    private final List<ApiControllerNode> controllers;

    public ApiPackageNode(String packageName, List<ApiControllerNode> controllers) {
        this.packageName = packageName == null ? "" : packageName;
        this.controllers = controllers == null ? Collections.<ApiControllerNode>emptyList() : Collections.unmodifiableList(controllers);
    }

    public String getPackageName() {
        return packageName;
    }

    public List<ApiControllerNode> getControllers() {
        return controllers;
    }
}
