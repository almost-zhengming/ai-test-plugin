package com.aitest.plugin.core.jdbc;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

public final class ReadonlySqlGuard {

    private static final Set<String> BLOCKED_KEYWORDS = new LinkedHashSet<String>(Arrays.asList(
        "insert", "update", "delete", "merge", "alter", "drop", "truncate", "create", "call", "grant", "revoke", "comment"
    ));

    public void validate(String sql) {
        sanitize(sql);
    }

    public String sanitize(String sql) {
        String sanitized = stripSingleTrailingSemicolon(sql);
        String normalized = normalize(sanitized);
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("SQL cannot be empty");
        }
        if (!(normalized.startsWith("select ") || normalized.startsWith("with "))) {
            throw new IllegalArgumentException("Only SELECT and WITH queries are allowed");
        }
        if (normalized.contains(";")) {
            throw new IllegalArgumentException("Multiple SQL statements are not allowed");
        }
        for (String keyword : BLOCKED_KEYWORDS) {
            if (containsKeyword(normalized, keyword)) {
                throw new IllegalArgumentException("Blocked SQL keyword detected: " + keyword);
            }
        }
        return sanitized;
    }

    private String normalize(String sql) {
        if (sql == null) {
            return "";
        }
        return sql.replace('\n', ' ')
            .replace('\r', ' ')
            .replace('\t', ' ')
            .trim()
            .toLowerCase(Locale.ROOT)
            .replaceAll("\\s+", " ");
    }

    private String stripSingleTrailingSemicolon(String sql) {
        if (sql == null) {
            return "";
        }
        String trimmed = sql.trim();
        if (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        return trimmed;
    }

    private boolean containsKeyword(String normalizedSql, String keyword) {
        return normalizedSql.matches(".*\\b" + keyword + "\\b.*");
    }
}
