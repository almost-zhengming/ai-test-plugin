package com.aitest.plugin.core.parser;

import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.DtoDefinition;
import com.aitest.plugin.core.model.DtoField;
import com.aitest.plugin.core.model.FieldCompletionKind;
import com.aitest.plugin.core.model.FieldCompletionPlan;
import com.aitest.plugin.core.model.FieldCompletionSuggestion;
import com.aitest.plugin.core.model.ForeignKeyReference;
import com.aitest.plugin.core.model.SchemaColumn;
import com.aitest.plugin.core.model.SchemaSnapshot;
import com.aitest.plugin.core.model.TableSchema;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class FieldCompletionPlanner {

    private static final List<String> DICTIONARY_FIELD_KEYWORDS = Arrays.asList(
        "gender", "sex", "status", "type", "category", "level", "flag", "source", "mode"
    );

    private static final List<String> DISPLAY_COLUMN_CANDIDATES = Arrays.asList(
        "name", "label", "title", "text", "value", "code", "username", "user_name", "nick_name", "display_name"
    );

    private static final List<String> DICTIONARY_KEY_COLUMN_CANDIDATES = Arrays.asList(
        "dict_value", "item_value", "enum_value", "value", "code", "item_code", "dict_code", "type_code"
    );

    private static final List<String> DICTIONARY_LABEL_COLUMN_CANDIDATES = Arrays.asList(
        "dict_label", "item_label", "label", "item_name", "name", "title", "text"
    );

    public FieldCompletionPlan plan(ApiAnalysisResult analysisResult, SchemaSnapshot schemaSnapshot) {
        List<String> warnings = new ArrayList<String>();
        if (analysisResult == null) {
            warnings.add("API analysis result is missing");
            return new FieldCompletionPlan(null, warnings);
        }
        if (schemaSnapshot == null) {
            warnings.add("Schema snapshot is missing");
            return new FieldCompletionPlan(null, warnings);
        }

        List<FieldCompletionSuggestion> suggestions = new ArrayList<FieldCompletionSuggestion>();
        for (DtoDefinition definition : analysisResult.getDtoDefinitions().values()) {
            for (DtoField field : definition.getFields()) {
                FieldCompletionSuggestion suggestion = suggest(definition.getClassName(), field, schemaSnapshot);
                if (suggestion != null) {
                    suggestions.add(suggestion);
                }
            }
        }

        if (suggestions.isEmpty()) {
            warnings.add("No field completion suggestions matched the current DTOs and schema");
        }
        return new FieldCompletionPlan(suggestions, warnings);
    }

    private FieldCompletionSuggestion suggest(String dtoClassName, DtoField field, SchemaSnapshot schemaSnapshot) {
        TableMatch relationMatch = findRelationMatch(field, schemaSnapshot);
        if (relationMatch != null) {
            return new FieldCompletionSuggestion(
                dtoClassName,
                field.getName(),
                field.getJavaType(),
                isCollectionType(field.getJavaType()) ? FieldCompletionKind.RELATION_ID_LIST : FieldCompletionKind.RELATION_ID,
                relationMatch.table.getTableName(),
                relationMatch.keyColumnName,
                relationMatch.displayColumnName,
                relationMatch.score,
                relationMatch.reasons
            );
        }

        TableMatch dictionaryMatch = findDictionaryMatch(field, schemaSnapshot);
        if (dictionaryMatch != null) {
            return new FieldCompletionSuggestion(
                dtoClassName,
                field.getName(),
                field.getJavaType(),
                FieldCompletionKind.DICTIONARY_VALUE,
                dictionaryMatch.table.getTableName(),
                dictionaryMatch.keyColumnName,
                dictionaryMatch.displayColumnName,
                dictionaryMatch.score,
                dictionaryMatch.reasons
            );
        }
        return null;
    }

    private TableMatch findRelationMatch(DtoField field, SchemaSnapshot schemaSnapshot) {
        if (!isRelationField(field.getName()) || !isScalarOrScalarCollection(field.getJavaType())) {
            return null;
        }

        String fieldName = field.getName();
        String relationStem = singularize(stripIdSuffix(fieldName));
        Set<String> normalizedFkNames = new LinkedHashSet<String>();
        normalizedFkNames.add(normalize(fieldName));
        normalizedFkNames.add(normalize(relationStem + "Id"));

        TableMatch bestMatch = null;
        for (TableSchema table : schemaSnapshot.getTables()) {
            List<String> reasons = new ArrayList<String>();
            int score = 0;
            String keyColumnName = preferredPrimaryKey(table);

            ForeignKeyReference foreignKeyReference = findMatchingImportedKey(schemaSnapshot, normalizedFkNames, table.getTableName());
            if (foreignKeyReference != null) {
                score += 120;
                keyColumnName = foreignKeyReference.getPkColumnName();
                reasons.add("matched imported key " + foreignKeyReference.getFkColumnName() + " -> " + foreignKeyReference.getPkTableName());
            }

            if (matchesEntityName(table.getTableName(), relationStem)) {
                score += 60;
                reasons.add("table name matches relation stem " + relationStem);
            } else if (containsEntityToken(table.getTableName(), relationStem)) {
                score += 30;
                reasons.add("table name contains relation stem " + relationStem);
            }

            if (table.getPrimaryKeys().size() == 1) {
                score += 15;
            }

            String displayColumnName = findDisplayColumn(table, relationStem);
            if (!isEmpty(displayColumnName)) {
                score += 10;
                reasons.add("found display column " + displayColumnName);
            }

            if (isLikelyJoinTable(table)) {
                score -= 40;
            }

            if (score <= 0 || isEmpty(keyColumnName)) {
                continue;
            }

            TableMatch currentMatch = new TableMatch(table, keyColumnName, displayColumnName, score, reasons);
            if (bestMatch == null || currentMatch.score > bestMatch.score) {
                bestMatch = currentMatch;
            }
        }
        return bestMatch;
    }

    private TableMatch findDictionaryMatch(DtoField field, SchemaSnapshot schemaSnapshot) {
        if (!isLikelyDictionaryField(field) || !isScalarOrScalarCollection(field.getJavaType())) {
            return null;
        }

        TableMatch bestMatch = null;
        for (TableSchema table : schemaSnapshot.getTables()) {
            if (!isDictionaryTable(table)) {
                continue;
            }

            List<String> reasons = new ArrayList<String>();
            int score = 60;
            reasons.add("table name looks like a dictionary source");

            String keyColumnName = findDictionaryKeyColumn(table, field.getName());
            if (!isEmpty(keyColumnName)) {
                score += 20;
                reasons.add("found dictionary key column " + keyColumnName);
            }

            String displayColumnName = findDictionaryDisplayColumn(table, field.getName());
            if (!isEmpty(displayColumnName)) {
                score += 20;
                reasons.add("found dictionary label column " + displayColumnName);
            }

            if (table.getTableName().toLowerCase().contains("item")) {
                score += 10;
            }

            if (score <= 60 || isEmpty(keyColumnName)) {
                continue;
            }

            TableMatch currentMatch = new TableMatch(table, keyColumnName, displayColumnName, score, reasons);
            if (bestMatch == null || currentMatch.score > bestMatch.score) {
                bestMatch = currentMatch;
            }
        }
        return bestMatch;
    }

    private ForeignKeyReference findMatchingImportedKey(SchemaSnapshot snapshot,
                                                        Set<String> normalizedFkNames,
                                                        String expectedPkTableName) {
        for (TableSchema table : snapshot.getTables()) {
            for (ForeignKeyReference importedKey : table.getImportedKeys()) {
                if (!expectedPkTableName.equals(importedKey.getPkTableName())) {
                    continue;
                }
                if (normalizedFkNames.contains(normalize(importedKey.getFkColumnName()))) {
                    return importedKey;
                }
            }
        }
        return null;
    }

    private boolean isRelationField(String fieldName) {
        String lowerCase = fieldName == null ? "" : fieldName.toLowerCase();
        return lowerCase.endsWith("id") || lowerCase.endsWith("ids");
    }

    private boolean isLikelyDictionaryField(DtoField field) {
        String fieldName = field.getName() == null ? "" : field.getName().toLowerCase();
        if (fieldName.endsWith("id") || fieldName.endsWith("ids")) {
            return false;
        }
        for (String keyword : DICTIONARY_FIELD_KEYWORDS) {
            if (fieldName.equals(keyword) || fieldName.endsWith(capitalize(keyword).toLowerCase())) {
                return true;
            }
        }
        return false;
    }

    private boolean isDictionaryTable(TableSchema table) {
        String name = table.getTableName() == null ? "" : table.getTableName().toLowerCase();
        return name.contains("dict") || name.contains("dictionary") || name.contains("enum") || name.contains("lookup") || name.contains("option");
    }

    private String findDictionaryKeyColumn(TableSchema table, String fieldName) {
        String fieldKeyColumn = findColumn(table, fieldName);
        if (!isEmpty(fieldKeyColumn)) {
            return fieldKeyColumn;
        }
        String match = findColumnByPriority(table, DICTIONARY_KEY_COLUMN_CANDIDATES);
        if (!isEmpty(match)) {
            return match;
        }
        return preferredPrimaryKey(table);
    }

    private String findDictionaryDisplayColumn(TableSchema table, String fieldName) {
        String preferred = findColumn(table, fieldName + "Name");
        if (!isEmpty(preferred)) {
            return preferred;
        }
        return findColumnByPriority(table, DICTIONARY_LABEL_COLUMN_CANDIDATES);
    }

    private String findDisplayColumn(TableSchema table, String relationStem) {
        String stemMatch = findColumnByPriority(table, Arrays.asList(
            relationStem + "_name",
            relationStem + "_label",
            relationStem + "name",
            relationStem + "label"
        ));
        if (!isEmpty(stemMatch)) {
            return stemMatch;
        }
        return findColumnByPriority(table, DISPLAY_COLUMN_CANDIDATES);
    }

    private String preferredPrimaryKey(TableSchema table) {
        if (table.getPrimaryKeys().isEmpty()) {
            return "";
        }
        if (table.getPrimaryKeys().size() == 1) {
            return table.getPrimaryKeys().get(0);
        }
        String idMatch = findColumnByPriority(table, Arrays.asList("id", table.getTableName() + "_id"));
        return isEmpty(idMatch) ? table.getPrimaryKeys().get(0) : idMatch;
    }

    private String findColumnByPriority(TableSchema table, List<String> candidates) {
        for (String candidate : candidates) {
            String match = findColumn(table, candidate);
            if (!isEmpty(match)) {
                return match;
            }
        }
        return "";
    }

    private String findColumn(TableSchema table, String candidate) {
        String expected = normalize(candidate);
        for (SchemaColumn column : table.getColumns()) {
            if (normalize(column.getName()).equals(expected)) {
                return column.getName();
            }
        }
        return "";
    }

    private boolean matchesEntityName(String tableName, String relationStem) {
        String[] tokens = splitTokens(tableName);
        if (tokens.length == 0) {
            return false;
        }
        String lastToken = singularize(tokens[tokens.length - 1]);
        return normalize(lastToken).equals(normalize(relationStem));
    }

    private boolean containsEntityToken(String tableName, String relationStem) {
        String normalizedStem = normalize(relationStem);
        for (String token : splitTokens(tableName)) {
            if (normalize(singularize(token)).equals(normalizedStem)) {
                return true;
            }
        }
        return false;
    }

    private boolean isLikelyJoinTable(TableSchema table) {
        return table.getPrimaryKeys().size() > 1 && isEmpty(findDisplayColumn(table, ""));
    }

    private boolean isScalarOrScalarCollection(String javaType) {
        if (isEmpty(javaType)) {
            return false;
        }
        String elementType = isCollectionType(javaType) ? extractElementType(javaType) : javaType;
        return isSimpleJavaType(elementType);
    }

    private boolean isSimpleJavaType(String javaType) {
        String type = javaType == null ? "" : javaType.trim();
        return "String".equals(type)
            || "Long".equals(type)
            || "Integer".equals(type)
            || "Short".equals(type)
            || "Byte".equals(type)
            || "Boolean".equals(type)
            || "Double".equals(type)
            || "Float".equals(type)
            || "BigDecimal".equals(type)
            || "int".equals(type)
            || "long".equals(type)
            || "short".equals(type)
            || "byte".equals(type)
            || "boolean".equals(type)
            || "double".equals(type)
            || "float".equals(type);
    }

    private boolean isCollectionType(String javaType) {
        String type = javaType == null ? "" : javaType.trim();
        return type.startsWith("List<")
            || type.startsWith("Set<")
            || type.startsWith("Collection<")
            || type.endsWith("[]");
    }

    private String extractElementType(String javaType) {
        String type = javaType == null ? "" : javaType.trim();
        if (type.endsWith("[]")) {
            return type.substring(0, type.length() - 2);
        }
        int start = type.indexOf('<');
        int end = type.lastIndexOf('>');
        if (start >= 0 && end > start) {
            return type.substring(start + 1, end).trim();
        }
        return type;
    }

    private String stripIdSuffix(String value) {
        if (value == null) {
            return "";
        }
        if (value.endsWith("Ids")) {
            return value.substring(0, value.length() - 3);
        }
        if (value.endsWith("ids")) {
            return value.substring(0, value.length() - 3);
        }
        if (value.endsWith("Id")) {
            return value.substring(0, value.length() - 2);
        }
        if (value.endsWith("id")) {
            return value.substring(0, value.length() - 2);
        }
        return value;
    }

    private String singularize(String value) {
        if (isEmpty(value)) {
            return "";
        }
        if (value.endsWith("ies") && value.length() > 3) {
            return value.substring(0, value.length() - 3) + "y";
        }
        if (value.endsWith("s") && value.length() > 1) {
            return value.substring(0, value.length() - 1);
        }
        return value;
    }

    private String[] splitTokens(String value) {
        if (isEmpty(value)) {
            return new String[0];
        }
        return toSnakeCase(value).split("_");
    }

    private String toSnakeCase(String value) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            if (Character.isUpperCase(current)) {
                if (builder.length() > 0 && builder.charAt(builder.length() - 1) != '_') {
                    builder.append('_');
                }
                builder.append(Character.toLowerCase(current));
            } else if (Character.isLetterOrDigit(current)) {
                builder.append(Character.toLowerCase(current));
            } else {
                if (builder.length() > 0 && builder.charAt(builder.length() - 1) != '_') {
                    builder.append('_');
                }
            }
        }
        return builder.toString();
    }

    private String normalize(String value) {
        return toSnakeCase(value).replace("_", "");
    }

    private String capitalize(String value) {
        if (isEmpty(value)) {
            return value;
        }
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    private boolean nullOrEmpty(String value) {
        return value == null || value.isEmpty();
    }

    private boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static final class TableMatch {
        private final TableSchema table;
        private final String keyColumnName;
        private final String displayColumnName;
        private final int score;
        private final List<String> reasons;

        private TableMatch(TableSchema table,
                           String keyColumnName,
                           String displayColumnName,
                           int score,
                           List<String> reasons) {
            this.table = table;
            this.keyColumnName = keyColumnName;
            this.displayColumnName = displayColumnName;
            this.score = score;
            this.reasons = reasons;
        }
    }
}
