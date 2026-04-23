package com.aitest.plugin.core.parser;

import com.aitest.plugin.core.model.DatasourceConfig;
import com.aitest.plugin.core.model.DatasourceDetectionResult;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DatasourceConfigDetector {

    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("^\\$\\{([^:}]+)(?::([^}]*))?}$");

    private final Path projectRoot;

    public DatasourceConfigDetector(Path projectRoot) {
        this.projectRoot = projectRoot;
    }

    public DatasourceDetectionResult detect() throws IOException {
        List<DatasourceConfig> datasources = new ArrayList<DatasourceConfig>();
        List<String> warnings = new ArrayList<String>();

        List<Path> configFiles = findConfigFiles();
        for (Path file : configFiles) {
            String fileName = file.getFileName().toString();
            if (fileName.endsWith(".properties")) {
                Map<String, String> flatMap = loadProperties(file);
                DatasourceConfig config = buildConfig(file, determineProfile(file, flatMap), flatMap, warnings);
                if (config != null) {
                    datasources.add(config);
                }
            } else {
                for (Map<String, String> document : loadYamlDocuments(file)) {
                    DatasourceConfig config = buildConfig(file, determineProfile(file, document), document, warnings);
                    if (config != null) {
                        datasources.add(config);
                    }
                }
            }
        }

        return new DatasourceDetectionResult(datasources, warnings);
    }

    private List<Path> findConfigFiles() throws IOException {
        List<Path> files = new ArrayList<Path>();
        Files.walk(projectRoot)
            .filter(Files::isRegularFile)
            .forEach(path -> {
                String fileName = path.getFileName().toString();
                if (isConfigFile(fileName)) {
                    files.add(path);
                }
            });
        Collections.sort(files);
        return files;
    }

    private boolean isConfigFile(String fileName) {
        return fileName.startsWith("application") || fileName.startsWith("bootstrap");
    }

    private Map<String, String> loadProperties(Path file) throws IOException {
        Properties properties = new Properties();
        InputStream inputStream = Files.newInputStream(file);
        try {
            properties.load(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
        } finally {
            inputStream.close();
        }

        Map<String, String> flatMap = new LinkedHashMap<String, String>();
        for (String name : properties.stringPropertyNames()) {
            flatMap.put(name, properties.getProperty(name));
        }
        return flatMap;
    }

    private List<Map<String, String>> loadYamlDocuments(Path file) throws IOException {
        List<Map<String, String>> documents = new ArrayList<Map<String, String>>();
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);

        Map<String, String> currentDocument = new LinkedHashMap<String, String>();
        List<YamlLevel> levels = new ArrayList<YamlLevel>();
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            if ("---".equals(trimmed)) {
                if (!currentDocument.isEmpty()) {
                    documents.add(currentDocument);
                }
                currentDocument = new LinkedHashMap<String, String>();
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
            currentDocument.put(fullKey.toString(), stripQuotes(value));
        }

        if (!currentDocument.isEmpty()) {
            documents.add(currentDocument);
        }
        return documents;
    }

    private DatasourceConfig buildConfig(Path file,
                                         String profile,
                                         Map<String, String> values,
                                         List<String> warnings) {
        PlaceholderValue url = resolveValue(firstNonEmpty(
            values.get("spring.datasource.url"),
            values.get("spring.datasource.druid.url")
        ));
        PlaceholderValue username = resolveValue(firstNonEmpty(
            values.get("spring.datasource.username"),
            values.get("spring.datasource.druid.username")
        ));
        PlaceholderValue password = resolveValue(firstNonEmpty(
            values.get("spring.datasource.password"),
            values.get("spring.datasource.druid.password")
        ));
        PlaceholderValue driver = resolveValue(firstNonEmpty(
            values.get("spring.datasource.driver-class-name"),
            values.get("spring.datasource.driverClassName"),
            values.get("spring.datasource.druid.driver-class-name"),
            values.get("spring.datasource.druid.driverClassName")
        ));

        if (isEmpty(url.value) && isEmpty(username.value) && isEmpty(password.value) && isEmpty(driver.value)) {
            return null;
        }

        boolean usesPlaceholders = url.placeholder || username.placeholder || password.placeholder || driver.placeholder;
        boolean complete = !isEmpty(url.value) && !isEmpty(username.value) && !url.unresolved && !username.unresolved && !password.unresolved;

        addWarningIfNeeded(file, profile, "url", url, warnings);
        addWarningIfNeeded(file, profile, "username", username, warnings);
        addWarningIfNeeded(file, profile, "password", password, warnings);
        addWarningIfNeeded(file, profile, "driver-class-name", driver, warnings);

        return new DatasourceConfig(
            profile,
            projectRoot.relativize(file).toString(),
            url.value,
            username.value,
            password.value,
            driver.value,
            complete,
            usesPlaceholders
        );
    }

    private void addWarningIfNeeded(Path file,
                                    String profile,
                                    String key,
                                    PlaceholderValue value,
                                    List<String> warnings) {
        if (value.unresolved) {
            warnings.add(projectRoot.relativize(file).toString()
                + " [" + profile + "] has unresolved placeholder for spring.datasource." + key
                + ": " + value.raw);
        }
    }

    private String determineProfile(Path file, Map<String, String> values) {
        String fileName = file.getFileName().toString();
        Matcher matcher = Pattern.compile("^(?:application|bootstrap)-([^.]+)\\.(?:ya?ml|properties)$").matcher(fileName);
        if (matcher.find()) {
            return matcher.group(1);
        }
        String profile = firstNonEmpty(
            values.get("spring.config.activate.on-profile"),
            values.get("spring.profiles.active"),
            values.get("spring.profiles")
        );
        return isEmpty(profile) ? "default" : profile;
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

    private String stripQuotes(String value) {
        if (value == null || value.length() < 2) {
            return value;
        }
        if ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'"))) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private int countLeadingSpaces(String line) {
        int count = 0;
        while (count < line.length() && line.charAt(count) == ' ') {
            count++;
        }
        return count;
    }

    private String firstNonEmpty(String... values) {
        for (String value : values) {
            if (!isEmpty(value)) {
                return value;
            }
        }
        return "";
    }

    private boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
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

    private static final class YamlLevel {
        private final int indent;
        private final String key;

        private YamlLevel(int indent, String key) {
            this.indent = indent;
            this.key = key;
        }
    }
}
