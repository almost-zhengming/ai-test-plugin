package com.aitest.plugin.idea;

enum IdeaAnalysisMode {
    AUTO_PROJECT_DATASOURCE("自动使用项目数据源"),
    CUSTOM_JDBC("自定义 JDBC");

    private final String displayName;

    IdeaAnalysisMode(String displayName) {
        this.displayName = displayName;
    }

    @Override
    public String toString() {
        return displayName;
    }
}
