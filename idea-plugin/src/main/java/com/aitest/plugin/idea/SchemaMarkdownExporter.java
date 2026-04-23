package com.aitest.plugin.idea;

import com.aitest.plugin.core.model.DatasourceConfig;
import com.aitest.plugin.core.model.ForeignKeyReference;
import com.aitest.plugin.core.model.SchemaColumn;
import com.aitest.plugin.core.model.SchemaSnapshot;
import com.aitest.plugin.core.model.TableSchema;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.LocalFileSystem;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

final class SchemaMarkdownExporter {

    private static final int MAX_TABLES = 100;
    private static final int MAX_COLUMNS_PER_TABLE = 50;

    private SchemaMarkdownExporter() {
    }

    static Path export(Project project,
                       DatasourceConfig datasourceConfig,
                       SchemaSnapshot snapshot,
                       SchemaCacheService.CachedSchema cachedSchema) throws IOException {
        if (project == null || project.getBasePath() == null || snapshot == null) {
            return null;
        }
        Path output = Path.of(project.getBasePath(), ".idea", "aitest", "schema-snapshot.md");
        Files.createDirectories(output.getParent());
        Files.writeString(output, render(datasourceConfig, snapshot, cachedSchema), StandardCharsets.UTF_8);
        LocalFileSystem.getInstance().refreshAndFindFileByNioFile(output);
        return output;
    }

    private static String render(DatasourceConfig datasourceConfig,
                                 SchemaSnapshot snapshot,
                                 SchemaCacheService.CachedSchema cachedSchema) {
        StringBuilder builder = new StringBuilder();
        builder.append("# 数据库结构快照").append('\n').append('\n');
        builder.append("- 生成时间: ").append(Instant.now()).append('\n');
        if (cachedSchema != null && cachedSchema.getCachedAt() != null) {
            builder.append("- 缓存时间: ").append(cachedSchema.getCachedAt()).append('\n');
        }
        if (datasourceConfig != null) {
            appendIfPresent(builder, "- 数据源地址: ", datasourceConfig.getUrl());
            appendIfPresent(builder, "- 数据源用户: ", datasourceConfig.getUsername());
            appendIfPresent(builder, "- Profile: ", datasourceConfig.getProfile());
            appendIfPresent(builder, "- 驱动: ", datasourceConfig.getDriverClassName());
            appendIfPresent(builder, "- 配置来源: ", SchemaCacheService.buildSourceSummary(datasourceConfig));
        }
        appendIfPresent(builder, "- 数据库类型: ", snapshot.getDatabaseType() == null ? "" : snapshot.getDatabaseType().name());
        appendIfPresent(builder, "- Catalog: ", snapshot.getCatalogName());
        appendIfPresent(builder, "- Schema: ", snapshot.getSchemaName());
        builder.append("- 表数量: ").append(snapshot.getTables().size()).append('\n').append('\n');

        List<TableSchema> tables = snapshot.getTables();
        int tableLimit = Math.min(tables.size(), MAX_TABLES);
        if (tables.size() > MAX_TABLES) {
            builder.append("> 仅导出前 ").append(MAX_TABLES).append(" 张表，其余表已省略。").append('\n').append('\n');
        }

        for (int i = 0; i < tableLimit; i++) {
            TableSchema table = tables.get(i);
            builder.append("## ").append(table.getTableName()).append('\n').append('\n');
            appendIfPresent(builder, "- Catalog: ", table.getCatalogName());
            appendIfPresent(builder, "- Schema: ", table.getSchemaName());
            if (!table.getPrimaryKeys().isEmpty()) {
                builder.append("- 主键: ").append(String.join(", ", table.getPrimaryKeys())).append('\n');
            }
            builder.append('\n');
            builder.append("| 列名 | 类型 | 可空 | 自增 |").append('\n');
            builder.append("| --- | --- | --- | --- |").append('\n');

            List<SchemaColumn> columns = table.getColumns();
            int columnLimit = Math.min(columns.size(), MAX_COLUMNS_PER_TABLE);
            for (int j = 0; j < columnLimit; j++) {
                SchemaColumn column = columns.get(j);
                builder.append("| ")
                    .append(escape(column.getName())).append(" | ")
                    .append(escape(column.getDatabaseTypeName())).append(" | ")
                    .append(column.isNullable() ? "是" : "否").append(" | ")
                    .append(column.isAutoIncrement() ? "是" : "否").append(" |")
                    .append('\n');
            }
            if (columns.size() > MAX_COLUMNS_PER_TABLE) {
                builder.append('\n')
                    .append("> 当前表仅导出前 ").append(MAX_COLUMNS_PER_TABLE).append(" 个字段，其余字段已省略。")
                    .append('\n');
            }

            if (!table.getImportedKeys().isEmpty()) {
                builder.append('\n').append("外键").append('\n');
                for (ForeignKeyReference reference : table.getImportedKeys()) {
                    builder.append("- ")
                        .append(reference.getFkColumnName())
                        .append(" -> ")
                        .append(reference.getPkTableName())
                        .append('.')
                        .append(reference.getPkColumnName())
                        .append('\n');
                }
            }
            builder.append('\n');
        }
        return builder.toString();
    }

    private static void appendIfPresent(StringBuilder builder, String label, String value) {
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        builder.append(label).append(value).append('\n');
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("|", "\\|");
    }
}
