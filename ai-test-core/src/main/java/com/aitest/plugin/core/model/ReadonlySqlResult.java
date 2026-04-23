package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class ReadonlySqlResult {

    private final String sql;
    private final List<String> columns;
    private final List<Map<String, Object>> rows;
    private final boolean truncated;

    public ReadonlySqlResult(String sql,
                             List<String> columns,
                             List<Map<String, Object>> rows,
                             boolean truncated) {
        this.sql = sql == null ? "" : sql.trim();
        this.columns = columns == null ? Collections.<String>emptyList() : Collections.unmodifiableList(columns);
        this.rows = rows == null ? Collections.<Map<String, Object>>emptyList() : Collections.unmodifiableList(rows);
        this.truncated = truncated;
    }

    public String getSql() {
        return sql;
    }

    public List<String> getColumns() {
        return columns;
    }

    public List<Map<String, Object>> getRows() {
        return rows;
    }

    public boolean isTruncated() {
        return truncated;
    }
}
