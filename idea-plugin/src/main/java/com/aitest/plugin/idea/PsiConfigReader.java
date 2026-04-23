package com.aitest.plugin.idea;

import com.intellij.execution.RunManager;
import com.intellij.execution.RunnerAndConfigurationSettings;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ProjectRootManager;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.VirtualFile;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class PsiConfigReader {

    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("^\\$\\{([^:}]+)(?::([^}]*))?}$");
    private static final Pattern PROFILE_FILE_PATTERN = Pattern.compile("^(?:application|bootstrap)-([^.]+)\\.(?:ya?ml|properties)$");

    private final Project project;
    private final Path projectRoot;

    PsiConfigReader(Project project, Path projectRoot) {
        this.project = project;
        this.projectRoot = projectRoot;
    }

    IdeaServiceConfig read() throws IOException {
        List<ConfigDocument> documents = collectConfigDocuments();
        RunConfigurationOverrides runOverrides = readRunConfigurationOverrides();
        String activeProfile = resolveActiveProfile(documents, runOverrides);
        List<String> activeProfiles = splitProfiles(activeProfile);
        Map<String, String> mergedValues = new LinkedHashMap<String, String>();
        Set<String> sourceFiles = new LinkedHashSet<String>();

        mergeDocuments(mergedValues, sourceFiles, documents, Collections.<String>emptyList(), true);
        mergeDocuments(mergedValues, sourceFiles, documents, activeProfiles, false);
        mergeRunOverrides(mergedValues, sourceFiles, runOverrides);

        List<String> warnings = new ArrayList<String>();
        PlaceholderValue portValue = resolveValue(mergedValues.get("server.port"));
        PlaceholderValue addressValue = resolveValue(mergedValues.get("server.address"));
        PlaceholderValue contextPathValue = resolveValue(firstNonEmpty(
            mergedValues.get("server.servlet.context-path"),
            mergedValues.get("server.context-path")
        ));
        PlaceholderValue servletPathValue = resolveValue(mergedValues.get("spring.mvc.servlet.path"));
        PlaceholderValue sslEnabledValue = resolveValue(mergedValues.get("server.ssl.enabled"));
        PlaceholderValue managementPortValue = resolveValue(mergedValues.get("management.server.port"));

        appendPlaceholderWarning(warnings, "server.port", portValue);
        appendPlaceholderWarning(warnings, "server.address", addressValue);
        appendPlaceholderWarning(warnings, "server.servlet.context-path", contextPathValue);
        appendPlaceholderWarning(warnings, "spring.mvc.servlet.path", servletPathValue);
        appendPlaceholderWarning(warnings, "server.ssl.enabled", sslEnabledValue);
        appendPlaceholderWarning(warnings, "management.server.port", managementPortValue);

        boolean sslEnabled = "true".equalsIgnoreCase(sslEnabledValue.value);
        String port = normalizePort(portValue.value);
        String host = normalizeHost(addressValue.value);
        String combinedPath = combinePaths(contextPathValue.value, servletPathValue.value);
        String inferredBaseUrl = "";
        if (portValue.unresolved) {
            warnings.add("Base URL 推断失败: server.port 未能解析，原始值=" + portValue.raw);
        } else {
            if (port.isEmpty()) {
                port = "8080";
            }
            inferredBaseUrl = buildBaseUrl(sslEnabled, host, port, combinedPath);
        }

        return new IdeaServiceConfig(
            inferredBaseUrl,
            activeProfile,
            joinSources(sourceFiles),
            runOverrides.name,
            host,
            port,
            normalizePath(contextPathValue.value),
            normalizePath(servletPathValue.value),
            sslEnabled,
            normalizePort(managementPortValue.value),
            warnings
        );
    }

    private List<ConfigDocument> collectConfigDocuments() throws IOException {
        List<ConfigDocument> documents = new ArrayList<ConfigDocument>();
        for (VirtualFile root : ProjectRootManager.getInstance(project).getContentRoots()) {
            VfsUtilCore.iterateChildrenRecursively(root, null, fileOrDir -> {
                if (fileOrDir.isDirectory()) {
                    String name = fileOrDir.getName();
                    return !".git".equals(name) && !".idea".equals(name) && !"target".equals(name) && !"build".equals(name) && !"out".equals(name);
                }
                if (!isConfigFile(fileOrDir.getName())) {
                    return true;
                }
                try {
                    documents.addAll(readConfigFile(fileOrDir));
                } catch (IOException ignore) {
                }
                return true;
            });
        }
        Collections.sort(documents, (left, right) -> left.orderKey.compareTo(right.orderKey));
        return documents;
    }

    private List<ConfigDocument> readConfigFile(VirtualFile file) throws IOException {
        String relativePath = relativize(file);
        String text = new String(file.contentsToByteArray(), StandardCharsets.UTF_8);
        List<ConfigDocument> documents = new ArrayList<ConfigDocument>();
        if (file.getName().endsWith(".properties")) {
            Map<String, String> values = loadProperties(text);
            documents.add(new ConfigDocument(relativePath, determineDocumentProfile(file.getName(), values), values));
            return documents;
        }

        List<Map<String, String>> yamlDocuments = loadYamlDocuments(text);
        for (Map<String, String> values : yamlDocuments) {
            documents.add(new ConfigDocument(relativePath, determineDocumentProfile(file.getName(), values), values));
        }
        return documents;
    }

    private Map<String, String> loadProperties(String text) throws IOException {
        Properties properties = new Properties();
        properties.load(new StringReader(text));
        Map<String, String> values = new LinkedHashMap<String, String>();
        for (String name : properties.stringPropertyNames()) {
            values.put(name, properties.getProperty(name));
        }
        return values;
    }

    private List<Map<String, String>> loadYamlDocuments(String text) {
        List<Map<String, String>> documents = new ArrayList<Map<String, String>>();
        Map<String, String> current = new LinkedHashMap<String, String>();
        List<YamlLevel> levels = new ArrayList<YamlLevel>();
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            if ("---".equals(trimmed)) {
                if (!current.isEmpty()) {
                    documents.add(current);
                }
                current = new LinkedHashMap<String, String>();
                levels.clear();
                continue;
            }
            int indent = countLeadingSpaces(line);
            while (!levels.isEmpty() && indent <= levels.get(levels.size() - 1).indent) {
                levels.remove(levels.size() - 1);
            }
            int colonIndex = trimmed.indexOf(':');
            if (colonIndex < 0) {
                continue;
            }
            String key = trimmed.substring(0, colonIndex).trim();
            String value = trimmed.substring(colonIndex + 1).trim();
            if (value.isEmpty()) {
                levels.add(new YamlLevel(indent, key));
                continue;
            }
            StringBuilder fullKey = new StringBuilder();
            for (YamlLevel level : levels) {
                if (fullKey.length() > 0) {
                    fullKey.append('.');
                }
                fullKey.append(level.key);
            }
            if (fullKey.length() > 0) {
                fullKey.append('.');
            }
            fullKey.append(key);
            current.put(fullKey.toString(), stripQuotes(value));
        }
        if (!current.isEmpty()) {
            documents.add(current);
        }
        return documents;
    }

    private String determineDocumentProfile(String fileName, Map<String, String> values) {
        Matcher matcher = PROFILE_FILE_PATTERN.matcher(fileName);
        if (matcher.find()) {
            return matcher.group(1);
        }
        String profile = firstNonEmpty(
            values.get("spring.config.activate.on-profile"),
            values.get("spring.profiles")
        );
        return normalizeProfile(profile);
    }

    private String resolveActiveProfile(List<ConfigDocument> documents, RunConfigurationOverrides runOverrides) {
        if (!isBlank(runOverrides.activeProfile)) {
            return normalizeProfile(runOverrides.activeProfile);
        }
        for (ConfigDocument document : documents) {
            if (!document.isDefaultProfile()) {
                continue;
            }
            String profile = firstNonEmpty(
                document.values.get("spring.profiles.active"),
                document.values.get("profiles.active")
            );
            if (!isBlank(profile)) {
                return normalizeProfile(profile);
            }
        }
        return "default";
    }

    private void mergeDocuments(Map<String, String> mergedValues,
                                Set<String> sourceFiles,
                                List<ConfigDocument> documents,
                                List<String> activeProfiles,
                                boolean baseOnly) {
        for (ConfigDocument document : documents) {
            if (baseOnly) {
                if (!document.isDefaultProfile()) {
                    continue;
                }
            } else if (document.isDefaultProfile() || !matchesActiveProfile(document.profile, activeProfiles)) {
                continue;
            }
            mergedValues.putAll(document.values);
            sourceFiles.add(document.sourceFile);
        }
    }

    private void mergeRunOverrides(Map<String, String> mergedValues,
                                   Set<String> sourceFiles,
                                   RunConfigurationOverrides runOverrides) {
        if (runOverrides.values.isEmpty()) {
            return;
        }
        mergedValues.putAll(runOverrides.values);
        if (!isBlank(runOverrides.name)) {
            sourceFiles.add("运行配置:" + runOverrides.name);
        }
    }

    private RunConfigurationOverrides readRunConfigurationOverrides() {
        RunConfigurationOverrides overrides = new RunConfigurationOverrides();
        RunManager runManager = RunManager.getInstance(project);
        RunnerAndConfigurationSettings settings = runManager.getSelectedConfiguration();
        if (settings == null && !runManager.getAllSettings().isEmpty()) {
            settings = runManager.getAllSettings().get(0);
        }
        if (settings == null || settings.getConfiguration() == null) {
            return overrides;
        }
        overrides.name = settings.getName();
        Object configuration = settings.getConfiguration();
        parseVmParameters(overrides, invokeStringMethod(configuration, "getVMParameters"));
        parseProgramParameters(overrides, invokeStringMethod(configuration, "getProgramParameters"));
        return overrides;
    }

    private void parseVmParameters(RunConfigurationOverrides overrides, String text) {
        for (String token : tokenize(text)) {
            if (!token.startsWith("-D")) {
                continue;
            }
            int equalsIndex = token.indexOf('=');
            if (equalsIndex <= 2) {
                continue;
            }
            overrides.values.put(token.substring(2, equalsIndex), stripQuotes(token.substring(equalsIndex + 1)));
        }
        if (overrides.values.containsKey("spring.profiles.active")) {
            overrides.activeProfile = overrides.values.get("spring.profiles.active");
        }
    }

    private void parseProgramParameters(RunConfigurationOverrides overrides, String text) {
        List<String> tokens = tokenize(text);
        for (int i = 0; i < tokens.size(); i++) {
            String token = tokens.get(i);
            if (!token.startsWith("--")) {
                continue;
            }
            String key;
            String value;
            int equalsIndex = token.indexOf('=');
            if (equalsIndex > 2) {
                key = token.substring(2, equalsIndex);
                value = token.substring(equalsIndex + 1);
            } else if (i + 1 < tokens.size()) {
                key = token.substring(2);
                value = tokens.get(++i);
            } else {
                continue;
            }
            overrides.values.put(key, stripQuotes(value));
        }
        if (overrides.values.containsKey("spring.profiles.active")) {
            overrides.activeProfile = overrides.values.get("spring.profiles.active");
        }
    }

    private List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<String>();
        if (isBlank(text)) {
            return tokens;
        }
        StringBuilder current = new StringBuilder();
        boolean inQuote = false;
        char quoteChar = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (inQuote) {
                if (ch == quoteChar) {
                    inQuote = false;
                } else {
                    current.append(ch);
                }
                continue;
            }
            if (ch == '"' || ch == '\'') {
                inQuote = true;
                quoteChar = ch;
                continue;
            }
            if (Character.isWhitespace(ch)) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
                continue;
            }
            current.append(ch);
        }
        if (current.length() > 0) {
            tokens.add(current.toString());
        }
        return tokens;
    }

    private PlaceholderValue resolveValue(String raw) {
        if (raw == null) {
            return new PlaceholderValue("", false, false, "");
        }
        String trimmed = stripQuotes(raw.trim());
        Matcher matcher = PLACEHOLDER_PATTERN.matcher(trimmed);
        if (!matcher.matches()) {
            return new PlaceholderValue(trimmed, false, false, trimmed);
        }
        String defaultValue = matcher.group(2);
        if (defaultValue != null) {
            return new PlaceholderValue(defaultValue, true, false, trimmed);
        }
        return new PlaceholderValue("", true, true, trimmed);
    }

    private void appendPlaceholderWarning(List<String> warnings, String key, PlaceholderValue value) {
        if (value.unresolved) {
            warnings.add("配置项 " + key + " 使用了未解析占位符: " + value.raw);
        }
    }

    private boolean matchesActiveProfile(String profile, List<String> activeProfiles) {
        if (isBlank(profile) || "default".equals(profile)) {
            return false;
        }
        if (activeProfiles.isEmpty()) {
            return false;
        }
        for (String candidate : splitProfiles(profile)) {
            if (activeProfiles.contains(candidate)) {
                return true;
            }
        }
        return false;
    }

    private List<String> splitProfiles(String profileText) {
        List<String> profiles = new ArrayList<String>();
        if (isBlank(profileText)) {
            return profiles;
        }
        String[] parts = profileText.split(",");
        for (String part : parts) {
            String trimmed = normalizeProfile(part);
            if (!isBlank(trimmed) && !"default".equals(trimmed) && !profiles.contains(trimmed)) {
                profiles.add(trimmed);
            }
        }
        return profiles;
    }

    private String buildBaseUrl(boolean sslEnabled, String host, String port, String combinedPath) {
        StringBuilder builder = new StringBuilder();
        builder.append(sslEnabled ? "https://" : "http://");
        builder.append(isBlank(host) ? "localhost" : host);
        builder.append(':').append(isBlank(port) ? "8080" : port);
        builder.append(isBlank(combinedPath) ? "" : combinedPath);
        return builder.toString();
    }

    private String normalizeHost(String host) {
        if (isBlank(host) || "0.0.0.0".equals(host) || "::".equals(host) || "::0".equals(host)) {
            return "localhost";
        }
        return stripQuotes(host.trim());
    }

    private String normalizePort(String port) {
        if (isBlank(port)) {
            return "";
        }
        return stripQuotes(port.trim());
    }

    private String combinePaths(String contextPath, String servletPath) {
        String left = normalizePath(contextPath);
        String right = normalizePath(servletPath);
        if (isBlank(left)) {
            return isBlank(right) ? "" : right;
        }
        if (isBlank(right)) {
            return left;
        }
        if ("/".equals(left)) {
            return right;
        }
        if ("/".equals(right)) {
            return left;
        }
        return left + (right.startsWith("/") ? right : ("/" + right));
    }

    private String normalizePath(String path) {
        if (isBlank(path) || "/".equals(path.trim())) {
            return "";
        }
        String normalized = stripQuotes(path.trim());
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        while (normalized.contains("//")) {
            normalized = normalized.replace("//", "/");
        }
        if (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private boolean isConfigFile(String fileName) {
        return (fileName.startsWith("application") || fileName.startsWith("bootstrap"))
            && (fileName.endsWith(".yml") || fileName.endsWith(".yaml") || fileName.endsWith(".properties"));
    }

    private int countLeadingSpaces(String line) {
        int count = 0;
        while (count < line.length() && line.charAt(count) == ' ') {
            count++;
        }
        return count;
    }

    private String relativize(VirtualFile file) {
        try {
            return projectRoot.relativize(Path.of(file.getPath())).toString();
        } catch (Exception ignore) {
            return file.getPath();
        }
    }

    private String normalizeProfile(String profile) {
        if (isBlank(profile)) {
            return "default";
        }
        return stripQuotes(profile.trim());
    }

    private String joinSources(Set<String> sources) {
        if (sources.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        boolean first = true;
        for (String source : sources) {
            if (!first) {
                builder.append(" -> ");
            }
            first = false;
            builder.append(source);
        }
        return builder.toString();
    }

    private String invokeStringMethod(Object target, String methodName) {
        if (target == null) {
            return "";
        }
        try {
            Object value = target.getClass().getMethod(methodName).invoke(target);
            return value == null ? "" : String.valueOf(value);
        } catch (Exception ignore) {
            return "";
        }
    }

    private String stripQuotes(String value) {
        if (value == null || value.length() < 2) {
            return value;
        }
        if ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'"))) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private String firstNonEmpty(String... values) {
        for (String value : values) {
            if (!isBlank(value)) {
                return value;
            }
        }
        return "";
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static final class ConfigDocument {
        private final String sourceFile;
        private final String profile;
        private final Map<String, String> values;
        private final String orderKey;

        private ConfigDocument(String sourceFile, String profile, Map<String, String> values) {
            this.sourceFile = sourceFile;
            this.profile = profile == null ? "default" : profile;
            this.values = values == null ? Collections.<String, String>emptyMap() : values;
            this.orderKey = sourceFile + "#" + this.profile;
        }

        private boolean isDefaultProfile() {
            return isBlank(profile) || "default".equals(profile);
        }

        private boolean isBlank(String value) {
            return value == null || value.trim().isEmpty();
        }
    }

    private static final class YamlLevel {
        private final int indent;
        private final String key;

        private YamlLevel(int indent, String key) {
            this.indent = indent;
            this.key = key;
        }
    }

    private static final class PlaceholderValue {
        private final String value;
        private final boolean placeholder;
        private final boolean unresolved;
        private final String raw;

        private PlaceholderValue(String value, boolean placeholder, boolean unresolved, String raw) {
            this.value = value;
            this.placeholder = placeholder;
            this.unresolved = unresolved;
            this.raw = raw;
        }
    }

    private static final class RunConfigurationOverrides {
        private final Map<String, String> values = new LinkedHashMap<String, String>();
        private String activeProfile = "";
        private String name = "";
    }
}
