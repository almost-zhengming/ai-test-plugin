package com.aitest.plugin.idea;

import com.intellij.openapi.project.Project;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

final class PluginFileLogger {

    private static final DateTimeFormatter TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final Path pluginLogPath;
    private final Path aiInteractionLogPath;

    private PluginFileLogger(Path pluginLogPath, Path aiInteractionLogPath) {
        this.pluginLogPath = pluginLogPath;
        this.aiInteractionLogPath = aiInteractionLogPath;
    }

    static PluginFileLogger create(Project project) {
        if (project == null || project.getBasePath() == null) {
            return new PluginFileLogger(null, null);
        }
        Path logDir = Path.of(project.getBasePath(), ".idea", "aitest", "logs");
        return new PluginFileLogger(logDir.resolve("plugin.log"), logDir.resolve("ai-interaction.log"));
    }

    void appendPlugin(String message) {
        append(pluginLogPath, message);
    }

    void appendAi(String message) {
        append(aiInteractionLogPath, message);
    }

    Path getPluginLogPath() {
        return pluginLogPath;
    }

    Path getAiInteractionLogPath() {
        return aiInteractionLogPath;
    }

    private void append(Path path, String message) {
        if (path == null || message == null || message.trim().isEmpty()) {
            return;
        }
        try {
            Files.createDirectories(path.getParent());
            String line = "[" + TIMESTAMP_FORMATTER.format(LocalDateTime.now()) + "] " + message + System.lineSeparator();
            Files.write(path, line.getBytes(StandardCharsets.UTF_8),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);
        } catch (IOException ignore) {
        }
    }
}
