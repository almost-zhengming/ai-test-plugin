package com.aitest.plugin.idea;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

final class IdeaExternalJavaLocator {

    private IdeaExternalJavaLocator() {
    }

    static Path findJava17Executable() {
        List<Path> candidates = new ArrayList<Path>();
        addPath(candidates, System.getenv("AITEST_JDBC_JAVA"));
        addPath(candidates, appendJavaBinary(System.getenv("JAVA_17_HOME")));
        addPath(candidates, appendJavaBinary(System.getenv("JDK_17")));
        addPath(candidates, appendJavaBinary(System.getenv("JAVA_HOME")));
        collectSdkmanCandidates(candidates);
        collectMacOsJvmCandidates(candidates);
        addPath(candidates, "/usr/bin/java");

        for (Path candidate : candidates) {
            if (candidate == null || !Files.isRegularFile(candidate) || !Files.isExecutable(candidate)) {
                continue;
            }
            if (isJava17(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static void collectSdkmanCandidates(List<Path> candidates) {
        Path sdkmanDir = Paths.get(System.getProperty("user.home", ""), ".sdkman", "candidates", "java");
        if (!Files.isDirectory(sdkmanDir)) {
            return;
        }
        try {
            for (Path entry : Files.newDirectoryStream(sdkmanDir)) {
                addPath(candidates, entry.resolve("bin").resolve("java").toString());
            }
        } catch (Exception ignore) {
        }
    }

    private static void collectMacOsJvmCandidates(List<Path> candidates) {
        Path jvmDir = Paths.get("/Library/Java/JavaVirtualMachines");
        if (!Files.isDirectory(jvmDir)) {
            return;
        }
        try {
            for (Path entry : Files.newDirectoryStream(jvmDir)) {
                addPath(candidates, entry.resolve("Contents").resolve("Home").resolve("bin").resolve("java").toString());
            }
        } catch (Exception ignore) {
        }
    }

    private static boolean isJava17(Path javaExecutable) {
        Process process = null;
        try {
            process = new ProcessBuilder(javaExecutable.toString(), "-version")
                .redirectErrorStream(true)
                .start();
            BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), "UTF-8"));
            String line = reader.readLine();
            int exitCode = process.waitFor();
            if (exitCode != 0 || line == null) {
                return false;
            }
            return line.contains("\"17.") || line.contains(" version \"17");
        } catch (Exception exception) {
            return false;
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }

    private static String appendJavaBinary(String javaHome) {
        if (javaHome == null || javaHome.trim().isEmpty()) {
            return null;
        }
        return Paths.get(javaHome).resolve("bin").resolve("java").toString();
    }

    private static void addPath(List<Path> candidates, String pathText) {
        if (pathText == null || pathText.trim().isEmpty()) {
            return;
        }
        candidates.add(Paths.get(pathText));
    }
}
