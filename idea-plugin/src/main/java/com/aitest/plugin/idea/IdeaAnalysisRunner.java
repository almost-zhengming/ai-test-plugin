package com.aitest.plugin.idea;

import com.aitest.plugin.core.AnalysisFormatter;
import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.DatasourceConfig;
import com.aitest.plugin.core.model.DatasourceDetectionResult;
import com.aitest.plugin.core.model.EndpointTree;
import com.aitest.plugin.core.model.SchemaReadResult;
import com.aitest.plugin.core.parser.DatasourceConfigDetector;
import com.aitest.plugin.core.parser.EndpointTreeBuilder;
import com.aitest.plugin.core.parser.JdbcSchemaReader;
import com.aitest.plugin.core.parser.ProjectApiAnalyzer;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Computable;

import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

final class IdeaAnalysisRunner {

    private static final DateTimeFormatter CACHE_TIME_FORMATTER =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private IdeaAnalysisRunner() {
    }

    static IdeaProjectAnalysis analyze(Project project, Path projectRoot, IdeaAnalysisMode mode, IdeaJdbcConfig jdbcConfig) throws IOException {
        ApiAnalysisResult analysisResult = analyzeApi(project, projectRoot);
        EndpointTree endpointTree = new EndpointTreeBuilder().build(analysisResult);
        DatasourceDetectionResult datasourceResult = new DatasourceConfigDetector(projectRoot).detect();
        IdeaServiceConfig serviceConfig = readServiceConfig(project, projectRoot);
        Set<String> applicationModuleNames = detectApplicationModules(project);
        SchemaReadResult schemaReadResult = null;

        DatasourceConfig datasourceConfig = resolveDatasource(mode, datasourceResult, jdbcConfig);
        if (datasourceConfig != null) {
            try {
                schemaReadResult = readSchema(project, datasourceConfig);
            } catch (RuntimeException exception) {
                if (mode == IdeaAnalysisMode.CUSTOM_JDBC) {
                    throw exception;
                }
                List<String> warnings = new ArrayList<String>();
                warnings.add("已检测到项目数据源，但读取数据库结构失败，已降级为仅分析项目: "
                    + exception.getClass().getSimpleName() + ": "
                    + safeMessage(exception));
                schemaReadResult = new SchemaReadResult(null, warnings);
            }
        } else if (mode == IdeaAnalysisMode.AUTO_PROJECT_DATASOURCE) {
            List<String> warnings = new ArrayList<String>();
            warnings.add("未找到可用的完整项目数据源配置，已降级为仅分析项目");
            schemaReadResult = new SchemaReadResult(null, warnings);
        } else if (mode == IdeaAnalysisMode.CUSTOM_JDBC) {
            List<String> warnings = new ArrayList<String>();
            warnings.add("当前没有可用于分析的完整自定义 JDBC 配置");
            schemaReadResult = new SchemaReadResult(null, warnings);
        }
        return new IdeaProjectAnalysis(
            analysisResult,
            endpointTree,
            datasourceResult,
            datasourceConfig,
            schemaReadResult,
            serviceConfig,
            applicationModuleNames
        );
    }

    private static ApiAnalysisResult analyzeApi(Project project, Path projectRoot) throws IOException {
        if (project != null) {
            try {
                return ApplicationManager.getApplication().<ApiAnalysisResult>runReadAction(new Computable<ApiAnalysisResult>() {
                    @Override
                    public ApiAnalysisResult compute() {
                        return new PsiEndpointScanner(project).scan();
                    }
                });
            } catch (RuntimeException exception) {
                return new ProjectApiAnalyzer(projectRoot).analyze();
            }
        }
        return new ProjectApiAnalyzer(projectRoot).analyze();
    }

    static String formatSummary(IdeaProjectAnalysis analysis) {
        StringBuilder builder = new StringBuilder();
        builder.append(AnalysisFormatter.format(analysis.getApiAnalysisResult())).append('\n').append('\n');
        builder.append(AnalysisFormatter.format(analysis.getDatasourceResult()));
        if (analysis.getServiceConfig() != null) {
            builder.append('\n').append('\n').append(formatServiceConfig(analysis.getServiceConfig()));
        }
        if (analysis.getSchemaReadResult() != null) {
            builder.append('\n').append('\n').append(AnalysisFormatter.format(analysis.getSchemaReadResult()));
        }
        return builder.toString();
    }

    private static IdeaServiceConfig readServiceConfig(Project project, Path projectRoot) {
        if (project == null) {
            return new IdeaServiceConfig("", "default", "", "", "localhost", "8080", "", "", false, "", Collections.<String>emptyList());
        }
        try {
            return ApplicationManager.getApplication().<IdeaServiceConfig>runReadAction(new Computable<IdeaServiceConfig>() {
                @Override
                public IdeaServiceConfig compute() {
                    try {
                        return new PsiConfigReader(project, projectRoot).read();
                    } catch (IOException exception) {
                        List<String> warnings = new ArrayList<String>();
                        warnings.add("读取服务配置失败: " + exception.getClass().getSimpleName() + ": " + safeMessage(exception));
                        return new IdeaServiceConfig("", "default", "", "", "localhost", "8080", "", "", false, "", warnings);
                    }
                }
            });
        } catch (RuntimeException exception) {
            List<String> warnings = new ArrayList<String>();
            warnings.add("读取服务配置失败: " + exception.getClass().getSimpleName() + ": " + safeMessage(exception));
            return new IdeaServiceConfig("", "default", "", "", "localhost", "8080", "", "", false, "", warnings);
        }
    }

    private static Set<String> detectApplicationModules(Project project) {
        if (project == null) {
            return Collections.emptySet();
        }
        try {
            return ApplicationManager.getApplication().<Set<String>>runReadAction(new Computable<Set<String>>() {
                @Override
                public Set<String> compute() {
                    return new AppModuleDetector(project).detect();
                }
            });
        } catch (RuntimeException exception) {
            return Collections.emptySet();
        }
    }

    private static DatasourceConfig resolveDatasource(IdeaAnalysisMode mode,
                                                      DatasourceDetectionResult datasourceResult,
                                                      IdeaJdbcConfig jdbcConfig) {
        if (mode == IdeaAnalysisMode.CUSTOM_JDBC) {
            return new DatasourceConfig(
                "custom",
                "idea-tool-window",
                jdbcConfig.getJdbcUrl(),
                jdbcConfig.getUsername(),
                jdbcConfig.getPassword(),
                jdbcConfig.getDriverClassName(),
                true,
                false
            );
        }

        List<DatasourceConfig> datasources = datasourceResult.getDatasources();
        for (DatasourceConfig datasource : datasources) {
            if (datasource.isComplete()) {
                return datasource;
            }
        }
        return null;
    }

    private static String safeMessage(Throwable throwable) {
        return throwable.getMessage() == null ? "<无详细信息>" : throwable.getMessage();
    }

    private static SchemaReadResult readSchema(Project project, DatasourceConfig datasourceConfig) {
        if (project != null) {
            SchemaCacheService cacheService = SchemaCacheService.getInstance(project);
            SchemaCacheService.CachedSchema cachedSchema = cacheService.find(datasourceConfig);
            if (cachedSchema != null) {
                tryExportSchemaMarkdown(project, datasourceConfig, cachedSchema.getSnapshot(), cachedSchema, null);
                return new SchemaReadResult(cachedSchema.getSnapshot(), buildCacheWarnings(project, cachedSchema));
            }
            cacheService.removeInvalidEntry(datasourceConfig);
        }

        SchemaReadResult readResult = doReadSchema(datasourceConfig);
        if (project != null && readResult.getSnapshot() != null) {
            SchemaCacheService cacheService = SchemaCacheService.getInstance(project);
            cacheService.save(datasourceConfig, readResult.getSnapshot());
            SchemaCacheService.CachedSchema cachedSchema = cacheService.find(datasourceConfig);
            List<String> warnings = new ArrayList<String>(readResult.getWarnings());
            tryExportSchemaMarkdown(project, datasourceConfig, readResult.getSnapshot(), cachedSchema, warnings);
            return new SchemaReadResult(readResult.getSnapshot(), warnings);
        }
        return readResult;
    }

    private static SchemaReadResult doReadSchema(DatasourceConfig datasourceConfig) {
        IdeaExternalJdbcBridge bridge = IdeaExternalJdbcBridge.createIfAvailable();
        if (bridge != null) {
            try {
                return bridge.readSchema(datasourceConfig);
            } catch (Exception exception) {
                List<String> warnings = new ArrayList<String>();
                warnings.add("外部 Java 17 JDBC 读取失败，已回退到当前进程: "
                    + exception.getClass().getSimpleName() + ": "
                    + safeMessage(exception));
                SchemaReadResult fallback = new JdbcSchemaReader().read(datasourceConfig);
                warnings.addAll(fallback.getWarnings());
                return new SchemaReadResult(fallback.getSnapshot(), warnings);
            }
        }

        List<String> warnings = new ArrayList<String>();
        warnings.add("未找到可用的 Java 17 运行时，已使用当前 IDEA 进程尝试读取数据库");
        SchemaReadResult fallback = new JdbcSchemaReader().read(datasourceConfig);
        warnings.addAll(fallback.getWarnings());
        return new SchemaReadResult(fallback.getSnapshot(), warnings);
    }

    private static List<String> buildCacheWarnings(Project project, SchemaCacheService.CachedSchema cachedSchema) {
        List<String> warnings = new ArrayList<String>();
        StringBuilder message = new StringBuilder("已使用缓存数据库结构");
        if (cachedSchema.getCachedAt() != null) {
            message.append("，缓存时间: ").append(CACHE_TIME_FORMATTER.format(cachedSchema.getCachedAt()));
        }
        if (cachedSchema.getTableCount() > 0) {
            message.append("，表数量: ").append(cachedSchema.getTableCount());
        }
        warnings.add(message.toString());
        int ttlDays = resolveSettings(project).getSchemaCacheTtlDays();
        if (SchemaCacheService.isExpired(cachedSchema, ttlDays) && cachedSchema.getCachedAt() != null) {
            warnings.add("数据库结构缓存已超过 " + ttlDays + " 天，建议刷新当前数据源");
        }
        return warnings;
    }

    private static void tryExportSchemaMarkdown(Project project,
                                                DatasourceConfig datasourceConfig,
                                                com.aitest.plugin.core.model.SchemaSnapshot snapshot,
                                                SchemaCacheService.CachedSchema cachedSchema,
                                                List<String> warnings) {
        try {
            if (resolveSettings(project).isSchemaMarkdownExportEnabled()) {
                SchemaMarkdownExporter.export(project, datasourceConfig, snapshot, cachedSchema);
            }
        } catch (IOException exception) {
            if (warnings != null) {
                warnings.add("数据库结构 Markdown 导出失败: "
                    + exception.getClass().getSimpleName()
                    + ": "
                    + safeMessage(exception));
            }
        }
    }

    private static PluginSettingsService.PluginSettingsSnapshot resolveSettings(Project project) {
        if (project == null) {
            return new PluginSettingsService.PluginSettingsSnapshot(
                "", "", "", "", "", "", "", "", "", "", 10_000, 60_000, 12, 3, 3, 8, 8 * 1024, 30, 2, 1500, 10_000, 60_000, 3_000, 3_000, 7, true
            );
        }
        PluginSettingsService service = PluginSettingsService.getInstance(project);
        return service == null
            ? new PluginSettingsService.PluginSettingsSnapshot(
                "", "", "", "", "", "", "", "", "", "", 10_000, 60_000, 12, 3, 3, 8, 8 * 1024, 30, 2, 1500, 10_000, 60_000, 3_000, 3_000, 7, true
            )
            : service.snapshot();
    }

    private static String formatServiceConfig(IdeaServiceConfig serviceConfig) {
        StringBuilder builder = new StringBuilder();
        builder.append("服务配置").append('\n');
        builder.append("- 推断 Base URL: ")
            .append(serviceConfig.hasInferredBaseUrl() ? serviceConfig.getInferredBaseUrl() : "<未推断成功>")
            .append('\n');
        builder.append("- 激活 Profile: ").append(isBlank(serviceConfig.getActiveProfile()) ? "default" : serviceConfig.getActiveProfile()).append('\n');
        builder.append("- 协议: ").append(serviceConfig.isSslEnabled() ? "https" : "http").append('\n');
        builder.append("- 主机: ").append(isBlank(serviceConfig.getHost()) ? "localhost" : serviceConfig.getHost()).append('\n');
        builder.append("- 端口: ").append(isBlank(serviceConfig.getPort()) ? "8080" : serviceConfig.getPort()).append('\n');
        builder.append("- Context Path: ").append(isBlank(serviceConfig.getContextPath()) ? "<空>" : serviceConfig.getContextPath()).append('\n');
        builder.append("- Servlet Path: ").append(isBlank(serviceConfig.getServletPath()) ? "<空>" : serviceConfig.getServletPath()).append('\n');
        if (!isBlank(serviceConfig.getManagementPort())) {
            builder.append("- Management Port: ").append(serviceConfig.getManagementPort()).append('\n');
        }
        if (!isBlank(serviceConfig.getRunConfigurationName())) {
            builder.append("- 运行配置: ").append(serviceConfig.getRunConfigurationName()).append('\n');
        }
        if (!isBlank(serviceConfig.getSourceSummary())) {
            builder.append("- 来源: ").append(serviceConfig.getSourceSummary()).append('\n');
        }
        if (!serviceConfig.getWarnings().isEmpty()) {
            builder.append('\n').append("服务配置警告").append('\n');
            for (String warning : serviceConfig.getWarnings()) {
                builder.append("- ").append(warning).append('\n');
            }
        }
        return builder.toString().trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
