package com.aitest.plugin.core.parser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class ProjectClassIndex {

    private final Path projectRoot;
    private final Map<String, List<Path>> classFilesBySimpleName;
    private final List<Path> allJavaFiles;

    private ProjectClassIndex(Path projectRoot, Map<String, List<Path>> classFilesBySimpleName, List<Path> allJavaFiles) {
        this.projectRoot = projectRoot;
        this.classFilesBySimpleName = classFilesBySimpleName;
        this.allJavaFiles = allJavaFiles;
    }

    static ProjectClassIndex build(Path projectRoot) throws IOException {
        Map<String, List<Path>> classFilesBySimpleName = new HashMap<String, List<Path>>();
        List<Path> allJavaFiles = new ArrayList<Path>();
        Files.walk(projectRoot)
            .filter(path -> Files.isRegularFile(path) && path.getFileName().toString().endsWith(".java"))
            .forEach(path -> {
                allJavaFiles.add(path);
                String fileName = path.getFileName().toString();
                String simpleName = fileName.substring(0, fileName.length() - 5);
                List<Path> paths = classFilesBySimpleName.get(simpleName);
                if (paths == null) {
                    paths = new ArrayList<Path>();
                    classFilesBySimpleName.put(simpleName, paths);
                }
                paths.add(path);
            });
        Collections.sort(allJavaFiles);
        return new ProjectClassIndex(projectRoot, classFilesBySimpleName, allJavaFiles);
    }

    Path getProjectRoot() {
        return projectRoot;
    }

    List<Path> getAllJavaFiles() {
        return allJavaFiles;
    }

    Path findBySimpleName(String simpleName) {
        List<Path> paths = classFilesBySimpleName.get(simpleName);
        if (paths == null || paths.isEmpty()) {
            return null;
        }
        Collections.sort(paths);
        return paths.get(0);
    }
}
