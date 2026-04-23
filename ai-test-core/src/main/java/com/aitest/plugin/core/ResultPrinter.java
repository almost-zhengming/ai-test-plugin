package com.aitest.plugin.core;

import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.ApiEndpoint;
import com.aitest.plugin.core.model.DatasourceConfig;
import com.aitest.plugin.core.model.DatasourceDetectionResult;
import com.aitest.plugin.core.model.DtoDefinition;
import com.aitest.plugin.core.model.DtoField;
import com.aitest.plugin.core.model.EndpointParameter;
import com.aitest.plugin.core.model.FieldCompletionPlan;
import com.aitest.plugin.core.model.FieldCompletionSuggestion;
import com.aitest.plugin.core.model.ForeignKeyReference;
import com.aitest.plugin.core.model.SchemaColumn;
import com.aitest.plugin.core.model.SchemaReadResult;
import com.aitest.plugin.core.model.SchemaSnapshot;
import com.aitest.plugin.core.model.TableSchema;

import java.util.Map;

final class ResultPrinter {

    private ResultPrinter() {
    }

    static String format(ApiAnalysisResult result) {
        StringBuilder builder = new StringBuilder();
        builder.append("接口").append('\n');
        for (ApiEndpoint endpoint : result.getEndpoints()) {
            builder.append("- ")
                .append(endpoint.getHttpMethod())
                .append(' ')
                .append(endpoint.getPath())
                .append(" -> ")
                .append(endpoint.getControllerClass())
                .append('#')
                .append(endpoint.getMethodName())
                .append('\n');
            if (endpoint.getRequestBodyType() != null) {
                builder.append("  请求体: ").append(endpoint.getRequestBodyType()).append('\n');
            }
            for (EndpointParameter parameter : endpoint.getParameters()) {
                builder.append("  参数: ")
                    .append(format(parameter.getLocation()))
                    .append(' ')
                    .append(parameter.getJavaType())
                    .append(' ')
                    .append(parameter.getName())
                    .append(" 必填=")
                    .append(booleanText(parameter.isRequired()))
                    .append('\n');
            }
        }

        builder.append('\n').append("DTO").append('\n');
        for (Map.Entry<String, DtoDefinition> entry : result.getDtoDefinitions().entrySet()) {
            DtoDefinition definition = entry.getValue();
            builder.append("- ").append(definition.getClassName()).append('\n');
            for (DtoField field : definition.getFields()) {
                builder.append("  字段: ")
                    .append(field.getJavaType())
                    .append(' ')
                    .append(field.getName())
                    .append(" 必填=")
                    .append(booleanText(field.isRequired()))
                    .append(" 约束=")
                    .append(field.getConstraints())
                    .append('\n');
            }
        }

        if (!result.getUnresolvedTypes().isEmpty()) {
            builder.append('\n').append("未解析类型").append('\n');
            for (String unresolvedType : result.getUnresolvedTypes()) {
                builder.append("- ").append(unresolvedType).append('\n');
            }
        }
        return builder.toString();
    }

    static String format(DatasourceDetectionResult result) {
        StringBuilder builder = new StringBuilder();
        builder.append("数据源").append('\n');
        for (DatasourceConfig datasource : result.getDatasources()) {
            builder.append("- 环境=")
                .append(datasource.getProfile())
                .append(" 文件=")
                .append(datasource.getSourceFile())
                .append(" 完整=")
                .append(booleanText(datasource.isComplete()))
                .append(" 占位符=")
                .append(booleanText(datasource.isUsesPlaceholders()))
                .append('\n');
            builder.append("  地址: ").append(datasource.getUrl()).append('\n');
            builder.append("  用户名: ").append(datasource.getUsername()).append('\n');
            builder.append("  密码: ").append(mask(datasource.getPassword())).append('\n');
            builder.append("  驱动: ").append(datasource.getDriverClassName()).append('\n');
        }
        if (!result.getWarnings().isEmpty()) {
            builder.append('\n').append("数据源警告").append('\n');
            for (String warning : result.getWarnings()) {
                builder.append("- ").append(warning).append('\n');
            }
        }
        return builder.toString();
    }

    static String format(SchemaReadResult result) {
        StringBuilder builder = new StringBuilder();
        builder.append("数据库结构").append('\n');
        SchemaSnapshot snapshot = result.getSnapshot();
        if (snapshot == null) {
            builder.append("- 不可用").append('\n');
        } else {
            builder.append("- 数据库类型=").append(snapshot.getDatabaseType())
                .append(" catalog=").append(snapshot.getCatalogName())
                .append(" schema=").append(snapshot.getSchemaName())
                .append('\n');
            for (TableSchema table : snapshot.getTables()) {
                builder.append("  表: ").append(table.getTableName()).append('\n');
                for (SchemaColumn column : table.getColumns()) {
                    builder.append("    列: ")
                        .append(column.getName())
                        .append(" 类型=")
                        .append(column.getDatabaseTypeName())
                        .append(" 可空=")
                        .append(booleanText(column.isNullable()))
                        .append(" 自增=")
                        .append(booleanText(column.isAutoIncrement()))
                        .append('\n');
                }
                builder.append("    主键=").append(table.getPrimaryKeys()).append('\n');
                for (ForeignKeyReference importedKey : table.getImportedKeys()) {
                    builder.append("    外键: ")
                        .append(importedKey.getFkColumnName())
                        .append(" -> ")
                        .append(importedKey.getPkTableName())
                        .append('.')
                        .append(importedKey.getPkColumnName())
                        .append('\n');
                }
            }
        }
        if (!result.getWarnings().isEmpty()) {
            builder.append('\n').append("数据库结构警告").append('\n');
            for (String warning : result.getWarnings()) {
                builder.append("- ").append(warning).append('\n');
            }
        }
        return builder.toString();
    }

    static String format(FieldCompletionPlan result) {
        StringBuilder builder = new StringBuilder();
        builder.append("字段补全建议").append('\n');
        for (FieldCompletionSuggestion suggestion : result.getSuggestions()) {
            builder.append("- ")
                .append(suggestion.getDtoClassName())
                .append('.')
                .append(suggestion.getFieldName())
                .append(" 类型=")
                .append(suggestion.getJavaType())
                .append(" 补全类型=")
                .append(format(suggestion.getKind()))
                .append(" 表=")
                .append(suggestion.getTargetTableName())
                .append(" 键列=")
                .append(suggestion.getKeyColumnName())
                .append(" 展示列=")
                .append(isEmpty(suggestion.getDisplayColumnName()) ? "<未知>" : suggestion.getDisplayColumnName())
                .append(" 置信度=")
                .append(suggestion.getConfidenceScore())
                .append('\n');
            for (String reason : suggestion.getReasons()) {
                builder.append("  原因: ").append(reason).append('\n');
            }
        }
        if (!result.getWarnings().isEmpty()) {
            builder.append('\n').append("字段补全警告").append('\n');
            for (String warning : result.getWarnings()) {
                builder.append("- ").append(warning).append('\n');
            }
        }
        return builder.toString();
    }

    private static String mask(String value) {
        if (value == null || value.isEmpty()) {
            return "<空>";
        }
        return "******";
    }

    private static boolean isEmpty(String value) {
        return value == null || value.isEmpty();
    }

    private static String booleanText(boolean value) {
        return value ? "是" : "否";
    }

    private static String format(com.aitest.plugin.core.model.ParameterLocation location) {
        if (location == null) {
            return "未知";
        }
        switch (location) {
            case BODY:
                return "请求体";
            case QUERY:
                return "查询参数";
            case PATH:
                return "路径参数";
            case HEADER:
                return "请求头";
            case MODEL_ATTRIBUTE:
                return "模型属性";
            default:
                return "未知";
        }
    }

    private static String format(com.aitest.plugin.core.model.FieldCompletionKind kind) {
        if (kind == null) {
            return "未知";
        }
        switch (kind) {
            case RELATION_ID:
                return "关联 ID";
            case RELATION_ID_LIST:
                return "关联 ID 列表";
            case DICTIONARY_VALUE:
                return "字典值";
            default:
                return "未知";
        }
    }
}
