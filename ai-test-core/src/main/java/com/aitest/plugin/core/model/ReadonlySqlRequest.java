package com.aitest.plugin.core.model;

public final class ReadonlySqlRequest {

    private final String sql;
    private final int maxRows;

    public ReadonlySqlRequest(String sql, int maxRows) {
        this.sql = sql == null ? "" : sql.trim();
        this.maxRows = maxRows;
    }

    public String getSql() {
        return sql;
    }

    public int getMaxRows() {
        return maxRows;
    }
}
