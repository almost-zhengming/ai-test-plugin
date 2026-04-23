package com.aitest.plugin.idea;

import com.aitest.plugin.core.jdbc.JdbcJsonCodec;
import com.aitest.plugin.core.model.DatasourceConfig;
import com.aitest.plugin.core.model.JdbcConnectionTestResult;
import com.aitest.plugin.core.model.ReadonlySqlRequest;
import com.aitest.plugin.core.model.ReadonlySqlResult;
import com.aitest.plugin.core.model.SchemaReadResult;
import com.aitest.plugin.core.util.Jsons;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

final class IdeaExternalJdbcBridge {

    private final Path javaExecutable;
    private final String classpath;

    private IdeaExternalJdbcBridge(Path javaExecutable, String classpath) {
        this.javaExecutable = javaExecutable;
        this.classpath = classpath;
    }

    static IdeaExternalJdbcBridge createIfAvailable() {
        Path java17Executable = IdeaExternalJavaLocator.findJava17Executable();
        if (java17Executable == null) {
            return null;
        }
        String classpath = resolvePluginClasspath();
        if (classpath == null || classpath.trim().isEmpty()) {
            return null;
        }
        return new IdeaExternalJdbcBridge(java17Executable, classpath);
    }

    SchemaReadResult readSchema(DatasourceConfig datasourceConfig) throws Exception {
        if (datasourceConfig == null || !datasourceConfig.isComplete()) {
            List<String> warnings = new ArrayList<String>();
            warnings.add("缺少完整的数据源配置");
            return new SchemaReadResult(null, warnings);
        }
        String output = run("com.aitest.plugin.core.SchemaReadJsonMain", datasourceConfig);
        return JdbcJsonCodec.schemaReadResultFromJson(Jsons.parse(output));
    }

    JdbcConnectionTestResult testConnection(DatasourceConfig datasourceConfig) throws Exception {
        if (datasourceConfig == null || !datasourceConfig.isComplete()) {
            return new JdbcConnectionTestResult(false, "缺少完整的数据源配置");
        }
        String output = run("com.aitest.plugin.core.JdbcConnectionTestJsonMain", datasourceConfig);
        return JdbcJsonCodec.jdbcConnectionTestResultFromJson(Jsons.parse(output));
    }

    ReadonlySqlResult executeReadonlyQuery(DatasourceConfig datasourceConfig, ReadonlySqlRequest request) throws Exception {
        if (datasourceConfig == null || !datasourceConfig.isComplete()) {
            throw new IllegalArgumentException("缺少完整的数据源配置");
        }
        if (request == null) {
            throw new IllegalArgumentException("缺少只读 SQL 请求");
        }
        String output = run(
            "com.aitest.plugin.core.JdbcReadonlyQueryJsonMain",
            datasourceConfig,
            request.getSql(),
            String.valueOf(request.getMaxRows())
        );
        return JdbcJsonCodec.readonlySqlResultFromJson(Jsons.parse(output));
    }

    private String run(String mainClassName, DatasourceConfig datasourceConfig) throws Exception {
        return run(mainClassName, datasourceConfig, new String[0]);
    }

    private String run(String mainClassName, DatasourceConfig datasourceConfig, String... extraArgs) throws Exception {
        List<String> command = new ArrayList<String>();
        command.add(javaExecutable.toString());
        command.add("-Duser.language=en");
        command.add("-Duser.country=US");
        command.add("-cp");
        command.add(classpath);
        command.add(mainClassName);
        command.add(datasourceConfig.getUrl());
        command.add(datasourceConfig.getUsername());
        command.add(datasourceConfig.getPassword() == null ? "" : datasourceConfig.getPassword());
        command.add(datasourceConfig.getDriverClassName());
        if (extraArgs != null) {
            for (String arg : extraArgs) {
                command.add(arg == null ? "" : arg);
            }
        }

        Process process = new ProcessBuilder(command).start();

        String stdout = readAll(process.getInputStream());
        String stderr = readAll(process.getErrorStream());
        int exitCode = process.waitFor();
        if (exitCode != 0) {
            throw new IllegalStateException("外部 JDBC 进程执行失败: " + nonEmpty(stderr, stdout));
        }
        if (stdout == null || stdout.trim().isEmpty()) {
            throw new IllegalStateException("外部 JDBC 进程没有返回结果");
        }
        return stdout.trim();
    }

    private static String resolvePluginClasspath() {
        try {
            Path codeSource = resolveClassLocationPath();
            if (codeSource == null) {
                return null;
            }
            List<String> entries = new ArrayList<String>();
            if (Files.isRegularFile(codeSource)) {
                Path parent = codeSource.getParent();
                if (parent != null && Files.isDirectory(parent)) {
                    Path helperJar = parent.resolve("ai-test-core-helper.jar");
                    if (Files.isRegularFile(helperJar)) {
                        entries.add(helperJar.toString());
                    }
                    try {
                        for (Path entry : Files.newDirectoryStream(parent, "*.jar")) {
                            if ("ai-test-plugin.jar".equals(entry.getFileName().toString()) && Files.isRegularFile(helperJar)) {
                                continue;
                            }
                            if (!entries.contains(entry.toString())) {
                                entries.add(entry.toString());
                            }
                        }
                    } catch (Exception ignore) {
                    }
                }
                if (entries.isEmpty()) {
                    entries.add(codeSource.toString());
                }
            } else if (Files.isDirectory(codeSource)) {
                entries.add(codeSource.toString());
            }
            if (entries.isEmpty()) {
                return null;
            }
            return join(entries, java.io.File.pathSeparator);
        } catch (Exception exception) {
            return null;
        }
    }

    private static Path resolveClassLocationPath() throws Exception {
        if (IdeaExternalJdbcBridge.class.getProtectionDomain() != null
            && IdeaExternalJdbcBridge.class.getProtectionDomain().getCodeSource() != null
            && IdeaExternalJdbcBridge.class.getProtectionDomain().getCodeSource().getLocation() != null) {
            return Paths.get(IdeaExternalJdbcBridge.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        }

        URL resource = IdeaExternalJdbcBridge.class.getResource("IdeaExternalJdbcBridge.class");
        if (resource == null) {
            return null;
        }
        String externalForm = resource.toExternalForm();
        if (externalForm.startsWith("jar:")) {
            int separatorIndex = externalForm.indexOf("!/");
            if (separatorIndex > 4) {
                return Paths.get(new URL(externalForm.substring(4, separatorIndex)).toURI());
            }
        }
        if (externalForm.startsWith("file:")) {
            String suffix = "/" + IdeaExternalJdbcBridge.class.getName().replace('.', '/') + ".class";
            String fileUrl = externalForm.endsWith(suffix)
                ? externalForm.substring(0, externalForm.length() - suffix.length())
                : externalForm;
            return Paths.get(new URL(fileUrl).toURI());
        }
        return null;
    }

    private static String readAll(java.io.InputStream inputStream) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, "UTF-8"));
        StringBuilder builder = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(line);
        }
        return builder.toString();
    }

    private static String nonEmpty(String preferred, String fallback) {
        if (preferred != null && !preferred.trim().isEmpty()) {
            return preferred.trim();
        }
        return fallback == null ? "" : fallback.trim();
    }

    private static String join(List<String> parts, String separator) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                builder.append(separator);
            }
            builder.append(parts.get(i));
        }
        return builder.toString();
    }
}
