package com.aitest.plugin.idea;

import com.aitest.plugin.core.jdbc.JdbcJsonCodec;
import com.aitest.plugin.core.model.DatasourceConfig;
import com.aitest.plugin.core.model.SchemaReadResult;
import com.aitest.plugin.core.model.SchemaSnapshot;
import com.aitest.plugin.core.util.Jsons;
import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import com.intellij.openapi.project.Project;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

@Service(Service.Level.PROJECT)
@State(name = "AiTestSchemaCache", storages = @Storage("aitest/schema-cache.xml"))
public final class SchemaCacheService implements PersistentStateComponent<SchemaCacheService.State> {

    private State state = new State();

    public static SchemaCacheService getInstance(Project project) {
        return project.getService(SchemaCacheService.class);
    }

    @Override
    public State getState() {
        return state;
    }

    @Override
    public void loadState(State state) {
        this.state = state == null ? new State() : state;
    }

    CachedSchema find(DatasourceConfig datasourceConfig) {
        if (datasourceConfig == null || !datasourceConfig.isComplete()) {
            return null;
        }
        String cacheKey = buildCacheKey(datasourceConfig);
        for (EntryState entry : safeEntries()) {
            if (!cacheKey.equals(entry.key) || isBlank(entry.snapshotJson)) {
                continue;
            }
            try {
                SchemaReadResult result = JdbcJsonCodec.schemaReadResultFromJson(Jsons.parse(entry.snapshotJson));
                if (result.getSnapshot() == null) {
                    continue;
                }
                Instant cachedAt = parseInstant(entry.cachedAt);
                return new CachedSchema(
                    entry.key,
                    result.getSnapshot(),
                    cachedAt,
                    entry.resolvedProfile,
                    entry.resolvedSchema,
                    entry.resolvedDriver,
                    entry.sourceFileSummary,
                    entry.tableCount
                );
            } catch (RuntimeException ignore) {
                continue;
            }
        }
        return null;
    }

    void save(DatasourceConfig datasourceConfig, SchemaSnapshot snapshot) {
        if (datasourceConfig == null || snapshot == null) {
            return;
        }
        String cacheKey = buildCacheKey(datasourceConfig);
        EntryState replacement = new EntryState();
        replacement.key = cacheKey;
        replacement.jdbcUrl = safe(datasourceConfig.getUrl());
        replacement.username = safe(datasourceConfig.getUsername());
        replacement.resolvedProfile = safe(datasourceConfig.getProfile());
        replacement.resolvedSchema = safe(resolveSchemaName(datasourceConfig, snapshot));
        replacement.resolvedDriver = safe(datasourceConfig.getDriverClassName());
        replacement.sourceFileSummary = buildSourceSummary(datasourceConfig);
        replacement.cachedAt = Instant.now().toString();
        replacement.tableCount = snapshot.getTables().size();
        replacement.snapshotJson = Jsons.stringify(JdbcJsonCodec.toJsonMap(new SchemaReadResult(snapshot, Collections.<String>emptyList())));

        List<EntryState> entries = safeEntries();
        boolean replaced = false;
        for (int i = 0; i < entries.size(); i++) {
            if (cacheKey.equals(entries.get(i).key)) {
                entries.set(i, replacement);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            entries.add(replacement);
        }
    }

    void removeInvalidEntry(DatasourceConfig datasourceConfig) {
        if (datasourceConfig == null || !datasourceConfig.isComplete()) {
            return;
        }
        String cacheKey = buildCacheKey(datasourceConfig);
        Iterator<EntryState> iterator = safeEntries().iterator();
        while (iterator.hasNext()) {
            if (cacheKey.equals(iterator.next().key)) {
                iterator.remove();
            }
        }
    }

    void clearAll() {
        safeEntries().clear();
    }

    private List<EntryState> safeEntries() {
        if (state.entries == null) {
            state.entries = new ArrayList<EntryState>();
        }
        return state.entries;
    }

    static boolean isExpired(CachedSchema cachedSchema, int ttlDays) {
        if (cachedSchema == null || cachedSchema.getCachedAt() == null) {
            return false;
        }
        int effectiveTtlDays = ttlDays <= 0 ? 7 : ttlDays;
        return cachedSchema.getCachedAt().plus(Duration.ofDays(effectiveTtlDays)).isBefore(Instant.now());
    }

    static String buildSourceSummary(DatasourceConfig datasourceConfig) {
        if (datasourceConfig == null) {
            return "";
        }
        String sourceFile = safe(datasourceConfig.getSourceFile());
        String profile = safe(datasourceConfig.getProfile());
        if (sourceFile.isEmpty()) {
            return profile.isEmpty() ? "" : ("profile=" + profile);
        }
        if (profile.isEmpty()) {
            return sourceFile;
        }
        return sourceFile + " (profile=" + profile + ")";
    }

    static String buildCacheKey(DatasourceConfig datasourceConfig) {
        String raw = safe(datasourceConfig == null ? null : datasourceConfig.getUrl())
            + "|"
            + safe(datasourceConfig == null ? null : datasourceConfig.getUsername())
            + "|"
            + safe(extractSchemaFromUrl(datasourceConfig == null ? null : datasourceConfig.getUrl()))
            + "|"
            + safe(datasourceConfig == null ? null : datasourceConfig.getDriverClassName());
        return md5(raw);
    }

    static String extractSchemaFromUrl(String url) {
        if (isBlank(url)) {
            return "";
        }
        int queryIndex = url.indexOf('?');
        if (queryIndex < 0 || queryIndex == url.length() - 1) {
            return "";
        }
        String query = url.substring(queryIndex + 1);
        String[] parts = query.split("&");
        for (String part : parts) {
            int equalsIndex = part.indexOf('=');
            if (equalsIndex <= 0) {
                continue;
            }
            String key = part.substring(0, equalsIndex);
            if ("currentSchema".equalsIgnoreCase(key) || "schema".equalsIgnoreCase(key)) {
                return part.substring(equalsIndex + 1);
            }
        }
        return "";
    }

    private static String resolveSchemaName(DatasourceConfig datasourceConfig, SchemaSnapshot snapshot) {
        String snapshotSchema = snapshot.getSchemaName();
        if (!isBlank(snapshotSchema)) {
            return snapshotSchema;
        }
        String urlSchema = extractSchemaFromUrl(datasourceConfig.getUrl());
        if (!isBlank(urlSchema)) {
            return urlSchema;
        }
        return snapshot.getCatalogName();
    }

    private static Instant parseInstant(String value) {
        if (isBlank(value)) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ignore) {
            return null;
        }
    }

    private static String md5(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte b : bytes) {
                String hex = Integer.toHexString(b & 0xff);
                if (hex.length() == 1) {
                    builder.append('0');
                }
                builder.append(hex);
            }
            return builder.toString();
        } catch (Exception exception) {
            return Integer.toHexString(text.hashCode());
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    public static final class State {
        public List<EntryState> entries = new ArrayList<EntryState>();
    }

    public static final class EntryState {
        public String key = "";
        public String jdbcUrl = "";
        public String username = "";
        public String resolvedProfile = "";
        public String resolvedSchema = "";
        public String resolvedDriver = "";
        public String sourceFileSummary = "";
        public String cachedAt = "";
        public int tableCount;
        public String snapshotJson = "";
    }

    static final class CachedSchema {
        private final String cacheKey;
        private final SchemaSnapshot snapshot;
        private final Instant cachedAt;
        private final String resolvedProfile;
        private final String resolvedSchema;
        private final String resolvedDriver;
        private final String sourceFileSummary;
        private final int tableCount;

        CachedSchema(String cacheKey,
                     SchemaSnapshot snapshot,
                     Instant cachedAt,
                     String resolvedProfile,
                     String resolvedSchema,
                     String resolvedDriver,
                     String sourceFileSummary,
                     int tableCount) {
            this.cacheKey = cacheKey;
            this.snapshot = snapshot;
            this.cachedAt = cachedAt;
            this.resolvedProfile = resolvedProfile;
            this.resolvedSchema = resolvedSchema;
            this.resolvedDriver = resolvedDriver;
            this.sourceFileSummary = sourceFileSummary;
            this.tableCount = tableCount;
        }

        String getCacheKey() {
            return cacheKey;
        }

        SchemaSnapshot getSnapshot() {
            return snapshot;
        }

        Instant getCachedAt() {
            return cachedAt;
        }

        String getResolvedProfile() {
            return resolvedProfile;
        }

        String getResolvedSchema() {
            return resolvedSchema;
        }

        String getResolvedDriver() {
            return resolvedDriver;
        }

        String getSourceFileSummary() {
            return sourceFileSummary;
        }

        int getTableCount() {
            return tableCount;
        }
    }
}
