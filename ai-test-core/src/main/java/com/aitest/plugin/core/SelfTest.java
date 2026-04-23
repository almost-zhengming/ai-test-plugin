package com.aitest.plugin.core;

import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.ApiEndpoint;
import com.aitest.plugin.core.model.DatabaseType;
import com.aitest.plugin.core.model.DatasourceConfig;
import com.aitest.plugin.core.model.DatasourceDetectionResult;
import com.aitest.plugin.core.model.DtoDefinition;
import com.aitest.plugin.core.model.DtoField;
import com.aitest.plugin.core.model.EndpointTree;
import com.aitest.plugin.core.model.FieldCompletionKind;
import com.aitest.plugin.core.model.FieldCompletionPlan;
import com.aitest.plugin.core.model.FieldCompletionSuggestion;
import com.aitest.plugin.core.model.ForeignKeyReference;
import com.aitest.plugin.core.model.SchemaColumn;
import com.aitest.plugin.core.model.SchemaReadResult;
import com.aitest.plugin.core.model.SchemaSnapshot;
import com.aitest.plugin.core.model.TableSchema;
import com.aitest.plugin.core.jdbc.JdbcConnectionSupport;
import com.aitest.plugin.core.jdbc.ReadonlySqlGuard;
import com.aitest.plugin.core.parser.DatasourceConfigDetector;
import com.aitest.plugin.core.parser.EndpointTreeBuilder;
import com.aitest.plugin.core.parser.FieldCompletionPlanner;
import com.aitest.plugin.core.parser.JdbcSchemaReader;
import com.aitest.plugin.core.parser.ProjectApiAnalyzer;
import com.aitest.plugin.core.source.SourceSnippetReader;
import com.aitest.plugin.core.testing.FakeJdbcDriver;
import com.aitest.plugin.core.util.SpreadsheetFileSupport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class SelfTest {

    private SelfTest() {
    }

    public static void main(String[] args) throws Exception {
        java.nio.file.Path sampleRoot = Paths.get("samples/springboot-demo");
        ApiAnalysisResult result = new ProjectApiAnalyzer(sampleRoot).analyze();
        DatasourceDetectionResult datasourceResult = new DatasourceConfigDetector(sampleRoot).detect();

        assertTrue(result.getEndpoints().size() == 3, "Expected 3 endpoints");
        ApiEndpoint createEndpoint = findEndpoint(result.getEndpoints(), "createUser");
        assertTrue(createEndpoint != null, "createUser endpoint should exist");
        assertTrue("POST".equals(createEndpoint.getHttpMethod()), "createUser should be POST");
        assertTrue("/users".equals(createEndpoint.getPath()), "createUser path mismatch");
        assertTrue("CreateUserRequest".equals(createEndpoint.getRequestBodyType()), "Request body type mismatch");
        assertTrue("com.example.demo.controller".equals(createEndpoint.getPackageName()), "Package name mismatch");
        assertTrue("POST /users".equals(createEndpoint.getDisplayName()), "Display name fallback mismatch");
        assertTrue(createEndpoint.getSourceFile().endsWith("UserController.java"), "Source file mismatch");

        ApiEndpoint getEndpoint = findEndpoint(result.getEndpoints(), "getUser");
        assertTrue(getEndpoint != null, "getUser endpoint should exist");
        assertTrue("/users/{id}".equals(getEndpoint.getPath()), "getUser path mismatch");

        DtoDefinition createUserRequest = result.getDtoDefinitions().get("CreateUserRequest");
        assertTrue(createUserRequest != null, "CreateUserRequest DTO missing");
        assertTrue(hasRequiredField(createUserRequest, "name"), "name should be required");
        assertTrue(hasField(createUserRequest, "address", "AddressRequest"), "address field missing");

        DtoDefinition addressRequest = result.getDtoDefinitions().get("AddressRequest");
        assertTrue(addressRequest != null, "AddressRequest DTO missing");
        assertTrue(hasRequiredField(addressRequest, "city"), "city should be required");
        assertTrue(hasConstraint(addressRequest, "zipCode", "Pattern(regexp = \"^[0-9]{6}$\")"), "zipCode pattern missing");

        DatasourceConfig devDatasource = findDatasource(datasourceResult, "dev");
        assertTrue(devDatasource != null, "Dev datasource missing");
        assertTrue(datasourceResult.getDatasources().size() == 1, "Expected 1 datasource config");
        assertTrue("jdbc:postgresql://82.156.198.147:5434/ai_test".equals(devDatasource.getUrl()), "Dev datasource url mismatch");
        assertTrue("postgres".equals(devDatasource.getUsername()), "Dev datasource username mismatch");
        assertTrue(devDatasource.isComplete(), "Dev datasource should be complete");
        assertTrue(datasourceResult.getWarnings().isEmpty(), "Expected no datasource warnings");

        Class.forName(FakeJdbcDriver.class.getName());
        SchemaReadResult mysqlSchema = new JdbcSchemaReader().read(new DatasourceConfig(
            "test",
            "fake-mysql",
            "jdbc:mysql://fake-host/ai_test",
            "demo",
            "demo",
            FakeJdbcDriver.class.getName(),
            true,
            false
        ));
        assertTrue(mysqlSchema.getSnapshot() != null, "MySQL schema snapshot missing");
        assertTrue(mysqlSchema.getSnapshot().getDatabaseType() == DatabaseType.MYSQL, "MySQL schema type mismatch");
        assertTrue(mysqlSchema.getSnapshot().getTables().size() == 2, "MySQL tables mismatch");
        assertTrue(hasTable(mysqlSchema.getSnapshot(), "sys_user"), "sys_user table missing");
        assertTrue(hasForeignKey(mysqlSchema.getSnapshot(), "sys_user", "dept_id", "sys_dept", "id"), "MySQL fk mismatch");

        SchemaReadResult postgresSchema = new JdbcSchemaReader().read(new DatasourceConfig(
            "test",
            "fake-postgres",
            "jdbc:postgresql://fake-host/ai_test?currentSchema=public",
            "demo",
            "demo",
            FakeJdbcDriver.class.getName(),
            true,
            false
        ));
        assertTrue(postgresSchema.getSnapshot() != null, "PostgreSQL schema snapshot missing");
        assertTrue(postgresSchema.getSnapshot().getDatabaseType() == DatabaseType.POSTGRESQL, "PostgreSQL schema type mismatch");
        assertTrue("public".equals(postgresSchema.getSnapshot().getSchemaName()), "PostgreSQL schema name mismatch");
        assertTrue(
            "jdbc:postgresql://host:5432/demo?connectTimeout=5&socketTimeout=10".equals(
                JdbcConnectionSupport.preparePrimaryUrl("jdbc:postgresql://host:5432/demo")
            ),
            "PostgreSQL JDBC URL should include timeout defaults"
        );
        assertTrue(
            "jdbc:postgresql://host:5432/demo?connectTimeout=5&socketTimeout=10&sslmode=disable".equals(
                JdbcConnectionSupport.prepareFallbackUrl("jdbc:postgresql://host:5432/demo?connectTimeout=5&socketTimeout=10")
            ),
            "PostgreSQL JDBC fallback URL should disable SSL when not explicitly configured"
        );
        assertTrue(
            "jdbc:postgresql://host:5432/demo?currentSchema=public&sslmode=disable&connectTimeout=5&socketTimeout=10".equals(
                JdbcConnectionSupport.preparePostgresCompatibilityUrl("jdbc:postgresql://host:5432/demo")
            ),
            "PostgreSQL compatibility URL mismatch"
        );
        List<String> postgresCandidateUrls = JdbcConnectionSupport.buildCandidateUrls("jdbc:postgresql://host:5432/demo");
        assertTrue(postgresCandidateUrls.size() == 5, "PostgreSQL candidate URLs mismatch");
        assertTrue(
            postgresCandidateUrls.contains("jdbc:postgresql://host:5432/demo?connectTimeout=5&socketTimeout=10&currentSchema=public&sslmode=disable"),
            "PostgreSQL candidate URLs should include schema + ssl fallback"
        );
        assertTrue(
            postgresCandidateUrls.contains("jdbc:postgresql://host:5432/demo?currentSchema=public&sslmode=disable&connectTimeout=5&socketTimeout=10"),
            "PostgreSQL candidate URLs should include compatibility URL"
        );

        FieldCompletionPlan completionPlan = new FieldCompletionPlanner().plan(result, buildCompletionSnapshot());
        assertTrue(hasCompletion(completionPlan, "QueryUserRequest", "deptId", FieldCompletionKind.RELATION_ID, "sys_dept", "dept_id"),
            "deptId relation suggestion missing");
        assertTrue(hasCompletion(completionPlan, "CreateUserRequest", "roleIds", FieldCompletionKind.RELATION_ID_LIST, "sys_role", "role_id"),
            "roleIds relation suggestion missing");
        assertTrue(hasCompletion(completionPlan, "CreateUserRequest", "gender", FieldCompletionKind.DICTIONARY_VALUE, "sys_dict_item", "dict_value"),
            "gender dictionary suggestion missing");

        EndpointTree endpointTree = new EndpointTreeBuilder().build(result);
        assertTrue(endpointTree.getPackages().size() == 1, "Expected 1 package group");
        assertTrue("com.example.demo.controller".equals(endpointTree.getPackages().get(0).getPackageName()), "Package group mismatch");
        assertTrue(endpointTree.getPackages().get(0).getControllers().size() == 1, "Expected 1 controller node");
        assertTrue(endpointTree.getPackages().get(0).getControllers().get(0).getEndpoints().size() == 3, "Expected 3 endpoints in tree");

        ReadonlySqlGuard sqlGuard = new ReadonlySqlGuard();
        sqlGuard.validate("select * from sys_user");
        sqlGuard.validate("select * from sys_user;");
        assertThrowsSqlGuard(sqlGuard, "update sys_user set name = 'x'", "Only SELECT and WITH queries are allowed");
        assertThrowsSqlGuard(sqlGuard, "select * from sys_user; select * from sys_role", "Multiple SQL statements are not allowed");

        SourceSnippetReader sourceSnippetReader = new SourceSnippetReader(sampleRoot);
        Map<String, String> endpointContext = sourceSnippetReader.readEndpointContext(createEndpoint, result, 6, 2);
        assertTrue(endpointContext.containsKey("UserController#createUser"), "Endpoint context should contain controller method");
        assertTrue(endpointContext.containsKey("CreateUserRequest"), "Endpoint context should contain request DTO source");
        assertTrue(sourceSnippetReader.readClass("UserController").contains("class UserController"),
            "Simple class name source lookup should work");
        assertTrue(sourceSnippetReader.readClass("com.example.demo.controller.UserController").contains("class UserController"),
            "Fully qualified class name source lookup should work");
        assertTrue(sourceSnippetReader.readMethod("UserController", "createUser").contains("public Long createUser"),
            "Method source lookup should work");
        assertTrue(sourceSnippetReader.readClassStructure("UserController").contains("public Long createUser"),
            "Class structure lookup should list method signatures");
        assertTrue(sourceSnippetReader.readDto("CreateUserRequest", result, 3).contains("constraints=[NotBlank, Size(max = 32)]"),
            "DTO lookup should include validation constraints");
        assertTrue(sourceSnippetReader.readConfig("application-dev").contains("spring:"),
            "Config lookup should read application config");
        assertTrue("".equals(sourceSnippetReader.readMapperXml("UserMapper")),
            "Missing mapper xml should return empty");
        String callChain = sourceSnippetReader.readCallChain("UserController", "createUser", 2);
        assertTrue(callChain.contains("Depth 0: UserController#createUser"),
            "Call chain should include root controller method");
        assertTrue(callChain.contains("Depth 1: UserService#createUser"),
            "Call chain should include service method");
        assertTrue(callChain.contains("Depth 2: UserService#validateAndCreate"),
            "Call chain should include nested service method");

        java.nio.file.Path tempDir = Files.createTempDirectory("ai-test-selftest-");
        java.nio.file.Path csvPath = tempDir.resolve("sample.csv");
        java.nio.file.Path xlsxPath = tempDir.resolve("sample.xlsx");
        SpreadsheetFileSupport.write(
            csvPath,
            "csv",
            Arrays.asList("id", "name", "enabled"),
            Arrays.<List<Object>>asList(
                Arrays.<Object>asList(1, "张三", true),
                Arrays.<Object>asList(2, "李四", false)
            )
        );
        SpreadsheetFileSupport.write(
            xlsxPath,
            "xlsx",
            Arrays.asList("id", "name", "enabled"),
            Arrays.<List<Object>>asList(
                Arrays.<Object>asList(1, "张三", true),
                Arrays.<Object>asList(2, "李四", false)
            )
        );
        SpreadsheetFileSupport.SpreadsheetData csvData = SpreadsheetFileSupport.read(csvPath, 10);
        SpreadsheetFileSupport.SpreadsheetData xlsxData = SpreadsheetFileSupport.read(xlsxPath, 10);
        assertTrue("csv".equals(csvData.getFormat()), "CSV format mismatch");
        assertTrue("xlsx".equals(xlsxData.getFormat()), "XLSX format mismatch");
        assertTrue(csvData.getColumns().size() == 3, "CSV columns mismatch");
        assertTrue(xlsxData.getRows().size() == 2, "XLSX rows mismatch");
        assertTrue("张三".equals(csvData.getRows().get(0).get(1)), "CSV first row mismatch");
        assertTrue("李四".equals(xlsxData.getRows().get(1).get(1)), "XLSX second row mismatch");

        System.out.println("Self-check passed");
    }

    private static ApiEndpoint findEndpoint(List<ApiEndpoint> endpoints, String methodName) {
        for (ApiEndpoint endpoint : endpoints) {
            if (methodName.equals(endpoint.getMethodName())) {
                return endpoint;
            }
        }
        return null;
    }

    private static boolean hasRequiredField(DtoDefinition definition, String fieldName) {
        for (DtoField field : definition.getFields()) {
            if (fieldName.equals(field.getName()) && field.isRequired()) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasField(DtoDefinition definition, String fieldName, String javaType) {
        for (DtoField field : definition.getFields()) {
            if (fieldName.equals(field.getName()) && javaType.equals(field.getJavaType())) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasConstraint(DtoDefinition definition, String fieldName, String constraint) {
        for (DtoField field : definition.getFields()) {
            if (fieldName.equals(field.getName()) && field.getConstraints().contains(constraint)) {
                return true;
            }
        }
        return false;
    }

    private static DatasourceConfig findDatasource(DatasourceDetectionResult result, String profile) {
        for (DatasourceConfig datasource : result.getDatasources()) {
            if (profile.equals(datasource.getProfile())) {
                return datasource;
            }
        }
        return null;
    }

    private static boolean hasTable(SchemaSnapshot snapshot, String tableName) {
        for (TableSchema table : snapshot.getTables()) {
            if (tableName.equals(table.getTableName())) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasForeignKey(SchemaSnapshot snapshot,
                                         String tableName,
                                         String fkColumnName,
                                         String pkTableName,
                                         String pkColumnName) {
        for (TableSchema table : snapshot.getTables()) {
            if (!tableName.equals(table.getTableName())) {
                continue;
            }
            for (com.aitest.plugin.core.model.ForeignKeyReference importedKey : table.getImportedKeys()) {
                if (fkColumnName.equals(importedKey.getFkColumnName())
                    && pkTableName.equals(importedKey.getPkTableName())
                    && pkColumnName.equals(importedKey.getPkColumnName())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasCompletion(FieldCompletionPlan plan,
                                         String dtoClassName,
                                         String fieldName,
                                         FieldCompletionKind kind,
                                         String tableName,
                                         String keyColumnName) {
        for (FieldCompletionSuggestion suggestion : plan.getSuggestions()) {
            if (dtoClassName.equals(suggestion.getDtoClassName())
                && fieldName.equals(suggestion.getFieldName())
                && kind == suggestion.getKind()
                && tableName.equals(suggestion.getTargetTableName())
                && keyColumnName.equals(suggestion.getKeyColumnName())) {
                return true;
            }
        }
        return false;
    }

    private static void assertThrowsSqlGuard(ReadonlySqlGuard sqlGuard, String sql, String expectedMessage) {
        try {
            sqlGuard.validate(sql);
            throw new IllegalStateException("Expected SQL guard failure");
        } catch (IllegalArgumentException exception) {
            assertTrue(expectedMessage.equals(exception.getMessage()), "Unexpected SQL guard message: " + exception.getMessage());
        }
    }

    private static SchemaSnapshot buildCompletionSnapshot() {
        return new SchemaSnapshot(
            DatabaseType.POSTGRESQL,
            "ai_test",
            "public",
            Arrays.asList(
                new TableSchema(
                    "ai_test",
                    "public",
                    "sys_dept",
                    Arrays.asList(
                        new SchemaColumn("dept_id", Types.BIGINT, "BIGINT", false, true),
                        new SchemaColumn("dept_name", Types.VARCHAR, "VARCHAR", false, false)
                    ),
                    Arrays.asList("dept_id"),
                    Collections.<ForeignKeyReference>emptyList()
                ),
                new TableSchema(
                    "ai_test",
                    "public",
                    "sys_role",
                    Arrays.asList(
                        new SchemaColumn("role_id", Types.BIGINT, "BIGINT", false, true),
                        new SchemaColumn("role_name", Types.VARCHAR, "VARCHAR", false, false)
                    ),
                    Arrays.asList("role_id"),
                    Collections.<ForeignKeyReference>emptyList()
                ),
                new TableSchema(
                    "ai_test",
                    "public",
                    "sys_user",
                    Arrays.asList(
                        new SchemaColumn("user_id", Types.BIGINT, "BIGINT", false, true),
                        new SchemaColumn("dept_id", Types.BIGINT, "BIGINT", true, false),
                        new SchemaColumn("gender", Types.INTEGER, "INTEGER", true, false)
                    ),
                    Arrays.asList("user_id"),
                    Arrays.asList(new ForeignKeyReference("dept_id", "sys_dept", "dept_id"))
                ),
                new TableSchema(
                    "ai_test",
                    "public",
                    "sys_user_role",
                    Arrays.asList(
                        new SchemaColumn("user_id", Types.BIGINT, "BIGINT", false, false),
                        new SchemaColumn("role_id", Types.BIGINT, "BIGINT", false, false)
                    ),
                    Arrays.asList("user_id", "role_id"),
                    Arrays.asList(new ForeignKeyReference("role_id", "sys_role", "role_id"))
                ),
                new TableSchema(
                    "ai_test",
                    "public",
                    "sys_dict_item",
                    Arrays.asList(
                        new SchemaColumn("dict_value", Types.VARCHAR, "VARCHAR", false, false),
                        new SchemaColumn("dict_label", Types.VARCHAR, "VARCHAR", false, false),
                        new SchemaColumn("dict_type", Types.VARCHAR, "VARCHAR", false, false)
                    ),
                    Arrays.asList("dict_value"),
                    Collections.<ForeignKeyReference>emptyList()
                )
            )
        );
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
