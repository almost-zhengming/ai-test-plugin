package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.List;

public final class EndpointTree {

    private final List<ApiPackageNode> packages;

    public EndpointTree(List<ApiPackageNode> packages) {
        this.packages = packages == null ? Collections.<ApiPackageNode>emptyList() : Collections.unmodifiableList(packages);
    }

    public List<ApiPackageNode> getPackages() {
        return packages;
    }
}
