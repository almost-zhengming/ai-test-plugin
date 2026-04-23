package com.aitest.plugin.core.agent;

import com.aitest.plugin.core.http.HttpRequestExecutor;
import com.aitest.plugin.core.jdbc.JdbcReadonlyExecutor;
import com.aitest.plugin.core.model.AgentFinding;
import com.aitest.plugin.core.model.AgentLogEntry;
import com.aitest.plugin.core.model.AiAgentConfig;
import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.ApiEndpoint;
import com.aitest.plugin.core.model.DatasourceConfig;
import com.aitest.plugin.core.model.DtoDefinition;
import com.aitest.plugin.core.model.DtoField;
import com.aitest.plugin.core.model.EndpointParameter;
import com.aitest.plugin.core.model.EndpointTestConfig;
import com.aitest.plugin.core.model.EndpointTestReport;
import com.aitest.plugin.core.model.HttpMultipartFilePart;
import com.aitest.plugin.core.model.HttpTestResponse;
import com.aitest.plugin.core.model.ParameterLocation;
import com.aitest.plugin.core.model.ReadonlySqlRequest;
import com.aitest.plugin.core.model.ReadonlySqlResult;
import com.aitest.plugin.core.model.SchemaColumn;
import com.aitest.plugin.core.model.SchemaSnapshot;
import com.aitest.plugin.core.model.TableSchema;
import com.aitest.plugin.core.source.SourceProvider;
import com.aitest.plugin.core.source.SourceSnippetReader;
import com.aitest.plugin.core.util.Jsons;
import com.aitest.plugin.core.util.SpreadsheetFileSupport;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

public final class EndpointTestAgent {

    private final Path projectRoot;
    private final ApiAnalysisResult analysisResult;
    private final SchemaSnapshot schemaSnapshot;
    private final ApiEndpoint endpoint;
    private final DatasourceConfig datasourceConfig;
    private final EndpointTestConfig endpointTestConfig;
    private final AiAgentConfig aiAgentConfig;
    private final AgentLogger logger;
    private final OpenAiCompatibleClient aiClient;
    private final ReadonlyQueryExecutor sqlExecutor;
    private final HttpRequestExecutor httpExecutor;
    private final SourceProvider sourceReader;
    private final List<AgentLogEntry> logs;
    private final List<AgentFinding> findings;
    private final List<ReadonlySqlResult> sqlResults;
    private final List<HttpTestResponse> httpResponses;
    private final Map<String, String> prefetchedSources;
    private final Map<String, TempArtifact> artifacts;
    private final BooleanSupplier cancellationRequested;
    private int sqlQueryCount;
    private int httpRequestCount;
    private int sourceReadCount;
    private HttpTestResponse lastHttpResponse;
    private Path tempArtifactDir;

    public EndpointTestAgent(Path projectRoot,
                             ApiAnalysisResult analysisResult,
                             SchemaSnapshot schemaSnapshot,
                             ApiEndpoint endpoint,
                             DatasourceConfig datasourceConfig,
                             EndpointTestConfig endpointTestConfig,
                             AiAgentConfig aiAgentConfig,
                             AgentLogger logger) {
        this(projectRoot, analysisResult, schemaSnapshot, endpoint, datasourceConfig, endpointTestConfig, aiAgentConfig, logger,
            new LinkedHashMap<String, String>());
    }

    public EndpointTestAgent(Path projectRoot,
                             ApiAnalysisResult analysisResult,
                             SchemaSnapshot schemaSnapshot,
                             ApiEndpoint endpoint,
                             DatasourceConfig datasourceConfig,
                             EndpointTestConfig endpointTestConfig,
                             AiAgentConfig aiAgentConfig,
                             AgentLogger logger,
                             Map<String, String> prefetchedSources) {
        this.projectRoot = projectRoot;
        this.analysisResult = analysisResult;
        this.schemaSnapshot = schemaSnapshot;
        this.endpoint = endpoint;
        this.datasourceConfig = datasourceConfig;
        this.endpointTestConfig = endpointTestConfig;
        this.aiAgentConfig = aiAgentConfig;
        this.logger = logger;
        this.aiClient = new OpenAiCompatibleClient(aiAgentConfig);
        this.sqlExecutor = new JdbcReadonlyQueryExecutorAdapter(new JdbcReadonlyExecutor());
        this.httpExecutor = new HttpRequestExecutor(aiAgentConfig.getConnectTimeoutMillis(), aiAgentConfig.getReadTimeoutMillis());
        this.sourceReader = new SourceSnippetReader(projectRoot);
        this.logs = new ArrayList<AgentLogEntry>();
        this.findings = new ArrayList<AgentFinding>();
        this.sqlResults = new ArrayList<ReadonlySqlResult>();
        this.httpResponses = new ArrayList<HttpTestResponse>();
        this.prefetchedSources = prefetchedSources == null
            ? new LinkedHashMap<String, String>()
            : new LinkedHashMap<String, String>(prefetchedSources);
        this.artifacts = new LinkedHashMap<String, TempArtifact>();
        this.cancellationRequested = null;
    }

    public EndpointTestAgent(Path projectRoot,
                             ApiAnalysisResult analysisResult,
                             SchemaSnapshot schemaSnapshot,
                             ApiEndpoint endpoint,
                             DatasourceConfig datasourceConfig,
                             EndpointTestConfig endpointTestConfig,
                             AiAgentConfig aiAgentConfig,
                             AgentLogger logger,
                             Map<String, String> prefetchedSources,
                             ReadonlyQueryExecutor sqlExecutor) {
        this.projectRoot = projectRoot;
        this.analysisResult = analysisResult;
        this.schemaSnapshot = schemaSnapshot;
        this.endpoint = endpoint;
        this.datasourceConfig = datasourceConfig;
        this.endpointTestConfig = endpointTestConfig;
        this.aiAgentConfig = aiAgentConfig;
        this.logger = logger;
        this.aiClient = new OpenAiCompatibleClient(aiAgentConfig);
        this.sqlExecutor = sqlExecutor == null
            ? new JdbcReadonlyQueryExecutorAdapter(new JdbcReadonlyExecutor())
            : sqlExecutor;
        this.httpExecutor = new HttpRequestExecutor(aiAgentConfig.getConnectTimeoutMillis(), aiAgentConfig.getReadTimeoutMillis());
        this.sourceReader = new SourceSnippetReader(projectRoot);
        this.logs = new ArrayList<AgentLogEntry>();
        this.findings = new ArrayList<AgentFinding>();
        this.sqlResults = new ArrayList<ReadonlySqlResult>();
        this.httpResponses = new ArrayList<HttpTestResponse>();
        this.prefetchedSources = prefetchedSources == null
            ? new LinkedHashMap<String, String>()
            : new LinkedHashMap<String, String>(prefetchedSources);
        this.artifacts = new LinkedHashMap<String, TempArtifact>();
        this.cancellationRequested = null;
    }

    public EndpointTestAgent(Path projectRoot,
                             ApiAnalysisResult analysisResult,
                             SchemaSnapshot schemaSnapshot,
                             ApiEndpoint endpoint,
                             DatasourceConfig datasourceConfig,
                             EndpointTestConfig endpointTestConfig,
                             AiAgentConfig aiAgentConfig,
                             AgentLogger logger,
                             Map<String, String> prefetchedSources,
                             ReadonlyQueryExecutor sqlExecutor,
                             SourceProvider sourceReader) {
        this(projectRoot, analysisResult, schemaSnapshot, endpoint, datasourceConfig, endpointTestConfig, aiAgentConfig, logger,
            prefetchedSources, sqlExecutor, sourceReader, null);
    }

    public EndpointTestAgent(Path projectRoot,
                             ApiAnalysisResult analysisResult,
                             SchemaSnapshot schemaSnapshot,
                             ApiEndpoint endpoint,
                             DatasourceConfig datasourceConfig,
                             EndpointTestConfig endpointTestConfig,
                             AiAgentConfig aiAgentConfig,
                             AgentLogger logger,
                             Map<String, String> prefetchedSources,
                             ReadonlyQueryExecutor sqlExecutor,
                             SourceProvider sourceReader,
                             AiRateLimiter aiRateLimiter) {
        this(projectRoot, analysisResult, schemaSnapshot, endpoint, datasourceConfig, endpointTestConfig, aiAgentConfig, logger,
            prefetchedSources, sqlExecutor, sourceReader, aiRateLimiter, null);
    }

    public EndpointTestAgent(Path projectRoot,
                             ApiAnalysisResult analysisResult,
                             SchemaSnapshot schemaSnapshot,
                             ApiEndpoint endpoint,
                             DatasourceConfig datasourceConfig,
                             EndpointTestConfig endpointTestConfig,
                             AiAgentConfig aiAgentConfig,
                             AgentLogger logger,
                             Map<String, String> prefetchedSources,
                             ReadonlyQueryExecutor sqlExecutor,
                             SourceProvider sourceReader,
                             AiRateLimiter aiRateLimiter,
                             BooleanSupplier cancellationRequested) {
        this.projectRoot = projectRoot;
        this.analysisResult = analysisResult;
        this.schemaSnapshot = schemaSnapshot;
        this.endpoint = endpoint;
        this.datasourceConfig = datasourceConfig;
        this.endpointTestConfig = endpointTestConfig;
        this.aiAgentConfig = aiAgentConfig;
        this.logger = logger;
        this.aiClient = new OpenAiCompatibleClient(aiAgentConfig, aiRateLimiter);
        this.sqlExecutor = sqlExecutor == null
            ? new JdbcReadonlyQueryExecutorAdapter(new JdbcReadonlyExecutor())
            : sqlExecutor;
        this.httpExecutor = new HttpRequestExecutor(aiAgentConfig.getConnectTimeoutMillis(), aiAgentConfig.getReadTimeoutMillis());
        this.sourceReader = sourceReader == null ? new SourceSnippetReader(projectRoot) : sourceReader;
        this.logs = new ArrayList<AgentLogEntry>();
        this.findings = new ArrayList<AgentFinding>();
        this.sqlResults = new ArrayList<ReadonlySqlResult>();
        this.httpResponses = new ArrayList<HttpTestResponse>();
        this.prefetchedSources = prefetchedSources == null
            ? new LinkedHashMap<String, String>()
            : new LinkedHashMap<String, String>(prefetchedSources);
        this.artifacts = new LinkedHashMap<String, TempArtifact>();
        this.cancellationRequested = cancellationRequested;
    }

    public EndpointTestReport run() throws Exception {
        if (endpoint == null) {
            throw new IllegalArgumentException("Selected endpoint is required");
        }
        checkCanceled();
        List<Map<String, Object>> messages = new ArrayList<Map<String, Object>>();
        messages.add(message("system", buildSystemPrompt()));
        messages.add(message("user", buildUserPrompt()));

        List<AgentTool> tools = buildTools();
        String finalSummary = "";
        steps:
        for (int step = 0; step < aiAgentConfig.getMaxSteps(); step++) {
            checkCanceled();
            int round = step + 1;
            log("agent", "调用 AI，第 " + round + " 轮");
            checkCanceled();
            OpenAiCompatibleClient.CompletionResponse response = aiClient.complete(messages, tools);
            checkCanceled();
            if (logger != null) {
                logger.logAiRequest(round, response.getRequestJson());
                logger.logAiResponse(round, response.getRawResponseJson());
            }
            if (!response.getToolCalls().isEmpty()) {
                messages.add(assistantToolCallMessage(response.getToolCalls()));
                for (OpenAiCompatibleClient.ToolCall toolCall : response.getToolCalls()) {
                    checkCanceled();
                    AgentTool tool = findTool(tools, toolCall.getName());
                    if (tool == null) {
                        throw new IllegalStateException("Unknown tool requested by model: " + toolCall.getName());
                    }
                    log("tool", "执行工具 " + toolCall.getName());
                    Object result;
                    try {
                        Map<String, Object> arguments = parseToolArguments(toolCall);
                        checkCanceled();
                        result = tool.execute(arguments);
                        checkCanceled();
                    } catch (AgentTerminationException terminationException) {
                        if (logger != null) {
                            logger.logToolError(toolCall.getName(), toolCall.getArgumentsJson(), terminationException.getMessage());
                        }
                        finalSummary = terminationException.getMessage();
                        log("agent", "测试已提前结束");
                        break steps;
                    } catch (Exception exception) {
                        result = toolError(toolCall.getName(), exception);
                        if (logger != null) {
                            logger.logToolError(
                                toolCall.getName(),
                                toolCall.getArgumentsJson(),
                                exception.getClass().getSimpleName() + ": " + safeMessage(exception)
                            );
                        }
                        log("tool", toolCall.getName() + " 执行失败: " + summarizeExceptionMessage(exception));
                    }
                    if (logger != null) {
                        logger.logToolCall(toolCall.getName(), toolCall.getArgumentsJson(), Jsons.stringify(result));
                    }
                    messages.add(toolMessage(toolCall.getId(), Jsons.stringify(result)));
                }
                continue;
            }

            finalSummary = response.getContent();
            if (finalSummary != null && !finalSummary.trim().isEmpty()) {
                log("agent", "AI 已返回最终结论");
                break;
            }
        }

        if (finalSummary == null || finalSummary.trim().isEmpty()) {
            finalSummary = "AI 未在限制步数内输出最终结论。";
        }
        checkCanceled();
        return new EndpointTestReport(finalSummary, logs, findings, sqlResults, httpResponses);
    }

    private void checkCanceled() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("AI test cancelled");
        }
        if (cancellationRequested != null && cancellationRequested.getAsBoolean()) {
            Thread.currentThread().interrupt();
            throw new InterruptedException("AI test cancelled");
        }
    }

    private List<AgentTool> buildTools() {
        return Arrays.<AgentTool>asList(
            new EndpointDetailsTool(),
            new ReadSourceTool(),
            new ListSchemaTool(),
            new QueryDbReadonlyTool(),
            new SendHttpRequestTool(),
            new CreateTempSpreadsheetFileTool(),
            new SendHttpMultipartRequestTool(),
            new SaveLastHttpResponseToFileTool(),
            new ReadSpreadsheetFileTool(),
            new AssertLastHttpResponseTool(),
            new AssertSpreadsheetContentTool(),
            new CompareSpreadsheetWithSqlResultTool(),
            new CompareImportRowsWithSqlResultTool(),
            new RecordFindingTool()
        );
    }

    private Map<String, Object> parseToolArguments(OpenAiCompatibleClient.ToolCall toolCall) {
        String argumentsJson = toolCall == null ? "" : toolCall.getArgumentsJson();
        if (isBlank(argumentsJson)) {
            return new LinkedHashMap<String, Object>();
        }
        try {
            return Jsons.asObject(Jsons.parse(argumentsJson));
        } catch (IllegalArgumentException strictFailure) {
            try {
                Map<String, Object> parsed = Jsons.asObject(Jsons.parseLenient(argumentsJson));
                log("tool", toolCall.getName() + " 参数 JSON 已按宽松模式解析");
                return parsed;
            } catch (IllegalArgumentException ignored) {
                throw new IllegalArgumentException("工具参数 JSON 解析失败: " + summarizeExceptionMessage(strictFailure));
            }
        }
    }

    private AgentTool findTool(List<AgentTool> tools, String name) {
        for (AgentTool tool : tools) {
            if (tool.getName().equals(name)) {
                return tool;
            }
        }
        return null;
    }

    private String buildSystemPrompt() {
        return "你是一个 Spring Boot 单接口测试代理。"
            + "你只能测试当前选中的接口。"
            + "你可以读取代码、只读查询数据库、发送 HTTP 请求，也可以生成临时 CSV/XLSX 文件、上传 multipart 文件、保存导出响应、读取表格内容，并调用断言工具校验响应和表格结果。"
            + "你不能做任何写库操作。"
            + "初始上下文已提供接口元信息、请求草稿和数据库摘要；只有需要精确代码证据时再调用 read_source。"
            + "当任意工具返回 limitExceeded=true 或 error 字段时，不要重复调用同类工具，应基于已有证据继续总结。"
            + "你必须基于代码、SQL 和响应证据下结论。"
            + "最终请用中文输出：测试结论、请求摘要、发现的问题、证据。";
    }

    private String buildUserPrompt() {
        StringBuilder builder = new StringBuilder();
        builder.append("目标接口").append('\n')
            .append("- 名称: ").append(endpoint.getDisplayName()).append('\n')
            .append("- 控制器: ").append(endpoint.getControllerClass()).append('#').append(endpoint.getMethodName()).append('\n')
            .append("- 方法: ").append(endpoint.getHttpMethod()).append('\n')
            .append("- 路径: ").append(endpoint.getPath()).append('\n')
            .append("- Base URL: ").append(endpointTestConfig.getBaseUrl()).append('\n')
            .append("- 全局 Header: ").append(endpointTestConfig.getGlobalHeaders()).append('\n');
        if (endpointTestConfig.getRequestDraft() != null && !endpointTestConfig.getRequestDraft().trim().isEmpty()) {
            builder.append('\n').append("用户提供的请求草稿").append('\n')
                .append(endpointTestConfig.getRequestDraft()).append('\n');
        }
        if (endpointTestConfig.getContextSummary() != null && !endpointTestConfig.getContextSummary().trim().isEmpty()) {
            builder.append('\n').append("可复用上下文记忆").append('\n')
                .append(endpointTestConfig.getContextSummary()).append('\n');
        }
        if (endpoint.getRequestBodyType() != null && !endpoint.getRequestBodyType().isEmpty()) {
            DtoDefinition definition = analysisResult.getDtoDefinitions().get(endpoint.getRequestBodyType());
            if (definition != null) {
                builder.append('\n').append("请求 DTO").append('\n');
                for (DtoField field : definition.getFields()) {
                    builder.append("- ")
                        .append(field.getJavaType()).append(' ')
                        .append(field.getName())
                        .append(" required=").append(field.isRequired())
                        .append(" constraints=").append(field.getConstraints())
                        .append('\n');
                }
            }
        }
        builder.append('\n').append("参数").append('\n');
        for (EndpointParameter parameter : endpoint.getParameters()) {
            builder.append("- ")
                .append(parameter.getLocation())
                .append(' ')
                .append(parameter.getJavaType())
                .append(' ')
                .append(parameter.getName())
                .append(" required=")
                .append(parameter.isRequired())
                .append('\n');
        }
        if (schemaSnapshot != null) {
            builder.append('\n').append("数据库摘要").append('\n')
                .append(buildSchemaSummary());
            builder.append('\n')
                .append("数据库已连接，可通过工具查看表结构并执行只读 SQL。");
        } else {
            builder.append('\n')
                .append("当前没有数据库连接，只能基于代码和 HTTP 响应测试。");
        }
        builder.append('\n').append('\n')
            .append("代码读取策略").append('\n')
            .append("- 初始上下文不直接附带源码").append('\n')
            .append("- 如需代码细节，请按需调用 read_source").append('\n')
            .append("- 优先使用 get_endpoint_details / list_schema / 已有 HTTP 与 SQL 证据，再决定是否读源码").append('\n')
            .append("- 若 DTO 注释较弱，但 entity 注解、mapper.xml、分页/详情/统计 SQL 提供了更强证据，应以这些更强证据为准").append('\n')
            .append("- 若字段是字典字段，且源码/mapper.xml 显示 字典:xxx 或 dict_type='xxx'，应传 item_value，不要传中文 label").append('\n')
            .append("- 若 SQL 中已出现 recognition_level='national' 这类常量，应优先复用这些真实存储值").append('\n')
            .append("- 若字段是 *Ids、描述写明逗号分隔，或服务层会 split 后查询 sys_user/sys_dept 等，必须查询真实存在的 ID，不得使用 1,2,3 之类占位假值").append('\n')
            .append("- 遇到导入/导出接口时，可按需使用 create_temp_spreadsheet_file / send_http_multipart_request / save_last_http_response_to_file / read_spreadsheet_file").append('\n')
            .append("- 对导出结果优先校验状态码、附件响应头、表头、行数和关键字段，不要只做模糊描述").append('\n')
            .append("- 如已执行 query_db_readonly，可继续用 compare_spreadsheet_with_sql_result 对比导出表格与 SQL 结果").append('\n')
            .append("- 对导入接口，如已上传文件且已执行 query_db_readonly，可继续用 compare_import_rows_with_sql_result 校验导入行是否真正落库").append('\n')
            .append("- 对时间列、审计列、数字格式差异要优先使用工具参数做归一化或忽略，不要草率判失败");
        return builder.toString();
    }

    private String buildSchemaSummary() {
        StringBuilder builder = new StringBuilder();
        builder.append("- 数据库类型: ")
            .append(schemaSnapshot.getDatabaseType() == null ? "<未知>" : schemaSnapshot.getDatabaseType().name())
            .append('\n');
        builder.append("- catalog: ")
            .append(isBlank(schemaSnapshot.getCatalogName()) ? "<空>" : schemaSnapshot.getCatalogName())
            .append('\n');
        builder.append("- schema: ")
            .append(isBlank(schemaSnapshot.getSchemaName()) ? "<空>" : schemaSnapshot.getSchemaName())
            .append('\n');
        builder.append("- 表数量: ").append(schemaSnapshot.getTables().size()).append('\n');
        int maxTables = 12;
        for (int i = 0; i < schemaSnapshot.getTables().size() && i < maxTables; i++) {
            TableSchema table = schemaSnapshot.getTables().get(i);
            builder.append("- 表 ")
                .append(table.getTableName())
                .append(": columns=").append(table.getColumns().size())
                .append(", pk=").append(table.getPrimaryKeys().isEmpty() ? "-" : table.getPrimaryKeys())
                .append(", fk=").append(table.getImportedKeys().size())
                .append('\n');
        }
        if (schemaSnapshot.getTables().size() > maxTables) {
            builder.append("- 其余 ")
                .append(schemaSnapshot.getTables().size() - maxTables)
                .append(" 张表请按需使用 list_schema 查看").append('\n');
        }
        return builder.toString().trim();
    }

    private Map<String, Object> message(String role, String content) {
        Map<String, Object> message = new LinkedHashMap<String, Object>();
        message.put("role", role);
        message.put("content", content);
        return message;
    }

    private Map<String, Object> assistantToolCallMessage(List<OpenAiCompatibleClient.ToolCall> toolCalls) {
        Map<String, Object> message = new LinkedHashMap<String, Object>();
        message.put("role", "assistant");
        message.put("content", null);
        List<Map<String, Object>> toolCallEntries = new ArrayList<Map<String, Object>>();
        for (OpenAiCompatibleClient.ToolCall toolCall : toolCalls) {
            Map<String, Object> function = new LinkedHashMap<String, Object>();
            function.put("name", toolCall.getName());
            function.put("arguments", toolCall.getArgumentsJson());

            Map<String, Object> entry = new LinkedHashMap<String, Object>();
            entry.put("id", toolCall.getId());
            entry.put("type", "function");
            entry.put("function", function);
            toolCallEntries.add(entry);
        }
        message.put("tool_calls", toolCallEntries);
        return message;
    }

    private Map<String, Object> toolMessage(String toolCallId, String content) {
        Map<String, Object> message = new LinkedHashMap<String, Object>();
        message.put("role", "tool");
        message.put("tool_call_id", toolCallId);
        message.put("content", content);
        return message;
    }

    private void log(String category, String message) {
        AgentLogEntry entry = new AgentLogEntry(category, message);
        logs.add(entry);
        if (logger != null) {
            logger.log(category, message);
        }
    }

    private Map<String, Object> schemaObject(Map<String, Object> properties, List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<String, Object>();
        schema.put("type", "object");
        schema.put("properties", properties);
        if (required != null && !required.isEmpty()) {
            schema.put("required", required);
        }
        return schema;
    }

    private Map<String, Object> stringSchema(String description) {
        Map<String, Object> schema = new LinkedHashMap<String, Object>();
        schema.put("type", "string");
        schema.put("description", description);
        return schema;
    }

    private Map<String, Object> objectSchema(String description) {
        Map<String, Object> schema = new LinkedHashMap<String, Object>();
        schema.put("type", "object");
        schema.put("description", description);
        return schema;
    }

    private Map<String, Object> integerSchema(String description) {
        Map<String, Object> schema = new LinkedHashMap<String, Object>();
        schema.put("type", "integer");
        schema.put("description", description);
        return schema;
    }

    private Map<String, Object> arraySchema(String description, Map<String, Object> itemSchema) {
        Map<String, Object> schema = new LinkedHashMap<String, Object>();
        schema.put("type", "array");
        schema.put("description", description);
        if (itemSchema != null) {
            schema.put("items", itemSchema);
        }
        return schema;
    }

    private final class EndpointDetailsTool implements AgentTool {
        @Override
        public String getName() {
            return "get_endpoint_details";
        }

        @Override
        public String getDescription() {
            return "获取当前选中接口的元数据、参数和 DTO 信息";
        }

        @Override
        public Map<String, Object> getParametersSchema() {
            return schemaObject(new LinkedHashMap<String, Object>(), new ArrayList<String>());
        }

        @Override
        public Object execute(Map<String, Object> arguments) {
            Map<String, Object> details = new LinkedHashMap<String, Object>();
            details.put("displayName", endpoint.getDisplayName());
            details.put("controller", endpoint.getControllerClass());
            details.put("methodName", endpoint.getMethodName());
            details.put("httpMethod", endpoint.getHttpMethod());
            details.put("path", endpoint.getPath());
            details.put("requestBodyType", endpoint.getRequestBodyType());
            List<Map<String, Object>> parameters = new ArrayList<Map<String, Object>>();
            for (EndpointParameter parameter : endpoint.getParameters()) {
                Map<String, Object> parameterMap = new LinkedHashMap<String, Object>();
                parameterMap.put("name", parameter.getName());
                parameterMap.put("javaType", parameter.getJavaType());
                parameterMap.put("location", parameter.getLocation().name());
                parameterMap.put("required", parameter.isRequired());
                parameters.add(parameterMap);
            }
            details.put("parameters", parameters);
            if (endpoint.getRequestBodyType() != null && !endpoint.getRequestBodyType().isEmpty()) {
                DtoDefinition dtoDefinition = analysisResult.getDtoDefinitions().get(endpoint.getRequestBodyType());
                if (dtoDefinition != null) {
                    List<Map<String, Object>> dtoFields = new ArrayList<Map<String, Object>>();
                    for (DtoField field : dtoDefinition.getFields()) {
                        Map<String, Object> fieldMap = new LinkedHashMap<String, Object>();
                        fieldMap.put("name", field.getName());
                        fieldMap.put("javaType", field.getJavaType());
                        fieldMap.put("required", field.isRequired());
                        fieldMap.put("constraints", field.getConstraints());
                        dtoFields.add(fieldMap);
                    }
                    details.put("requestDtoFields", dtoFields);
                }
            }
            return details;
        }
    }

    private final class ReadSourceTool implements AgentTool {
        @Override
        public String getName() {
            return "read_source";
        }

        @Override
        public String getDescription() {
            return "读取当前接口相关源码，支持 method/class_structure/dto/config/mapper_xml/call_chain/class/endpoint_method/endpoint_context";
        }

        @Override
        public Map<String, Object> getParametersSchema() {
            Map<String, Object> properties = new LinkedHashMap<String, Object>();
            properties.put("target", stringSchema("兼容旧参数：endpoint_method、endpoint_context 或 class"));
            properties.put("type", stringSchema("method、class_structure、dto、config、mapper_xml、call_chain、class、endpoint_method、endpoint_context"));
            properties.put("name", stringSchema("类名或配置文件过滤词，支持简单类名和全限定类名"));
            properties.put("method", stringSchema("当 type=method 时填写方法名；为空则默认当前接口方法"));
            return schemaObject(properties, new ArrayList<String>());
        }

        @Override
        public Object execute(Map<String, Object> arguments) throws Exception {
            String target = Jsons.asString(arguments.get("target"));
            String type = Jsons.asString(arguments.get("type"));
            String effectiveType = type.isEmpty() ? target : type;
            if (sourceReadCount >= aiAgentConfig.getMaxSourceReads()) {
                return limitExceeded("source", "源码读取次数已达上限，请基于已有证据继续分析", aiAgentConfig.getMaxSourceReads());
            }
            sourceReadCount++;
            if ("class".equalsIgnoreCase(effectiveType)) {
                return sourceResult(sourceReader.readClass(Jsons.asString(arguments.get("name"))));
            }
            if ("method".equalsIgnoreCase(effectiveType)) {
                String className = Jsons.asString(arguments.get("name"));
                String methodName = Jsons.asString(arguments.get("method"));
                if (className.isEmpty()) {
                    className = endpoint.getControllerClass();
                }
                if (methodName.isEmpty()) {
                    methodName = endpoint.getMethodName();
                }
                return sourceResult(sourceReader.readMethod(className, methodName));
            }
            if ("class_structure".equalsIgnoreCase(effectiveType)) {
                return sourceResult(sourceReader.readClassStructure(Jsons.asString(arguments.get("name"))));
            }
            if ("dto".equalsIgnoreCase(effectiveType)) {
                String dtoName = Jsons.asString(arguments.get("name"));
                if (dtoName.isEmpty()) {
                    dtoName = endpoint.getRequestBodyType();
                }
                return sourceResult(sourceReader.readDto(dtoName, analysisResult, 3));
            }
            if ("config".equalsIgnoreCase(effectiveType)) {
                return sourceResult(sourceReader.readConfig(Jsons.asString(arguments.get("name"))));
            }
            if ("mapper_xml".equalsIgnoreCase(effectiveType)) {
                return sourceResult(sourceReader.readMapperXml(Jsons.asString(arguments.get("name"))));
            }
            if ("call_chain".equalsIgnoreCase(effectiveType)) {
                String className = Jsons.asString(arguments.get("name"));
                String methodName = Jsons.asString(arguments.get("method"));
                if (className.isEmpty()) {
                    className = endpoint.getControllerClass();
                }
                if (methodName.isEmpty()) {
                    methodName = endpoint.getMethodName();
                }
                return sourceResult(sourceReader.readCallChain(className, methodName, 2));
            }
            if ("endpoint_context".equalsIgnoreCase(effectiveType)) {
                Map<String, String> sources = new LinkedHashMap<String, String>(prefetchedSources);
                sources.putAll(sourceReader.readEndpointContext(endpoint, analysisResult, 6, 2));
                return normalizeSourcesResult(mapOf(
                    "sources",
                    sources
                ));
            }
            return sourceResult(sourceReader.readEndpointMethod(endpoint));
        }
    }

    private final class ListSchemaTool implements AgentTool {
        @Override
        public String getName() {
            return "list_schema";
        }

        @Override
        public String getDescription() {
            return "查看数据库表结构摘要";
        }

        @Override
        public Map<String, Object> getParametersSchema() {
            Map<String, Object> properties = new LinkedHashMap<String, Object>();
            properties.put("tableFilter", stringSchema("可选，按表名过滤"));
            return schemaObject(properties, new ArrayList<String>());
        }

        @Override
        public Object execute(Map<String, Object> arguments) {
            if (schemaSnapshot == null) {
                return mapOf("warning", "当前没有数据库结构可用");
            }
            String filter = Jsons.asString(arguments.get("tableFilter")).toLowerCase();
            List<Map<String, Object>> tables = new ArrayList<Map<String, Object>>();
            for (TableSchema table : schemaSnapshot.getTables()) {
                if (!filter.isEmpty() && !table.getTableName().toLowerCase().contains(filter)) {
                    continue;
                }
                Map<String, Object> tableMap = new LinkedHashMap<String, Object>();
                tableMap.put("tableName", table.getTableName());
                List<Map<String, Object>> columns = new ArrayList<Map<String, Object>>();
                for (SchemaColumn column : table.getColumns()) {
                    Map<String, Object> columnMap = new LinkedHashMap<String, Object>();
                    columnMap.put("name", column.getName());
                    columnMap.put("type", column.getDatabaseTypeName());
                    columnMap.put("nullable", column.isNullable());
                    columns.add(columnMap);
                }
                tableMap.put("columns", columns);
                tables.add(tableMap);
            }
            return mapOf("tables", tables);
        }
    }

    private final class QueryDbReadonlyTool implements AgentTool {
        @Override
        public String getName() {
            return "query_db_readonly";
        }

        @Override
        public String getDescription() {
            return "执行只读 SQL 查询，禁止任何写操作";
        }

        @Override
        public Map<String, Object> getParametersSchema() {
            Map<String, Object> properties = new LinkedHashMap<String, Object>();
            properties.put("sql", stringSchema("只允许 SELECT/WITH"));
            return schemaObject(properties, Arrays.asList("sql"));
        }

        @Override
        public Object execute(Map<String, Object> arguments) throws Exception {
            if (datasourceConfig == null) {
                return mapOf("warning", "当前没有数据库连接");
            }
            if (sqlQueryCount >= aiAgentConfig.getMaxSqlQueries()) {
                String message = "SQL 查询次数已达上限(" + aiAgentConfig.getMaxSqlQueries() + ")";
                log("sql", message);
                return limitExceeded("sql", message, aiAgentConfig.getMaxSqlQueries());
            }
            sqlQueryCount++;
            ReadonlySqlResult result = sqlExecutor.execute(
                datasourceConfig,
                new ReadonlySqlRequest(Jsons.asString(arguments.get("sql")), 50)
            );
            sqlResults.add(result);
            log("sql", result.getSql());
            return mapOf(
                "columns", result.getColumns(),
                "rows", result.getRows(),
                "truncated", result.isTruncated()
            );
        }
    }

    private final class SendHttpRequestTool implements AgentTool {
        @Override
        public String getName() {
            return "send_http_request";
        }

        @Override
        public String getDescription() {
            return "发送 HTTP 请求测试接口";
        }

        @Override
        public Map<String, Object> getParametersSchema() {
            Map<String, Object> properties = new LinkedHashMap<String, Object>();
            properties.put("method", stringSchema("HTTP method"));
            properties.put("path", stringSchema("请求路径"));
            properties.put("headers", objectSchema("请求头对象"));
            properties.put("query", objectSchema("查询参数对象"));
            properties.put("body", objectSchema("请求体对象，允许 JSON 对象或字符串"));
            return schemaObject(properties, Arrays.asList("method", "path"));
        }

        @Override
        public Object execute(Map<String, Object> arguments) throws Exception {
            if (httpRequestCount >= aiAgentConfig.getMaxHttpRequests()) {
                String message = "HTTP 请求次数已达上限(" + aiAgentConfig.getMaxHttpRequests() + ")";
                log("http", message);
                return limitExceeded("http", message, aiAgentConfig.getMaxHttpRequests());
            }
            httpRequestCount++;

            Map<String, String> headers = toStringMap(Jsons.asObject(arguments.get("headers")));
            Map<String, Object> query = Jsons.asObject(arguments.get("query"));
            Object bodyValue = arguments.get("body");
            String body = bodyValue instanceof Map || bodyValue instanceof List ? Jsons.stringify(bodyValue) : Jsons.asString(bodyValue);
            try {
                HttpTestResponse response = httpExecutor.execute(
                    endpointTestConfig,
                    Jsons.asString(arguments.get("method")),
                    Jsons.asString(arguments.get("path")),
                    headers,
                    query,
                    body
                );
                return recordHttpResponse(response);
            } catch (Exception exception) {
                if (isConnectionRefused(exception)) {
                    String method = Jsons.asString(arguments.get("method"));
                    String path = Jsons.asString(arguments.get("path"));
                    String baseUrl = endpointTestConfig.getBaseUrl();
                    String message = "接口请求失败，目标服务拒绝连接。请确认应用已启动，且 Base URL 可访问: "
                        + baseUrl + path;
                    findings.add(new AgentFinding(
                        "ERROR",
                        "接口服务不可达",
                        method + " " + path + " -> Connection refused"
                    ));
                    log("http", "连接失败: " + method + " " + path + " -> Connection refused");
                    throw new AgentTerminationException(message);
                }
                throw exception;
            }
        }
    }

    private final class CreateTempSpreadsheetFileTool implements AgentTool {
        @Override
        public String getName() {
            return "create_temp_spreadsheet_file";
        }

        @Override
        public String getDescription() {
            return "创建临时 CSV/XLSX 文件，适合导入接口测试";
        }

        @Override
        public Map<String, Object> getParametersSchema() {
            Map<String, Object> rowItem = new LinkedHashMap<String, Object>();
            rowItem.put("type", "array");
            rowItem.put("items", new LinkedHashMap<String, Object>());

            Map<String, Object> properties = new LinkedHashMap<String, Object>();
            properties.put("format", stringSchema("csv 或 xlsx"));
            properties.put("fileName", stringSchema("可选，自定义文件名"));
            properties.put("columns", arraySchema("表头列名数组", stringSchema("列名")));
            properties.put("rows", arraySchema("表格数据，按行传二维数组", rowItem));
            return schemaObject(properties, Arrays.asList("format", "columns", "rows"));
        }

        @Override
        public Object execute(Map<String, Object> arguments) throws Exception {
            String format = normalizeSpreadsheetFormat(Jsons.asString(arguments.get("format")));
            List<String> columns = toStringList(arguments.get("columns"));
            List<List<Object>> rows = toObjectMatrix(arguments.get("rows"));
            String requestedFileName = Jsons.asString(arguments.get("fileName"));
            String fileName = buildSpreadsheetFileName(requestedFileName, format);
            Path dir = ensureTempArtifactDir();
            Path path = dir.resolve(fileName);
            SpreadsheetFileSupport.write(path, format, columns, rows);
            TempArtifact artifact = storeArtifact(path, format, "spreadsheet", fileName);
            log("file", "已生成临时" + format.toUpperCase(Locale.ROOT) + "文件: " + fileName);
            return mapOf(
                "fileId", artifact.id,
                "fileName", artifact.fileName,
                "format", artifact.format,
                "absolutePath", artifact.path.toAbsolutePath().toString(),
                "size", Files.size(artifact.path)
            );
        }
    }

    private final class SendHttpMultipartRequestTool implements AgentTool {
        @Override
        public String getName() {
            return "send_http_multipart_request";
        }

        @Override
        public String getDescription() {
            return "发送 multipart/form-data 请求，支持文本字段和文件字段";
        }

        @Override
        public Map<String, Object> getParametersSchema() {
            Map<String, Object> filePartProperties = new LinkedHashMap<String, Object>();
            filePartProperties.put("fieldName", stringSchema("multipart 文件字段名"));
            filePartProperties.put("fileId", stringSchema("通过 create_temp_spreadsheet_file 或 save_last_http_response_to_file 返回的 fileId"));
            filePartProperties.put("path", stringSchema("也可直接传绝对路径"));
            filePartProperties.put("fileName", stringSchema("可选，自定义上传文件名"));
            filePartProperties.put("contentType", stringSchema("可选，默认按扩展名推断"));
            Map<String, Object> fileItemSchema = schemaObject(filePartProperties, Arrays.asList("fieldName"));

            Map<String, Object> properties = new LinkedHashMap<String, Object>();
            properties.put("method", stringSchema("HTTP method"));
            properties.put("path", stringSchema("请求路径"));
            properties.put("headers", objectSchema("请求头对象"));
            properties.put("query", objectSchema("查询参数对象"));
            properties.put("textParts", objectSchema("普通文本字段对象"));
            properties.put("fileParts", arraySchema("文件字段数组", fileItemSchema));
            return schemaObject(properties, Arrays.asList("method", "path"));
        }

        @Override
        public Object execute(Map<String, Object> arguments) throws Exception {
            if (httpRequestCount >= aiAgentConfig.getMaxHttpRequests()) {
                String message = "HTTP 请求次数已达上限(" + aiAgentConfig.getMaxHttpRequests() + ")";
                log("http", message);
                return limitExceeded("http", message, aiAgentConfig.getMaxHttpRequests());
            }
            httpRequestCount++;

            Map<String, String> headers = toStringMap(Jsons.asObject(arguments.get("headers")));
            Map<String, Object> query = Jsons.asObject(arguments.get("query"));
            Map<String, String> textParts = toStringMap(Jsons.asObject(arguments.get("textParts")));
            List<HttpMultipartFilePart> fileParts = resolveMultipartFileParts(arguments.get("fileParts"));
            try {
                HttpTestResponse response = httpExecutor.executeMultipart(
                    endpointTestConfig,
                    Jsons.asString(arguments.get("method")),
                    Jsons.asString(arguments.get("path")),
                    headers,
                    query,
                    textParts,
                    fileParts
                );
                return recordHttpResponse(response);
            } catch (Exception exception) {
                if (isConnectionRefused(exception)) {
                    String method = Jsons.asString(arguments.get("method"));
                    String path = Jsons.asString(arguments.get("path"));
                    String baseUrl = endpointTestConfig.getBaseUrl();
                    String message = "接口请求失败，目标服务拒绝连接。请确认应用已启动，且 Base URL 可访问: "
                        + baseUrl + path;
                    findings.add(new AgentFinding(
                        "ERROR",
                        "接口服务不可达",
                        method + " " + path + " -> Connection refused"
                    ));
                    log("http", "连接失败: " + method + " " + path + " -> Connection refused");
                    throw new AgentTerminationException(message);
                }
                throw exception;
            }
        }
    }

    private final class SaveLastHttpResponseToFileTool implements AgentTool {
        @Override
        public String getName() {
            return "save_last_http_response_to_file";
        }

        @Override
        public String getDescription() {
            return "将最近一次 HTTP 响应保存为临时文件，适合导出接口测试";
        }

        @Override
        public Map<String, Object> getParametersSchema() {
            Map<String, Object> properties = new LinkedHashMap<String, Object>();
            properties.put("fileName", stringSchema("可选，自定义保存文件名"));
            return schemaObject(properties, new ArrayList<String>());
        }

        @Override
        public Object execute(Map<String, Object> arguments) throws Exception {
            if (lastHttpResponse == null) {
                return mapOf("warning", "当前没有可保存的 HTTP 响应");
            }
            byte[] bodyBytes = lastHttpResponse.getBodyBytes();
            if (bodyBytes == null || bodyBytes.length == 0) {
                return mapOf("warning", "最近一次 HTTP 响应体为空");
            }
            String contentType = normalizeHeaderValue(firstHeaderValue(lastHttpResponse.getHeaders(), "Content-Type"));
            String fileName = Jsons.asString(arguments.get("fileName"));
            if (fileName.isEmpty()) {
                fileName = suggestResponseFileName(lastHttpResponse);
            }
            Path dir = ensureTempArtifactDir();
            Path path = dir.resolve(fileName);
            Files.write(path, bodyBytes);
            TempArtifact artifact = storeArtifact(path, detectArtifactFormat(path, contentType), "http_response", fileName);
            log("file", "已保存最近一次 HTTP 响应到临时文件: " + fileName);
            return mapOf(
                "fileId", artifact.id,
                "fileName", artifact.fileName,
                "format", artifact.format,
                "contentType", contentType,
                "absolutePath", artifact.path.toAbsolutePath().toString(),
                "size", bodyBytes.length
            );
        }
    }

    private final class ReadSpreadsheetFileTool implements AgentTool {
        @Override
        public String getName() {
            return "read_spreadsheet_file";
        }

        @Override
        public String getDescription() {
            return "读取 CSV/XLSX 文件内容，返回表头和样例行";
        }

        @Override
        public Map<String, Object> getParametersSchema() {
            Map<String, Object> properties = new LinkedHashMap<String, Object>();
            properties.put("fileId", stringSchema("优先使用 fileId"));
            properties.put("path", stringSchema("也可直接传绝对路径"));
            properties.put("maxRows", integerSchema("最多读取多少行数据，默认 20"));
            return schemaObject(properties, new ArrayList<String>());
        }

        @Override
        public Object execute(Map<String, Object> arguments) throws Exception {
            Path path = resolveArtifactPath(Jsons.asString(arguments.get("fileId")), Jsons.asString(arguments.get("path")));
            int maxRows = parsePositiveInt(arguments.get("maxRows"), 20);
            SpreadsheetFileSupport.SpreadsheetData data = SpreadsheetFileSupport.read(path, maxRows);
            log("file", "已读取表格文件: " + path.getFileName());
            return mapOf(
                "format", data.getFormat(),
                "columns", data.getColumns(),
                "rows", data.getRows(),
                "truncated", data.isTruncated(),
                "absolutePath", path.toAbsolutePath().toString()
            );
        }
    }

    private final class AssertLastHttpResponseTool implements AgentTool {
        @Override
        public String getName() {
            return "assert_last_http_response";
        }

        @Override
        public String getDescription() {
            return "校验最近一次 HTTP 响应的状态码、附件响应头和关键 Header";
        }

        @Override
        public Map<String, Object> getParametersSchema() {
            Map<String, Object> properties = new LinkedHashMap<String, Object>();
            properties.put("expectedStatus", integerSchema("可选，期望状态码"));
            properties.put("requireAttachment", stringSchema("true/false，是否要求为附件下载响应"));
            properties.put("requiredHeaders", objectSchema("要求命中的响应头，value 为包含匹配文本"));
            properties.put("bodyContains", stringSchema("可选，要求响应体包含的文本"));
            return schemaObject(properties, new ArrayList<String>());
        }

        @Override
        public Object execute(Map<String, Object> arguments) {
            if (lastHttpResponse == null) {
                return mapOf("warning", "当前没有可校验的 HTTP 响应");
            }
            List<String> mismatches = new ArrayList<String>();
            Integer expectedStatus = parseNullableInt(arguments.get("expectedStatus"));
            if (expectedStatus != null && lastHttpResponse.getStatusCode() != expectedStatus.intValue()) {
                mismatches.add("状态码不匹配: expected=" + expectedStatus + ", actual=" + lastHttpResponse.getStatusCode());
            }

            String requireAttachment = Jsons.asString(arguments.get("requireAttachment")).trim().toLowerCase(Locale.ROOT);
            String contentDisposition = firstHeaderValue(lastHttpResponse.getHeaders(), "Content-Disposition");
            boolean attachment = contentDisposition.toLowerCase(Locale.ROOT).contains("attachment");
            if ("true".equals(requireAttachment) && !attachment) {
                mismatches.add("响应不是附件下载: Content-Disposition=" + contentDisposition);
            } else if ("false".equals(requireAttachment) && attachment) {
                mismatches.add("响应意外为附件下载: Content-Disposition=" + contentDisposition);
            }

            Map<String, Object> requiredHeaders = Jsons.asObject(arguments.get("requiredHeaders"));
            for (Map.Entry<String, Object> entry : requiredHeaders.entrySet()) {
                String actual = firstHeaderValue(lastHttpResponse.getHeaders(), entry.getKey());
                String expectedContains = entry.getValue() == null ? "" : String.valueOf(entry.getValue());
                if (actual.isEmpty()) {
                    mismatches.add("缺少响应头: " + entry.getKey());
                } else if (!expectedContains.isEmpty()
                    && !actual.toLowerCase(Locale.ROOT).contains(expectedContains.toLowerCase(Locale.ROOT))) {
                    mismatches.add("响应头不匹配: " + entry.getKey() + ", expected contains=" + expectedContains + ", actual=" + actual);
                }
            }

            String bodyContains = Jsons.asString(arguments.get("bodyContains"));
            if (!isBlank(bodyContains)) {
                String actualBody = lastHttpResponse.getBody();
                if (actualBody == null || !actualBody.contains(bodyContains)) {
                    mismatches.add("响应体未包含指定文本: " + bodyContains);
                }
            }

            return mapOf(
                "passed", mismatches.isEmpty(),
                "mismatches", mismatches,
                "actualStatus", lastHttpResponse.getStatusCode(),
                "actualHeaders", lastHttpResponse.getHeaders(),
                "contentDisposition", contentDisposition,
                "binaryResponse", isBinaryResponse(lastHttpResponse, firstHeaderValue(lastHttpResponse.getHeaders(), "Content-Type"))
            );
        }
    }

    private final class AssertSpreadsheetContentTool implements AgentTool {
        @Override
        public String getName() {
            return "assert_spreadsheet_content";
        }

        @Override
        public String getDescription() {
            return "校验 CSV/XLSX 的表头、行数以及关键行是否存在";
        }

        @Override
        public Map<String, Object> getParametersSchema() {
            Map<String, Object> rowMapItem = new LinkedHashMap<String, Object>();
            rowMapItem.put("type", "object");

            Map<String, Object> properties = new LinkedHashMap<String, Object>();
            properties.put("fileId", stringSchema("优先使用 fileId"));
            properties.put("path", stringSchema("也可直接传绝对路径"));
            properties.put("requiredColumns", arraySchema("必须包含的列名", stringSchema("列名")));
            properties.put("exactColumns", arraySchema("若传入则要求表头完全一致", stringSchema("列名")));
            properties.put("minRows", integerSchema("最少数据行数"));
            properties.put("maxRows", integerSchema("最多数据行数"));
            properties.put("exactRowCount", integerSchema("精确行数"));
            properties.put("expectedRows", arraySchema("期望存在的关键行，推荐传对象数组，key 为列名", rowMapItem));
            return schemaObject(properties, new ArrayList<String>());
        }

        @Override
        public Object execute(Map<String, Object> arguments) throws Exception {
            Path path = resolveArtifactPath(Jsons.asString(arguments.get("fileId")), Jsons.asString(arguments.get("path")));
            SpreadsheetFileSupport.SpreadsheetData data = SpreadsheetFileSupport.read(path, 500);
            List<String> actualColumns = data.getColumns();
            List<List<String>> actualRows = data.getRows();
            List<String> mismatches = new ArrayList<String>();

            List<String> requiredColumns = toStringList(arguments.get("requiredColumns"));
            for (String column : requiredColumns) {
                if (!containsIgnoreCase(actualColumns, column)) {
                    mismatches.add("缺少表头列: " + column);
                }
            }

            List<String> exactColumns = toStringList(arguments.get("exactColumns"));
            if (!exactColumns.isEmpty() && !sameColumns(actualColumns, exactColumns)) {
                mismatches.add("表头不一致: expected=" + exactColumns + ", actual=" + actualColumns);
            }

            Integer minRows = parseNullableInt(arguments.get("minRows"));
            Integer maxRows = parseNullableInt(arguments.get("maxRows"));
            Integer exactRowCount = parseNullableInt(arguments.get("exactRowCount"));
            int rowCount = actualRows.size();
            if (exactRowCount != null && rowCount != exactRowCount.intValue()) {
                mismatches.add("数据行数不一致: expected=" + exactRowCount + ", actual=" + rowCount);
            } else {
                if (minRows != null && rowCount < minRows.intValue()) {
                    mismatches.add("数据行数过少: min=" + minRows + ", actual=" + rowCount);
                }
                if (maxRows != null && rowCount > maxRows.intValue()) {
                    mismatches.add("数据行数过多: max=" + maxRows + ", actual=" + rowCount);
                }
            }

            List<Object> expectedRows = Jsons.asArray(arguments.get("expectedRows"));
            List<Object> missingRows = new ArrayList<Object>();
            for (Object expectedRow : expectedRows) {
                if (!rowExists(actualColumns, actualRows, expectedRow)) {
                    missingRows.add(expectedRow);
                }
            }
            if (!missingRows.isEmpty()) {
                mismatches.add("缺少关键数据行: " + Jsons.stringify(missingRows));
            }

            return mapOf(
                "passed", mismatches.isEmpty(),
                "format", data.getFormat(),
                "columns", actualColumns,
                "rowCount", rowCount,
                "mismatches", mismatches,
                "missingRows", missingRows,
                "sampleRows", buildSampleRows(actualColumns, actualRows, 10),
                "truncated", data.isTruncated()
            );
        }
    }

    private final class CompareSpreadsheetWithSqlResultTool implements AgentTool {
        @Override
        public String getName() {
            return "compare_spreadsheet_with_sql_result";
        }

        @Override
        public String getDescription() {
            return "将 CSV/XLSX 与最近一次或指定次 SQL 查询结果进行对比，适合导出接口校验";
        }

        @Override
        public Map<String, Object> getParametersSchema() {
            Map<String, Object> properties = new LinkedHashMap<String, Object>();
            properties.put("fileId", stringSchema("优先使用 fileId"));
            properties.put("path", stringSchema("也可直接传绝对路径"));
            properties.put("sqlIndex", integerSchema("从 1 开始；为空则默认最近一次 SQL"));
            properties.put("columnMapping", objectSchema("列映射，key=表格列名，value=SQL列名"));
            properties.put("compareColumns", arraySchema("指定参与比对的表格列名；为空则自动推断", stringSchema("列名")));
            properties.put("ignoreColumns", arraySchema("忽略的表格列名", stringSchema("列名")));
            properties.put("autoIgnoreAuditColumns", stringSchema("true/false，默认 true，自动忽略 createTime/updateTime 等审计列"));
            properties.put("ignoreExtraSpreadsheetRows", stringSchema("true/false，是否忽略表格多出的行"));
            properties.put("ignoreExtraSqlRows", stringSchema("true/false，是否忽略 SQL 多出的行"));
            properties.put("trimWhitespace", stringSchema("true/false，默认 true"));
            properties.put("normalizeNumbers", stringSchema("true/false，默认 true，数字统一格式"));
            properties.put("normalizeDateTimes", stringSchema("true/false，默认 true，时间字符串统一格式"));
            properties.put("caseInsensitive", stringSchema("true/false，默认 false"));
            properties.put("nullEqualsEmpty", stringSchema("true/false，默认 true"));
            properties.put("maxMismatches", integerSchema("返回的最多差异条数，默认 20"));
            return schemaObject(properties, new ArrayList<String>());
        }

        @Override
        public Object execute(Map<String, Object> arguments) throws Exception {
            if (sqlResults.isEmpty()) {
                return mapOf("warning", "当前没有可对比的 SQL 结果，请先执行 query_db_readonly");
            }
            Path path = resolveArtifactPath(Jsons.asString(arguments.get("fileId")), Jsons.asString(arguments.get("path")));
            SpreadsheetFileSupport.SpreadsheetData data = SpreadsheetFileSupport.read(path, 5000);
            ReadonlySqlResult sqlResult = resolveSqlResult(arguments.get("sqlIndex"));
            Map<String, String> columnMapping = toStringMap(Jsons.asObject(arguments.get("columnMapping")));
            List<String> compareColumns = toStringList(arguments.get("compareColumns"));
            List<String> ignoreColumns = toStringList(arguments.get("ignoreColumns"));
            CompareOptions compareOptions = buildCompareOptions(arguments);
            boolean ignoreExtraSpreadsheetRows = parseBoolean(arguments.get("ignoreExtraSpreadsheetRows"), false);
            boolean ignoreExtraSqlRows = parseBoolean(arguments.get("ignoreExtraSqlRows"), false);
            int maxMismatches = parsePositiveInt(arguments.get("maxMismatches"), 20);

            List<String> spreadsheetColumns = data.getColumns();
            List<String> sqlColumns = sqlResult.getColumns();
            List<String> effectiveSpreadsheetColumns = resolveEffectiveSpreadsheetColumns(
                spreadsheetColumns,
                sqlColumns,
                columnMapping,
                compareColumns,
                ignoreColumns,
                compareOptions.autoIgnoreAuditColumns
            );
            List<String> columnIssues = validateCompareColumns(effectiveSpreadsheetColumns, spreadsheetColumns, sqlColumns, columnMapping);
            if (!columnIssues.isEmpty()) {
                return mapOf(
                    "passed", false,
                    "columnIssues", columnIssues,
                    "spreadsheetColumns", spreadsheetColumns,
                    "sqlColumns", sqlColumns
                );
            }

            List<String> comparedSqlColumns = mapToSqlColumns(effectiveSpreadsheetColumns, columnMapping);
            List<Map<String, String>> spreadsheetRows = buildSpreadsheetComparableRows(
                data.getRows(),
                spreadsheetColumns,
                effectiveSpreadsheetColumns,
                compareOptions
            );
            List<Map<String, String>> sqlRows = buildSqlComparableRows(
                sqlResult.getRows(),
                effectiveSpreadsheetColumns,
                comparedSqlColumns,
                compareOptions
            );

            List<String> spreadsheetSignatures = buildComparableSignatures(spreadsheetRows, effectiveSpreadsheetColumns);
            List<String> sqlSignatures = buildComparableSignatures(sqlRows, effectiveSpreadsheetColumns);
            List<Map<String, String>> missingInSpreadsheet = new ArrayList<Map<String, String>>();
            List<Map<String, String>> missingInSql = new ArrayList<Map<String, String>>();

            collectRowDifferences(sqlRows, sqlSignatures, spreadsheetSignatures, missingInSpreadsheet, maxMismatches);
            collectRowDifferences(spreadsheetRows, spreadsheetSignatures, sqlSignatures, missingInSql, maxMismatches);

            boolean spreadsheetOk = ignoreExtraSpreadsheetRows || missingInSql.isEmpty();
            boolean sqlOk = ignoreExtraSqlRows || missingInSpreadsheet.isEmpty();
            boolean passed = spreadsheetOk && sqlOk;

            List<String> mismatches = new ArrayList<String>();
            if (!ignoreExtraSqlRows && !missingInSpreadsheet.isEmpty()) {
                mismatches.add("表格缺少 SQL 结果中的 " + missingInSpreadsheet.size() + " 行");
            }
            if (!ignoreExtraSpreadsheetRows && !missingInSql.isEmpty()) {
                mismatches.add("表格多出 SQL 结果中不存在的 " + missingInSql.size() + " 行");
            }

            log("compare", "表格与 SQL 对比完成: passed=" + passed
                + ", spreadsheetRows=" + spreadsheetRows.size()
                + ", sqlRows=" + sqlRows.size());
            return mapOf(
                "passed", passed,
                "compareColumns", effectiveSpreadsheetColumns,
                "sqlColumns", comparedSqlColumns,
                "ignoredColumns", resolveIgnoredColumns(spreadsheetColumns, effectiveSpreadsheetColumns),
                "compareOptions", compareOptions.toMap(),
                "spreadsheetRowCount", spreadsheetRows.size(),
                "sqlRowCount", sqlRows.size(),
                "mismatches", mismatches,
                "missingInSpreadsheet", missingInSpreadsheet,
                "missingInSql", missingInSql,
                "spreadsheetSample", limitRowMaps(spreadsheetRows, 10),
                "sqlSample", limitRowMaps(sqlRows, 10),
                "truncated", data.isTruncated() || sqlResult.isTruncated()
            );
        }
    }

    private final class CompareImportRowsWithSqlResultTool implements AgentTool {
        @Override
        public String getName() {
            return "compare_import_rows_with_sql_result";
        }

        @Override
        public String getDescription() {
            return "按关键列将导入文件行与 SQL 结果进行匹配，校验导入后是否真正落库";
        }

        @Override
        public Map<String, Object> getParametersSchema() {
            Map<String, Object> properties = new LinkedHashMap<String, Object>();
            properties.put("fileId", stringSchema("优先使用 fileId"));
            properties.put("path", stringSchema("也可直接传绝对路径"));
            properties.put("sqlIndex", integerSchema("从 1 开始；为空则默认最近一次 SQL"));
            properties.put("keyColumns", arraySchema("用于匹配导入行和 SQL 行的关键列，必填", stringSchema("列名")));
            properties.put("columnMapping", objectSchema("列映射，key=表格列名，value=SQL列名"));
            properties.put("compareColumns", arraySchema("需要比对值的列；为空则默认使用 keyColumns 之外的交集列", stringSchema("列名")));
            properties.put("ignoreColumns", arraySchema("忽略的表格列名", stringSchema("列名")));
            properties.put("autoIgnoreAuditColumns", stringSchema("true/false，默认 true"));
            properties.put("trimWhitespace", stringSchema("true/false，默认 true"));
            properties.put("normalizeNumbers", stringSchema("true/false，默认 true"));
            properties.put("normalizeDateTimes", stringSchema("true/false，默认 true"));
            properties.put("caseInsensitive", stringSchema("true/false，默认 false"));
            properties.put("nullEqualsEmpty", stringSchema("true/false，默认 true"));
            properties.put("requireAllImportRowsMatched", stringSchema("true/false，默认 true"));
            properties.put("maxMismatches", integerSchema("返回的最多差异条数，默认 20"));
            return schemaObject(properties, Arrays.asList("keyColumns"));
        }

        @Override
        public Object execute(Map<String, Object> arguments) throws Exception {
            if (sqlResults.isEmpty()) {
                return mapOf("warning", "当前没有可对比的 SQL 结果，请先执行 query_db_readonly");
            }
            Path path = resolveArtifactPath(Jsons.asString(arguments.get("fileId")), Jsons.asString(arguments.get("path")));
            SpreadsheetFileSupport.SpreadsheetData data = SpreadsheetFileSupport.read(path, 5000);
            ReadonlySqlResult sqlResult = resolveSqlResult(arguments.get("sqlIndex"));
            Map<String, String> columnMapping = toStringMap(Jsons.asObject(arguments.get("columnMapping")));
            List<String> keyColumns = toStringList(arguments.get("keyColumns"));
            List<String> compareColumns = toStringList(arguments.get("compareColumns"));
            List<String> ignoreColumns = toStringList(arguments.get("ignoreColumns"));
            CompareOptions compareOptions = buildCompareOptions(arguments);
            boolean requireAllImportRowsMatched = parseBoolean(arguments.get("requireAllImportRowsMatched"), true);
            int maxMismatches = parsePositiveInt(arguments.get("maxMismatches"), 20);

            List<String> spreadsheetColumns = data.getColumns();
            List<String> sqlColumns = sqlResult.getColumns();
            List<String> effectiveKeyColumns = filterIgnoredColumns(keyColumns, ignoreColumns, compareOptions.autoIgnoreAuditColumns);
            List<String> valueColumns = resolveImportCompareColumns(
                spreadsheetColumns,
                sqlColumns,
                effectiveKeyColumns,
                columnMapping,
                compareColumns,
                ignoreColumns,
                compareOptions.autoIgnoreAuditColumns
            );

            List<String> issues = new ArrayList<String>();
            issues.addAll(validateCompareColumns(effectiveKeyColumns, spreadsheetColumns, sqlColumns, columnMapping));
            issues.addAll(validateCompareColumns(valueColumns, spreadsheetColumns, sqlColumns, columnMapping));
            if (effectiveKeyColumns.isEmpty()) {
                issues.add("关键列不能为空，过滤后没有可用 keyColumns");
            }
            if (!issues.isEmpty()) {
                return mapOf(
                    "passed", false,
                    "issues", issues,
                    "spreadsheetColumns", spreadsheetColumns,
                    "sqlColumns", sqlColumns
                );
            }

            List<String> sqlKeyColumns = mapToSqlColumns(effectiveKeyColumns, columnMapping);
            List<String> sqlValueColumns = mapToSqlColumns(valueColumns, columnMapping);
            List<Map<String, String>> importRows = buildSpreadsheetComparableRows(
                data.getRows(),
                spreadsheetColumns,
                combineColumns(effectiveKeyColumns, valueColumns),
                compareOptions
            );
            List<Map<String, String>> sqlRows = buildSqlComparableRows(
                sqlResult.getRows(),
                combineColumns(effectiveKeyColumns, valueColumns),
                combineColumns(sqlKeyColumns, sqlValueColumns),
                compareOptions
            );

            MatchSummary summary = compareImportRows(importRows, sqlRows, effectiveKeyColumns, valueColumns, maxMismatches);
            boolean passed = (!requireAllImportRowsMatched || summary.missingImportRows.isEmpty())
                && summary.valueMismatches.isEmpty();

            log("compare", "导入行与 SQL 对比完成: passed=" + passed
                + ", importRows=" + importRows.size()
                + ", sqlRows=" + sqlRows.size()
                + ", missing=" + summary.missingImportRows.size()
                + ", valueMismatches=" + summary.valueMismatches.size());
            return mapOf(
                "passed", passed,
                "keyColumns", effectiveKeyColumns,
                "compareColumns", valueColumns,
                "sqlKeyColumns", sqlKeyColumns,
                "sqlCompareColumns", sqlValueColumns,
                "compareOptions", compareOptions.toMap(),
                "importRowCount", importRows.size(),
                "sqlRowCount", sqlRows.size(),
                "missingImportRows", summary.missingImportRows,
                "valueMismatches", summary.valueMismatches,
                "matchedRowCount", summary.matchedRowCount,
                "importSample", limitRowMaps(importRows, 10),
                "sqlSample", limitRowMaps(sqlRows, 10),
                "truncated", data.isTruncated() || sqlResult.isTruncated()
            );
        }
    }

    private final class RecordFindingTool implements AgentTool {
        @Override
        public String getName() {
            return "record_finding";
        }

        @Override
        public String getDescription() {
            return "记录一个结构化测试发现";
        }

        @Override
        public Map<String, Object> getParametersSchema() {
            Map<String, Object> properties = new LinkedHashMap<String, Object>();
            properties.put("severity", stringSchema("INFO/WARN/ERROR"));
            properties.put("title", stringSchema("问题标题"));
            properties.put("evidence", stringSchema("证据"));
            return schemaObject(properties, Arrays.asList("severity", "title", "evidence"));
        }

        @Override
        public Object execute(Map<String, Object> arguments) {
            AgentFinding finding = new AgentFinding(
                Jsons.asString(arguments.get("severity")),
                Jsons.asString(arguments.get("title")),
                Jsons.asString(arguments.get("evidence"))
            );
            findings.add(finding);
            log("finding", finding.getSeverity() + " " + finding.getTitle());
            return mapOf("saved", true);
        }
    }

    private Map<String, String> toStringMap(Map<String, Object> input) {
        Map<String, String> output = new LinkedHashMap<String, String>();
        if (input == null) {
            return output;
        }
        for (Map.Entry<String, Object> entry : input.entrySet()) {
            output.put(entry.getKey(), entry.getValue() == null ? "" : String.valueOf(entry.getValue()));
        }
        return output;
    }

    private List<String> toStringList(Object raw) {
        List<String> values = new ArrayList<String>();
        if (!(raw instanceof List)) {
            return values;
        }
        for (Object item : (List<?>) raw) {
            values.add(item == null ? "" : String.valueOf(item));
        }
        return values;
    }

    private List<List<Object>> toObjectMatrix(Object raw) {
        List<List<Object>> matrix = new ArrayList<List<Object>>();
        if (!(raw instanceof List)) {
            return matrix;
        }
        for (Object row : (List<?>) raw) {
            List<Object> rowValues = new ArrayList<Object>();
            if (row instanceof List) {
                rowValues.addAll((List<?>) row);
            }
            matrix.add(rowValues);
        }
        return matrix;
    }

    private Object recordHttpResponse(HttpTestResponse response) {
        lastHttpResponse = response;
        httpResponses.add(response);
        log("http", response.getRequest().getMethod() + " " + response.getRequest().getUrl() + " -> " + response.getStatusCode());
        String contentType = normalizeHeaderValue(firstHeaderValue(response.getHeaders(), "Content-Type"));
        boolean binary = isBinaryResponse(response, contentType);
        Map<String, Object> result = mapOf(
            "statusCode", response.getStatusCode(),
            "headers", response.getHeaders(),
            "contentType", contentType,
            "binaryResponse", binary,
            "body", binary ? "<binary response>" : response.getBody()
        );
        if (binary) {
            result.put("suggestedFileName", suggestResponseFileName(response));
            result.put("size", response.getBodyBytes().length);
        }
        return result;
    }

    private List<HttpMultipartFilePart> resolveMultipartFileParts(Object raw) throws Exception {
        List<HttpMultipartFilePart> fileParts = new ArrayList<HttpMultipartFilePart>();
        if (!(raw instanceof List)) {
            return fileParts;
        }
        for (Object item : (List<?>) raw) {
            Map<String, Object> map = Jsons.asObject(item);
            String fieldName = Jsons.asString(map.get("fieldName"));
            if (fieldName.isEmpty()) {
                continue;
            }
            Path path = resolveArtifactPath(Jsons.asString(map.get("fileId")), Jsons.asString(map.get("path")));
            String fileName = Jsons.asString(map.get("fileName"));
            if (fileName.isEmpty()) {
                fileName = path.getFileName() == null ? "upload.bin" : path.getFileName().toString();
            }
            String contentType = Jsons.asString(map.get("contentType"));
            if (contentType.isEmpty()) {
                contentType = guessContentType(fileName);
            }
            fileParts.add(new HttpMultipartFilePart(fieldName, fileName, contentType, Files.readAllBytes(path)));
        }
        return fileParts;
    }

    private Path ensureTempArtifactDir() throws Exception {
        if (tempArtifactDir == null) {
            tempArtifactDir = Files.createTempDirectory("aitest-agent-");
        }
        return tempArtifactDir;
    }

    private TempArtifact storeArtifact(Path path, String format, String type, String fileName) {
        TempArtifact artifact = new TempArtifact(
            UUID.randomUUID().toString().replace("-", ""),
            path,
            format,
            type,
            fileName
        );
        artifacts.put(artifact.id, artifact);
        return artifact;
    }

    private Path resolveArtifactPath(String fileId, String absolutePath) throws Exception {
        if (!isBlank(fileId)) {
            TempArtifact artifact = artifacts.get(fileId);
            if (artifact == null) {
                throw new IllegalArgumentException("未找到 fileId 对应的临时文件: " + fileId);
            }
            return artifact.path;
        }
        if (isBlank(absolutePath)) {
            throw new IllegalArgumentException("缺少 fileId 或 path");
        }
        Path path = Paths.get(absolutePath);
        if (!Files.exists(path)) {
            throw new IllegalArgumentException("文件不存在: " + absolutePath);
        }
        return path;
    }

    private String normalizeSpreadsheetFormat(String format) {
        String normalized = format == null ? "" : format.trim().toLowerCase(Locale.ROOT);
        return "xlsx".equals(normalized) ? "xlsx" : "csv";
    }

    private String buildSpreadsheetFileName(String requestedFileName, String format) {
        String normalizedExtension = "." + format;
        String fileName = isBlank(requestedFileName)
            ? "ai-test-" + System.currentTimeMillis() + normalizedExtension
            : requestedFileName.trim();
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(normalizedExtension)) {
            fileName = fileName + normalizedExtension;
        }
        return fileName;
    }

    private String detectArtifactFormat(Path path, String contentType) throws Exception {
        if (!isBlank(contentType)) {
            String normalized = contentType.toLowerCase(Locale.ROOT);
            if (normalized.contains("spreadsheetml") || normalized.contains("application/vnd.ms-excel")) {
                return "xlsx";
            }
            if (normalized.contains("csv")) {
                return "csv";
            }
        }
        return SpreadsheetFileSupport.detectFormat(path);
    }

    private int parsePositiveInt(Object raw, int fallback) {
        if (raw == null) {
            return fallback;
        }
        try {
            int value = Integer.parseInt(String.valueOf(raw).trim());
            return value > 0 ? value : fallback;
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private Integer parseNullableInt(Object raw) {
        if (raw == null) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String firstHeaderValue(Map<String, List<String>> headers, String headerName) {
        if (headers == null || isBlank(headerName)) {
            return "";
        }
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (!headerName.equalsIgnoreCase(entry.getKey())) {
                continue;
            }
            List<String> values = entry.getValue();
            if (values == null || values.isEmpty()) {
                return "";
            }
            return values.get(0) == null ? "" : values.get(0);
        }
        return "";
    }

    private String normalizeHeaderValue(String value) {
        return value == null ? "" : value.trim();
    }

    private boolean isBinaryResponse(HttpTestResponse response, String contentType) {
        String normalized = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        String disposition = firstHeaderValue(response.getHeaders(), "Content-Disposition").toLowerCase(Locale.ROOT);
        if (disposition.contains("attachment")) {
            return true;
        }
        if (normalized.startsWith("text/")
            || normalized.contains("json")
            || normalized.contains("xml")
            || normalized.contains("yaml")
            || normalized.contains("javascript")
            || normalized.contains("csv")
            || normalized.contains("x-www-form-urlencoded")) {
            return false;
        }
        return normalized.startsWith("image/")
            || normalized.contains("application/pdf")
            || normalized.contains("application/octet-stream")
            || normalized.contains("application/zip")
            || normalized.contains("application/vnd")
            || looksLikeBinaryContent(response.getBodyBytes());
    }

    private boolean looksLikeBinaryContent(byte[] bodyBytes) {
        if (bodyBytes == null || bodyBytes.length == 0) {
            return false;
        }
        int sampleLength = Math.min(bodyBytes.length, 256);
        int suspicious = 0;
        for (int i = 0; i < sampleLength; i++) {
            int value = bodyBytes[i] & 0xFF;
            if (value == 0) {
                return true;
            }
            if (value < 0x09 || (value > 0x0D && value < 0x20)) {
                suspicious++;
            }
        }
        return suspicious > sampleLength / 10;
    }

    private String suggestResponseFileName(HttpTestResponse response) {
        String disposition = firstHeaderValue(response.getHeaders(), "Content-Disposition");
        String fileName = extractDispositionFileName(disposition);
        if (!fileName.isEmpty()) {
            return fileName;
        }
        String contentType = normalizeHeaderValue(firstHeaderValue(response.getHeaders(), "Content-Type"));
        String extension = extensionFromContentType(contentType);
        return "response-" + System.currentTimeMillis() + extension;
    }

    private String extractDispositionFileName(String contentDisposition) {
        String normalized = contentDisposition == null ? "" : contentDisposition;
        java.util.regex.Matcher encodedMatcher = java.util.regex.Pattern
            .compile("filename\\*=([^']*)''([^;]+)", java.util.regex.Pattern.CASE_INSENSITIVE)
            .matcher(normalized);
        if (encodedMatcher.find()) {
            return encodedMatcher.group(2).trim();
        }
        java.util.regex.Matcher plainMatcher = java.util.regex.Pattern
            .compile("filename=\"?([^\";]+)\"?", java.util.regex.Pattern.CASE_INSENSITIVE)
            .matcher(normalized);
        return plainMatcher.find() ? plainMatcher.group(1).trim() : "";
    }

    private String extensionFromContentType(String contentType) {
        String normalized = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        if (normalized.contains("csv")) {
            return ".csv";
        }
        if (normalized.contains("spreadsheetml") || normalized.contains("application/vnd.ms-excel")) {
            return ".xlsx";
        }
        if (normalized.contains("application/json")) {
            return ".json";
        }
        if (normalized.contains("xml")) {
            return ".xml";
        }
        if (normalized.contains("text/plain")) {
            return ".txt";
        }
        return ".bin";
    }

    private String guessContentType(String fileName) {
        String normalized = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        if (normalized.endsWith(".csv")) {
            return "text/csv";
        }
        if (normalized.endsWith(".xlsx")) {
            return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        }
        if (normalized.endsWith(".json")) {
            return "application/json";
        }
        if (normalized.endsWith(".xml")) {
            return "application/xml";
        }
        return "application/octet-stream";
    }

    private boolean containsIgnoreCase(List<String> values, String target) {
        if (values == null || target == null) {
            return false;
        }
        for (String value : values) {
            if (value != null && value.equalsIgnoreCase(target)) {
                return true;
            }
        }
        return false;
    }

    private boolean sameColumns(List<String> actual, List<String> expected) {
        if (actual == null) {
            return expected == null || expected.isEmpty();
        }
        if (expected == null) {
            return actual.isEmpty();
        }
        if (actual.size() != expected.size()) {
            return false;
        }
        for (int i = 0; i < actual.size(); i++) {
            String left = actual.get(i) == null ? "" : actual.get(i).trim();
            String right = expected.get(i) == null ? "" : expected.get(i).trim();
            if (!left.equalsIgnoreCase(right)) {
                return false;
            }
        }
        return true;
    }

    private boolean rowExists(List<String> columns, List<List<String>> actualRows, Object expectedRow) {
        if (expectedRow instanceof Map) {
            return rowMapExists(columns, actualRows, Jsons.asObject(expectedRow));
        }
        if (expectedRow instanceof List) {
            return rowArrayExists(actualRows, Jsons.asArray(expectedRow));
        }
        String expected = expectedRow == null ? "" : String.valueOf(expectedRow);
        for (List<String> actualRow : actualRows) {
            for (String cell : actualRow) {
                if (expected.equals(cell)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean rowMapExists(List<String> columns, List<List<String>> actualRows, Map<String, Object> expectedRow) {
        if (expectedRow == null || expectedRow.isEmpty()) {
            return true;
        }
        Map<String, Integer> columnIndex = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < columns.size(); i++) {
            columnIndex.put(columns.get(i).toLowerCase(Locale.ROOT), Integer.valueOf(i));
        }
        for (List<String> actualRow : actualRows) {
            boolean matched = true;
            for (Map.Entry<String, Object> entry : expectedRow.entrySet()) {
                Integer index = columnIndex.get(entry.getKey().toLowerCase(Locale.ROOT));
                if (index == null) {
                    matched = false;
                    break;
                }
                String actualValue = index.intValue() < actualRow.size() ? nonNullString(actualRow.get(index.intValue())) : "";
                String expectedValue = nonNullString(entry.getValue());
                if (!actualValue.equals(expectedValue)) {
                    matched = false;
                    break;
                }
            }
            if (matched) {
                return true;
            }
        }
        return false;
    }

    private boolean rowArrayExists(List<List<String>> actualRows, List<Object> expectedRow) {
        List<String> expected = new ArrayList<String>();
        for (Object item : expectedRow) {
            expected.add(nonNullString(item));
        }
        for (List<String> actualRow : actualRows) {
            if (actualRow.size() < expected.size()) {
                continue;
            }
            boolean matched = true;
            for (int i = 0; i < expected.size(); i++) {
                if (!nonNullString(actualRow.get(i)).equals(expected.get(i))) {
                    matched = false;
                    break;
                }
            }
            if (matched) {
                return true;
            }
        }
        return false;
    }

    private List<Map<String, String>> buildSampleRows(List<String> columns, List<List<String>> rows, int maxRows) {
        List<Map<String, String>> result = new ArrayList<Map<String, String>>();
        int limit = Math.min(rows.size(), Math.max(0, maxRows));
        for (int i = 0; i < limit; i++) {
            List<String> row = rows.get(i);
            Map<String, String> rowMap = new LinkedHashMap<String, String>();
            int size = Math.max(columns.size(), row.size());
            for (int j = 0; j < size; j++) {
                String key = j < columns.size() ? nonNullString(columns.get(j)) : "column" + (j + 1);
                String value = j < row.size() ? nonNullString(row.get(j)) : "";
                rowMap.put(key, value);
            }
            result.add(rowMap);
        }
        return result;
    }

    private String nonNullString(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private ReadonlySqlResult resolveSqlResult(Object rawSqlIndex) {
        Integer sqlIndex = parseNullableInt(rawSqlIndex);
        if (sqlIndex == null) {
            return sqlResults.get(sqlResults.size() - 1);
        }
        int resolvedIndex = sqlIndex.intValue() - 1;
        if (resolvedIndex < 0 || resolvedIndex >= sqlResults.size()) {
            throw new IllegalArgumentException("sqlIndex 超出范围，当前 SQL 结果数为 " + sqlResults.size());
        }
        return sqlResults.get(resolvedIndex);
    }

    private boolean parseBoolean(Object raw, boolean fallback) {
        if (raw == null) {
            return fallback;
        }
        String text = String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
        if (text.isEmpty()) {
            return fallback;
        }
        if ("true".equals(text) || "1".equals(text) || "yes".equals(text)) {
            return true;
        }
        if ("false".equals(text) || "0".equals(text) || "no".equals(text)) {
            return false;
        }
        return fallback;
    }

    private CompareOptions buildCompareOptions(Map<String, Object> arguments) {
        return new CompareOptions(
            parseBoolean(arguments.get("trimWhitespace"), true),
            parseBoolean(arguments.get("normalizeNumbers"), true),
            parseBoolean(arguments.get("normalizeDateTimes"), true),
            parseBoolean(arguments.get("caseInsensitive"), false),
            parseBoolean(arguments.get("nullEqualsEmpty"), true),
            parseBoolean(arguments.get("autoIgnoreAuditColumns"), true)
        );
    }

    private List<String> resolveEffectiveSpreadsheetColumns(List<String> spreadsheetColumns,
                                                            List<String> sqlColumns,
                                                            Map<String, String> columnMapping,
                                                            List<String> compareColumns,
                                                            List<String> ignoreColumns,
                                                            boolean autoIgnoreAuditColumns) {
        List<String> effective = new ArrayList<String>();
        if (compareColumns != null && !compareColumns.isEmpty()) {
            for (String column : compareColumns) {
                if (!shouldIgnoreColumn(column, ignoreColumns, autoIgnoreAuditColumns)) {
                    effective.add(column);
                }
            }
            return effective;
        }
        if (columnMapping != null && !columnMapping.isEmpty()) {
            for (String column : columnMapping.keySet()) {
                if (!shouldIgnoreColumn(column, ignoreColumns, autoIgnoreAuditColumns)) {
                    effective.add(column);
                }
            }
            return effective;
        }
        for (String spreadsheetColumn : spreadsheetColumns) {
            if (containsIgnoreCase(sqlColumns, spreadsheetColumn)
                && !shouldIgnoreColumn(spreadsheetColumn, ignoreColumns, autoIgnoreAuditColumns)) {
                effective.add(spreadsheetColumn);
            }
        }
        return effective;
    }

    private List<String> resolveImportCompareColumns(List<String> spreadsheetColumns,
                                                     List<String> sqlColumns,
                                                     List<String> keyColumns,
                                                     Map<String, String> columnMapping,
                                                     List<String> compareColumns,
                                                     List<String> ignoreColumns,
                                                     boolean autoIgnoreAuditColumns) {
        List<String> resolved = resolveEffectiveSpreadsheetColumns(
            spreadsheetColumns,
            sqlColumns,
            columnMapping,
            compareColumns,
            ignoreColumns,
            autoIgnoreAuditColumns
        );
        List<String> result = new ArrayList<String>();
        for (String column : resolved) {
            if (!containsIgnoreCase(keyColumns, column)) {
                result.add(column);
            }
        }
        return result;
    }

    private List<String> validateCompareColumns(List<String> compareColumns,
                                                List<String> spreadsheetColumns,
                                                List<String> sqlColumns,
                                                Map<String, String> columnMapping) {
        List<String> issues = new ArrayList<String>();
        if (compareColumns == null || compareColumns.isEmpty()) {
            issues.add("没有可参与比对的列，请提供 compareColumns 或 columnMapping");
            return issues;
        }
        for (String spreadsheetColumn : compareColumns) {
            if (!containsIgnoreCase(spreadsheetColumns, spreadsheetColumn)) {
                issues.add("表格缺少列: " + spreadsheetColumn);
                continue;
            }
            String sqlColumn = resolveMappedSqlColumn(spreadsheetColumn, columnMapping);
            if (!containsIgnoreCase(sqlColumns, sqlColumn)) {
                issues.add("SQL 结果缺少列: " + sqlColumn + " (映射自表格列 " + spreadsheetColumn + ")");
            }
        }
        return issues;
    }

    private boolean shouldIgnoreColumn(String column,
                                       List<String> ignoreColumns,
                                       boolean autoIgnoreAuditColumns) {
        if (column == null) {
            return true;
        }
        for (String ignoreColumn : ignoreColumns) {
            if (ignoreColumn != null && ignoreColumn.equalsIgnoreCase(column)) {
                return true;
            }
        }
        return autoIgnoreAuditColumns && isAuditLikeColumn(column);
    }

    private List<String> filterIgnoredColumns(List<String> columns,
                                              List<String> ignoreColumns,
                                              boolean autoIgnoreAuditColumns) {
        List<String> filtered = new ArrayList<String>();
        if (columns == null) {
            return filtered;
        }
        for (String column : columns) {
            if (!shouldIgnoreColumn(column, ignoreColumns, autoIgnoreAuditColumns)) {
                filtered.add(column);
            }
        }
        return filtered;
    }

    private boolean isAuditLikeColumn(String column) {
        String normalized = column == null ? "" : column.trim().toLowerCase(Locale.ROOT).replace("-", "").replace("_", "");
        return "createtime".equals(normalized)
            || "updatetime".equals(normalized)
            || "createby".equals(normalized)
            || "updateby".equals(normalized)
            || "modifytime".equals(normalized)
            || "modifiedtime".equals(normalized)
            || "exporttime".equals(normalized)
            || "operatetime".equals(normalized)
            || "lastmodifiedtime".equals(normalized);
    }

    private List<String> mapToSqlColumns(List<String> spreadsheetColumns, Map<String, String> columnMapping) {
        List<String> mapped = new ArrayList<String>();
        for (String spreadsheetColumn : spreadsheetColumns) {
            mapped.add(resolveMappedSqlColumn(spreadsheetColumn, columnMapping));
        }
        return mapped;
    }

    private String resolveMappedSqlColumn(String spreadsheetColumn, Map<String, String> columnMapping) {
        if (columnMapping == null || columnMapping.isEmpty()) {
            return spreadsheetColumn;
        }
        for (Map.Entry<String, String> entry : columnMapping.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(spreadsheetColumn)) {
                return nonNullString(entry.getValue());
            }
        }
        return spreadsheetColumn;
    }

    private List<Map<String, String>> buildSpreadsheetComparableRows(List<List<String>> rows,
                                                                     List<String> spreadsheetColumns,
                                                                     List<String> compareColumns,
                                                                     CompareOptions compareOptions) {
        List<Map<String, String>> result = new ArrayList<Map<String, String>>();
        List<Integer> indexes = resolveSpreadsheetColumnIndexes(spreadsheetColumns, compareColumns);
        for (List<String> row : rows) {
            Map<String, String> comparable = new LinkedHashMap<String, String>();
            for (int i = 0; i < compareColumns.size(); i++) {
                String column = compareColumns.get(i);
                int index = indexes.get(i).intValue();
                String value = index < row.size() ? row.get(index) : "";
                comparable.put(column, normalizeComparableValue(value, compareOptions));
            }
            result.add(comparable);
        }
        return result;
    }

    private List<Integer> resolveSpreadsheetColumnIndexes(List<String> spreadsheetColumns, List<String> compareColumns) {
        List<Integer> indexes = new ArrayList<Integer>();
        for (String compareColumn : compareColumns) {
            int index = indexOfIgnoreCase(spreadsheetColumns, compareColumn);
            if (index < 0) {
                throw new IllegalArgumentException("表格缺少列: " + compareColumn);
            }
            indexes.add(Integer.valueOf(index));
        }
        return indexes;
    }

    private List<Map<String, String>> buildSqlComparableRows(List<Map<String, Object>> rows,
                                                             List<String> spreadsheetColumns,
                                                             List<String> sqlColumns,
                                                             CompareOptions compareOptions) {
        List<Map<String, String>> result = new ArrayList<Map<String, String>>();
        for (Map<String, Object> row : rows) {
            Map<String, String> comparable = new LinkedHashMap<String, String>();
            for (int i = 0; i < spreadsheetColumns.size() && i < sqlColumns.size(); i++) {
                comparable.put(
                    spreadsheetColumns.get(i),
                    normalizeComparableValue(readMapValueIgnoreCase(row, sqlColumns.get(i)), compareOptions)
                );
            }
            result.add(comparable);
        }
        return result;
    }

    private String readMapValueIgnoreCase(Map<String, Object> row, String columnName) {
        if (row == null) {
            return "";
        }
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(columnName)) {
                return nonNullString(entry.getValue());
            }
        }
        return "";
    }

    private String normalizeComparableValue(String value, CompareOptions compareOptions) {
        String normalized = value == null ? "" : value;
        if (compareOptions.nullEqualsEmpty && isNullLike(normalized)) {
            normalized = "";
        }
        if (compareOptions.trimWhitespace) {
            normalized = normalized.trim();
        }
        if (compareOptions.normalizeNumbers) {
            normalized = normalizeNumericText(normalized);
        }
        if (compareOptions.normalizeDateTimes) {
            normalized = normalizeDateTimeText(normalized);
        }
        if (compareOptions.caseInsensitive) {
            normalized = normalized.toLowerCase(Locale.ROOT);
        }
        return normalized;
    }

    private boolean isNullLike(String value) {
        if (value == null) {
            return true;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return normalized.isEmpty() || "null".equals(normalized) || "nil".equals(normalized);
    }

    private String normalizeNumericText(String value) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isEmpty()) {
            return normalized;
        }
        if (!normalized.matches("[-+]?\\d+(\\.\\d+)?")) {
            return normalized;
        }
        try {
            java.math.BigDecimal decimal = new java.math.BigDecimal(normalized);
            return decimal.stripTrailingZeros().toPlainString();
        } catch (Exception ignored) {
            return normalized;
        }
    }

    private String normalizeDateTimeText(String value) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isEmpty()) {
            return normalized;
        }
        String candidate = normalized.replace('T', ' ');
        candidate = candidate.replace('/', '-');
        if (candidate.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.0+")) {
            return candidate.replaceFirst("\\.0+$", "");
        }
        if (candidate.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{1,9}")) {
            return candidate.replaceFirst("0+$", "").replaceFirst("\\.$", "");
        }
        return candidate;
    }

    private List<String> buildComparableSignatures(List<Map<String, String>> rows, List<String> columns) {
        List<String> signatures = new ArrayList<String>();
        for (Map<String, String> row : rows) {
            signatures.add(buildComparableSignature(row, columns));
        }
        return signatures;
    }

    private String buildComparableSignature(Map<String, String> row, List<String> columns) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < columns.size(); i++) {
            if (i > 0) {
                builder.append('\u001F');
            }
            builder.append(nonNullString(row.get(columns.get(i))));
        }
        return builder.toString();
    }

    private void collectRowDifferences(List<Map<String, String>> sourceRows,
                                       List<String> sourceSignatures,
                                       List<String> otherSignatures,
                                       List<Map<String, String>> output,
                                       int maxMismatches) {
        List<String> remaining = new ArrayList<String>(otherSignatures);
        for (int i = 0; i < sourceSignatures.size(); i++) {
            String signature = sourceSignatures.get(i);
            int index = remaining.indexOf(signature);
            if (index >= 0) {
                remaining.remove(index);
            } else if (output.size() < maxMismatches && i < sourceRows.size()) {
                output.add(sourceRows.get(i));
            }
        }
    }

    private List<Map<String, String>> limitRowMaps(List<Map<String, String>> rows, int maxRows) {
        List<Map<String, String>> limited = new ArrayList<Map<String, String>>();
        int limit = Math.min(rows.size(), Math.max(0, maxRows));
        for (int i = 0; i < limit; i++) {
            limited.add(rows.get(i));
        }
        return limited;
    }

    private List<String> combineColumns(List<String> left, List<String> right) {
        List<String> combined = new ArrayList<String>();
        if (left != null) {
            for (String value : left) {
                if (!containsIgnoreCase(combined, value)) {
                    combined.add(value);
                }
            }
        }
        if (right != null) {
            for (String value : right) {
                if (!containsIgnoreCase(combined, value)) {
                    combined.add(value);
                }
            }
        }
        return combined;
    }

    private MatchSummary compareImportRows(List<Map<String, String>> importRows,
                                           List<Map<String, String>> sqlRows,
                                           List<String> keyColumns,
                                           List<String> valueColumns,
                                           int maxMismatches) {
        Map<String, List<Map<String, String>>> sqlBuckets = new LinkedHashMap<String, List<Map<String, String>>>();
        for (Map<String, String> sqlRow : sqlRows) {
            String key = buildComparableSignature(sqlRow, keyColumns);
            List<Map<String, String>> bucket = sqlBuckets.get(key);
            if (bucket == null) {
                bucket = new ArrayList<Map<String, String>>();
                sqlBuckets.put(key, bucket);
            }
            bucket.add(sqlRow);
        }

        List<Map<String, String>> missingImportRows = new ArrayList<Map<String, String>>();
        List<Map<String, Object>> valueMismatches = new ArrayList<Map<String, Object>>();
        int matchedRowCount = 0;
        for (Map<String, String> importRow : importRows) {
            String key = buildComparableSignature(importRow, keyColumns);
            List<Map<String, String>> bucket = sqlBuckets.get(key);
            if (bucket == null || bucket.isEmpty()) {
                if (missingImportRows.size() < maxMismatches) {
                    missingImportRows.add(importRow);
                }
                continue;
            }
            Map<String, String> sqlRow = bucket.remove(0);
            matchedRowCount++;
            Map<String, Object> mismatch = buildValueMismatch(importRow, sqlRow, keyColumns, valueColumns);
            if (mismatch != null && valueMismatches.size() < maxMismatches) {
                valueMismatches.add(mismatch);
            }
        }
        return new MatchSummary(missingImportRows, valueMismatches, matchedRowCount);
    }

    private Map<String, Object> buildValueMismatch(Map<String, String> importRow,
                                                   Map<String, String> sqlRow,
                                                   List<String> keyColumns,
                                                   List<String> valueColumns) {
        Map<String, Object> differences = new LinkedHashMap<String, Object>();
        for (String column : valueColumns) {
            String importValue = nonNullString(importRow.get(column));
            String sqlValue = nonNullString(sqlRow.get(column));
            if (!importValue.equals(sqlValue)) {
                differences.put(column, mapOf("importValue", importValue, "sqlValue", sqlValue));
            }
        }
        if (differences.isEmpty()) {
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("keys", pickColumns(importRow, keyColumns));
        result.put("differences", differences);
        return result;
    }

    private Map<String, String> pickColumns(Map<String, String> row, List<String> columns) {
        Map<String, String> picked = new LinkedHashMap<String, String>();
        for (String column : columns) {
            picked.put(column, nonNullString(row.get(column)));
        }
        return picked;
    }

    private List<String> resolveIgnoredColumns(List<String> allColumns, List<String> compareColumns) {
        List<String> ignored = new ArrayList<String>();
        for (String column : allColumns) {
            if (!containsIgnoreCase(compareColumns, column)) {
                ignored.add(column);
            }
        }
        return ignored;
    }

    private int indexOfIgnoreCase(List<String> values, String target) {
        if (values == null || target == null) {
            return -1;
        }
        for (int i = 0; i < values.size(); i++) {
            String value = values.get(i);
            if (value != null && value.equalsIgnoreCase(target)) {
                return i;
            }
        }
        return -1;
    }

    private Map<String, Object> mapOf(Object... items) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        for (int i = 0; i + 1 < items.length; i += 2) {
            map.put(String.valueOf(items[i]), items[i + 1]);
        }
        return map;
    }

    private Map<String, Object> sourceResult(String source) {
        String normalized = truncateSource(source);
        Map<String, Object> result = mapOf("source", normalized);
        if (!normalized.equals(source == null ? "" : source)) {
            result.put("truncated", true);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> normalizeSourcesResult(Map<String, Object> result) {
        Object rawSources = result.get("sources");
        if (!(rawSources instanceof Map)) {
            return result;
        }
        Map<Object, Object> input = (Map<Object, Object>) rawSources;
        Map<String, String> normalizedSources = new LinkedHashMap<String, String>();
        boolean truncated = false;
        for (Map.Entry<Object, Object> entry : input.entrySet()) {
            String key = entry.getKey() == null ? "" : String.valueOf(entry.getKey());
            String original = entry.getValue() == null ? "" : String.valueOf(entry.getValue());
            String normalized = truncateSource(original);
            if (!normalized.equals(original)) {
                truncated = true;
            }
            normalizedSources.put(key, normalized);
        }
        result.put("sources", normalizedSources);
        if (truncated) {
            result.put("truncated", true);
        }
        return result;
    }

    private Map<String, Object> limitExceeded(String toolType, String message, int limit) {
        return mapOf(
            "error", message,
            "limitExceeded", true,
            "toolType", toolType,
            "limit", limit
        );
    }

    private Map<String, Object> toolError(String toolName, Exception exception) {
        return mapOf(
            "error", summarizeExceptionMessage(exception),
            "errorDetail", truncateText(safeMessage(exception), 1500),
            "errorType", exception.getClass().getSimpleName(),
            "toolType", toolName
        );
    }

    private boolean isConnectionRefused(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof ConnectException) {
                return true;
            }
            String message = current.getMessage();
            if (message != null && message.toLowerCase().contains("connection refused")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private String safeMessage(Throwable throwable) {
        return throwable.getMessage() == null ? "<无详细信息>" : throwable.getMessage();
    }

    private String summarizeExceptionMessage(Throwable throwable) {
        String message = safeMessage(throwable).replace('\r', '\n');
        String[] lines = message.split("\n");
        for (String line : lines) {
            String trimmed = line == null ? "" : line.trim();
            if (!trimmed.isEmpty()) {
                return truncateText(trimmed, 240);
            }
        }
        return "<无详细信息>";
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String truncateText(String value, int maxChars) {
        String normalized = value == null ? "" : value.trim();
        if (maxChars <= 0 || normalized.length() <= maxChars) {
            return normalized;
        }
        return normalized.substring(0, Math.max(0, maxChars - 3)) + "...";
    }

    private String truncateSource(String source) {
        String normalized = source == null ? "" : source.trim();
        int maxBytes = aiAgentConfig.getMaxSourceResponseBytes();
        if (maxBytes <= 0) {
            return normalized;
        }
        byte[] bytes = normalized.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= maxBytes) {
            return normalized;
        }
        String suffix = "\n[内容已截断，完整 " + ((bytes.length + 1023) / 1024) + " KB]";
        int allowedChars = Math.max(0, normalized.length() - suffix.length());
        String candidate = normalized.substring(0, allowedChars) + suffix;
        while (candidate.getBytes(StandardCharsets.UTF_8).length > maxBytes && allowedChars > 0) {
            allowedChars--;
            candidate = normalized.substring(0, allowedChars) + suffix;
        }
        return candidate;
    }

    private static final class AgentTerminationException extends RuntimeException {
        private AgentTerminationException(String message) {
            super(message);
        }
    }

    private static final class TempArtifact {
        private final String id;
        private final Path path;
        private final String format;
        private final String type;
        private final String fileName;

        private TempArtifact(String id,
                             Path path,
                             String format,
                             String type,
                             String fileName) {
            this.id = id;
            this.path = path;
            this.format = format == null ? "" : format;
            this.type = type == null ? "" : type;
            this.fileName = fileName == null ? "" : fileName;
        }
    }

    private static final class CompareOptions {
        private final boolean trimWhitespace;
        private final boolean normalizeNumbers;
        private final boolean normalizeDateTimes;
        private final boolean caseInsensitive;
        private final boolean nullEqualsEmpty;
        private final boolean autoIgnoreAuditColumns;

        private CompareOptions(boolean trimWhitespace,
                               boolean normalizeNumbers,
                               boolean normalizeDateTimes,
                               boolean caseInsensitive,
                               boolean nullEqualsEmpty,
                               boolean autoIgnoreAuditColumns) {
            this.trimWhitespace = trimWhitespace;
            this.normalizeNumbers = normalizeNumbers;
            this.normalizeDateTimes = normalizeDateTimes;
            this.caseInsensitive = caseInsensitive;
            this.nullEqualsEmpty = nullEqualsEmpty;
            this.autoIgnoreAuditColumns = autoIgnoreAuditColumns;
        }

        private Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<String, Object>();
            map.put("trimWhitespace", trimWhitespace);
            map.put("normalizeNumbers", normalizeNumbers);
            map.put("normalizeDateTimes", normalizeDateTimes);
            map.put("caseInsensitive", caseInsensitive);
            map.put("nullEqualsEmpty", nullEqualsEmpty);
            map.put("autoIgnoreAuditColumns", autoIgnoreAuditColumns);
            return map;
        }
    }

    private static final class MatchSummary {
        private final List<Map<String, String>> missingImportRows;
        private final List<Map<String, Object>> valueMismatches;
        private final int matchedRowCount;

        private MatchSummary(List<Map<String, String>> missingImportRows,
                             List<Map<String, Object>> valueMismatches,
                             int matchedRowCount) {
            this.missingImportRows = missingImportRows == null
                ? Collections.<Map<String, String>>emptyList()
                : missingImportRows;
            this.valueMismatches = valueMismatches == null
                ? Collections.<Map<String, Object>>emptyList()
                : valueMismatches;
            this.matchedRowCount = matchedRowCount;
        }
    }

    public interface ReadonlyQueryExecutor {
        ReadonlySqlResult execute(DatasourceConfig datasourceConfig, ReadonlySqlRequest request) throws Exception;
    }

    private static final class JdbcReadonlyQueryExecutorAdapter implements ReadonlyQueryExecutor {
        private final JdbcReadonlyExecutor delegate;

        private JdbcReadonlyQueryExecutorAdapter(JdbcReadonlyExecutor delegate) {
            this.delegate = delegate;
        }

        @Override
        public ReadonlySqlResult execute(DatasourceConfig datasourceConfig, ReadonlySqlRequest request) throws Exception {
            return delegate.execute(datasourceConfig, request);
        }
    }
}
