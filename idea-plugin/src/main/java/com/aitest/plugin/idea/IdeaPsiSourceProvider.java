package com.aitest.plugin.idea;

import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.ApiEndpoint;
import com.aitest.plugin.core.source.SourceProvider;
import com.aitest.plugin.core.source.SourceSnippetReader;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.roots.ProjectRootManager;
import com.intellij.openapi.util.Computable;
import com.intellij.openapi.vfs.VfsUtilCore;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.PsiAnnotation;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiField;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiJavaFile;
import com.intellij.psi.PsiManager;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiMethodCallExpression;
import com.intellij.psi.PsiModifier;
import com.intellij.psi.PsiType;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.psi.search.PsiShortNamesCache;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.psi.util.PsiUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class IdeaPsiSourceProvider implements SourceProvider {

    private final Project project;
    private final SourceSnippetReader fallback;

    IdeaPsiSourceProvider(Project project, Path projectRoot) {
        this.project = project;
        this.fallback = new SourceSnippetReader(projectRoot);
    }

    @Override
    public String readEndpointMethod(final ApiEndpoint endpoint) throws IOException {
        String source = runReadAction(new Computable<String>() {
            @Override
            public String compute() {
                PsiClass psiClass = findControllerClass(endpoint);
                PsiMethod method = psiClass == null ? null : findMethod(psiClass, endpoint.getMethodName());
                return method == null ? "" : method.getText();
            }
        });
        return isEmpty(source) ? fallback.readEndpointMethod(endpoint) : source;
    }

    @Override
    public String readClass(final String className) throws IOException {
        String source = runReadAction(new Computable<String>() {
            @Override
            public String compute() {
                PsiClass psiClass = findClass(className);
                return psiClass == null ? "" : psiClass.getText();
            }
        });
        return isEmpty(source) ? fallback.readClass(className) : source;
    }

    @Override
    public String readClassBySimpleName(String className) throws IOException {
        return readClass(className);
    }

    @Override
    public String readMethod(final String className, final String methodName) throws IOException {
        String source = runReadAction(new Computable<String>() {
            @Override
            public String compute() {
                PsiClass psiClass = findClass(className);
                PsiMethod method = psiClass == null ? null : findMethod(psiClass, methodName);
                return method == null ? "" : method.getText();
            }
        });
        return isEmpty(source) ? fallback.readMethod(className, methodName) : source;
    }

    @Override
    public String readClassStructure(final String className) throws IOException {
        String source = runReadAction(new Computable<String>() {
            @Override
            public String compute() {
                PsiClass psiClass = findClass(className);
                if (psiClass == null) {
                    return "";
                }
                StringBuilder builder = new StringBuilder();
                builder.append("Class: ").append(psiClass.getName()).append('\n')
                    .append("Methods").append('\n');
                for (PsiMethod method : psiClass.getMethods()) {
                    builder.append("- ").append(toSignature(method)).append('\n');
                }
                return builder.toString().trim();
            }
        });
        return isEmpty(source) ? fallback.readClassStructure(className) : source;
    }

    @Override
    public String readDto(String className, ApiAnalysisResult analysisResult, int maxDepth) throws IOException {
        final String dtoName = className;
        String source = runReadAction(new Computable<String>() {
            @Override
            public String compute() {
                PsiClass psiClass = findClass(dtoName);
                if (psiClass == null) {
                    return "";
                }
                StringBuilder builder = new StringBuilder();
                appendDto(builder, psiClass, 0, Math.max(1, maxDepth), new LinkedHashSet<String>());
                return builder.toString().trim();
            }
        });
        return isEmpty(source) ? fallback.readDto(className, analysisResult, maxDepth) : source;
    }

    @Override
    public String readConfig(String fileNameFilter) throws IOException {
        final String normalizedFilter = fileNameFilter == null ? "" : fileNameFilter.trim().toLowerCase(Locale.ROOT);
        String source = runReadAction(new Computable<String>() {
            @Override
            public String compute() {
                List<VirtualFile> matches = new ArrayList<VirtualFile>();
                for (VirtualFile root : ProjectRootManager.getInstance(project).getContentRoots()) {
                    VfsUtilCore.iterateChildrenRecursively(root, null, fileOrDir -> {
                        if (fileOrDir.isDirectory()) {
                            String name = fileOrDir.getName();
                            return !".git".equals(name) && !".idea".equals(name) && !"target".equals(name)
                                && !"build".equals(name) && !"out".equals(name);
                        }
                        if (!isConfigFile(fileOrDir.getName(), normalizedFilter)) {
                            return true;
                        }
                        matches.add(fileOrDir);
                        return true;
                    });
                }
                if (matches.isEmpty()) {
                    return "";
                }
                Collections.sort(matches, (left, right) -> left.getPath().compareTo(right.getPath()));
                StringBuilder builder = new StringBuilder();
                for (int i = 0; i < matches.size(); i++) {
                    if (i > 0) {
                        builder.append('\n').append('\n');
                    }
                    VirtualFile file = matches.get(i);
                    String text = readVirtualFileText(file);
                    if (isEmpty(text)) {
                        continue;
                    }
                    builder.append("### ").append(relativize(file)).append('\n')
                        .append(text.trim());
                }
                return builder.toString().trim();
            }
        });
        return isEmpty(source) ? fallback.readConfig(fileNameFilter) : source;
    }

    @Override
    public String readMapperXml(String className) throws IOException {
        final String targetName = className;
        String source = runReadAction(new Computable<String>() {
            @Override
            public String compute() {
                if (isEmpty(targetName)) {
                    return "";
                }
                String normalized = stripGenericSuffix(targetName).trim();
                VirtualFile match = findMapperXmlByQualifiedName(normalized);
                if (match == null) {
                    match = findMapperXmlBySimpleName(simpleName(normalized));
                }
                return match == null ? "" : readVirtualFileText(match).trim();
            }
        });
        return isEmpty(source) ? fallback.readMapperXml(className) : source;
    }

    @Override
    public String readCallChain(String className, String methodName, int maxDepth) throws IOException {
        final String targetClass = className;
        final String targetMethod = methodName;
        String source = runReadAction(new Computable<String>() {
            @Override
            public String compute() {
                PsiClass psiClass = findClass(targetClass);
                PsiMethod method = psiClass == null ? null : findMethod(psiClass, targetMethod);
                if (method == null) {
                    return "";
                }
                StringBuilder builder = new StringBuilder();
                appendCallChain(builder, method, 0, Math.max(0, maxDepth), new LinkedHashSet<String>());
                return builder.toString().trim();
            }
        });
        return isEmpty(source) ? fallback.readCallChain(className, methodName, maxDepth) : source;
    }

    @Override
    public Map<String, String> readEndpointContext(ApiEndpoint endpoint,
                                                   ApiAnalysisResult analysisResult,
                                                   int maxRelatedClasses,
                                                   int maxDepth) throws IOException {
        final ApiEndpoint targetEndpoint = endpoint;
        final ApiAnalysisResult targetAnalysisResult = analysisResult;
        final int targetMaxRelatedClasses = maxRelatedClasses;
        final int targetMaxDepth = maxDepth;
        Map<String, String> psiSources = runReadAction(new Computable<Map<String, String>>() {
            @Override
            public Map<String, String> compute() {
                return new IdeaPsiContextResolver(project)
                    .resolve(targetEndpoint, targetAnalysisResult, targetMaxRelatedClasses, targetMaxDepth);
            }
        });
        Map<String, String> fallbackSources = fallback.readEndpointContext(endpoint, analysisResult, maxRelatedClasses, maxDepth);
        if (psiSources == null || psiSources.isEmpty()) {
            return fallbackSources;
        }
        if (fallbackSources != null && !fallbackSources.isEmpty()) {
            for (Map.Entry<String, String> entry : fallbackSources.entrySet()) {
                if (isEmpty(entry.getKey()) || isEmpty(entry.getValue()) || psiSources.containsKey(entry.getKey())) {
                    continue;
                }
                psiSources.put(entry.getKey(), entry.getValue());
            }
        }
        return psiSources;
    }

    private PsiClass findControllerClass(ApiEndpoint endpoint) {
        if (endpoint == null || isEmpty(endpoint.getSourceFile())) {
            return null;
        }
        VirtualFile virtualFile = LocalFileSystem.getInstance().findFileByPath(endpoint.getSourceFile());
        if (virtualFile == null) {
            return null;
        }
        PsiFile psiFile = PsiManager.getInstance(project).findFile(virtualFile);
        if (!(psiFile instanceof PsiJavaFile)) {
            return null;
        }
        for (PsiClass psiClass : ((PsiJavaFile) psiFile).getClasses()) {
            if (endpoint.getControllerClass().equals(psiClass.getName())) {
                return psiClass;
            }
        }
        return null;
    }

    private PsiClass findClass(String className) {
        if (isEmpty(className)) {
            return null;
        }
        String trimmed = className.trim();
        PsiClass qualified = JavaPsiFacade.getInstance(project).findClass(trimmed, GlobalSearchScope.projectScope(project));
        if (qualified != null) {
            return qualified;
        }
        String simpleName = simpleName(trimmed);
        PsiClass[] classes = PsiShortNamesCache.getInstance(project).getClassesByName(simpleName, GlobalSearchScope.projectScope(project));
        return classes.length == 0 ? null : classes[0];
    }

    private PsiMethod findMethod(PsiClass psiClass, String methodName) {
        if (psiClass == null || isEmpty(methodName)) {
            return null;
        }
        PsiMethod[] methods = psiClass.findMethodsByName(methodName, false);
        return methods.length == 0 ? null : methods[0];
    }

    private VirtualFile findMapperXmlByQualifiedName(String className) {
        if (isEmpty(className) || className.indexOf('.') < 0) {
            return null;
        }
        String relativePath = className.replace('.', '/') + ".xml";
        List<VirtualFile> matches = findFiles(file -> file.getPath().replace('\\', '/').endsWith(relativePath));
        return matches.isEmpty() ? null : matches.get(0);
    }

    private VirtualFile findMapperXmlBySimpleName(String simpleName) {
        if (isEmpty(simpleName)) {
            return null;
        }
        List<VirtualFile> matches = findFiles(file -> (simpleName + ".xml").equals(file.getName()));
        return matches.isEmpty() ? null : matches.get(0);
    }

    private List<VirtualFile> findFiles(FileMatcher matcher) {
        List<VirtualFile> matches = new ArrayList<VirtualFile>();
        for (VirtualFile root : ProjectRootManager.getInstance(project).getContentRoots()) {
            VfsUtilCore.iterateChildrenRecursively(root, null, fileOrDir -> {
                if (fileOrDir.isDirectory()) {
                    String name = fileOrDir.getName();
                    return !".git".equals(name) && !".idea".equals(name) && !"target".equals(name)
                        && !"build".equals(name) && !"out".equals(name);
                }
                if (matcher.matches(fileOrDir)) {
                    matches.add(fileOrDir);
                }
                return true;
            });
        }
        Collections.sort(matches, (left, right) -> left.getPath().compareTo(right.getPath()));
        return matches;
    }

    private String toSignature(PsiMethod method) {
        String text = method == null ? "" : method.getText();
        int braceIndex = text.indexOf('{');
        String signature = braceIndex >= 0 ? text.substring(0, braceIndex) : text;
        return signature.replace('\n', ' ')
            .replace('\r', ' ')
            .replaceAll("\\s+", " ")
            .trim();
    }

    private void appendDto(StringBuilder builder,
                           PsiClass psiClass,
                           int depth,
                           int maxDepth,
                           Set<String> visited) {
        if (psiClass == null) {
            return;
        }
        String className = psiClass.getName();
        if (isEmpty(className) || visited.contains(className)) {
            return;
        }
        visited.add(className);
        if (builder.length() > 0) {
            builder.append('\n').append('\n');
        }
        builder.append("DTO: ").append(className).append('\n');
        for (PsiField field : psiClass.getAllFields()) {
            if (field.hasModifierProperty(PsiModifier.STATIC)) {
                continue;
            }
            List<String> constraints = extractConstraints(field);
            builder.append("- ")
                .append(field.getType().getPresentableText()).append(' ')
                .append(field.getName())
                .append(" required=").append(isRequired(constraints));
            if (!constraints.isEmpty()) {
                builder.append(" constraints=").append(constraints);
            }
            builder.append('\n');
        }
        if (depth >= maxDepth - 1) {
            return;
        }
        for (PsiField field : psiClass.getAllFields()) {
            if (field.hasModifierProperty(PsiModifier.STATIC)) {
                continue;
            }
            PsiClass nestedClass = resolvePsiClass(field.getType());
            if (nestedClass != null && !isJavaBuiltinType(nestedClass.getName())) {
                appendDto(builder, nestedClass, depth + 1, maxDepth, visited);
            }
        }
    }

    private List<String> extractConstraints(PsiField field) {
        List<String> constraints = new ArrayList<String>();
        if (field == null) {
            return constraints;
        }
        for (PsiAnnotation annotation : field.getAnnotations()) {
            String qualifiedName = annotation.getQualifiedName();
            String shortName = qualifiedName == null ? annotation.getText() : simpleName(qualifiedName);
            if (isValidationAnnotation(shortName) || "Valid".equals(shortName)) {
                constraints.add(formatAnnotation(annotation, shortName));
            }
        }
        return constraints;
    }

    private String formatAnnotation(PsiAnnotation annotation, String shortName) {
        String text = annotation == null ? "" : annotation.getText();
        if (isEmpty(text)) {
            return shortName;
        }
        String normalized = text.replace('\n', ' ')
            .replace('\r', ' ')
            .replaceAll("\\s+", " ")
            .trim();
        return normalized.startsWith("@") ? normalized.substring(1) : normalized;
    }

    private boolean isValidationAnnotation(String shortName) {
        return "NotNull".equals(shortName)
            || "NotBlank".equals(shortName)
            || "NotEmpty".equals(shortName)
            || "Size".equals(shortName)
            || "Pattern".equals(shortName)
            || "Min".equals(shortName)
            || "Max".equals(shortName)
            || "Email".equals(shortName)
            || "Length".equals(shortName);
    }

    private boolean isRequired(List<String> constraints) {
        for (String constraint : constraints) {
            if (constraint.startsWith("NotNull") || constraint.startsWith("NotBlank") || constraint.startsWith("NotEmpty")) {
                return true;
            }
        }
        return false;
    }

    private void appendCallChain(StringBuilder builder,
                                 PsiMethod method,
                                 int depth,
                                 int maxDepth,
                                 Set<String> visited) {
        if (method == null || method.getContainingClass() == null) {
            return;
        }
        String className = method.getContainingClass().getName();
        String visitKey = className + "#" + method.getName();
        if (visited.contains(visitKey)) {
            return;
        }
        visited.add(visitKey);
        if (builder.length() > 0) {
            builder.append('\n').append('\n');
        }
        builder.append("Depth ").append(depth).append(": ")
            .append(className).append('#').append(method.getName()).append('\n')
            .append(method.getText().trim());
        if (depth >= maxDepth) {
            return;
        }
        for (PsiMethodCallExpression callExpression : PsiTreeUtil.findChildrenOfType(method, PsiMethodCallExpression.class)) {
            PsiMethod resolved = callExpression.resolveMethod();
            if (resolved == null || resolved.getContainingClass() == null) {
                continue;
            }
            if (!isProjectClass(resolved.getContainingClass())) {
                continue;
            }
            appendCallChain(builder, resolved, depth + 1, maxDepth, visited);
        }
    }

    private PsiClass resolvePsiClass(PsiType type) {
        if (type == null) {
            return null;
        }
        PsiClass psiClass = PsiUtil.resolveClassInType(type);
        if (psiClass != null) {
            return psiClass;
        }
        return findClass(type.getPresentableText());
    }

    private boolean isProjectClass(PsiClass psiClass) {
        if (psiClass == null || psiClass.getContainingFile() == null || psiClass.getContainingFile().getVirtualFile() == null) {
            return false;
        }
        return GlobalSearchScope.projectScope(project).contains(psiClass.getContainingFile().getVirtualFile());
    }

    private boolean isJavaBuiltinType(String className) {
        if (isEmpty(className)) {
            return true;
        }
        return "String".equals(className)
            || "Long".equals(className)
            || "Integer".equals(className)
            || "Boolean".equals(className)
            || "Double".equals(className)
            || "Float".equals(className)
            || "Object".equals(className)
            || "List".equals(className)
            || "Set".equals(className)
            || "Map".equals(className)
            || "Collection".equals(className)
            || "Optional".equals(className);
    }

    private String simpleName(String className) {
        if (className == null) {
            return "";
        }
        String trimmed = stripGenericSuffix(className).trim();
        int lastDot = trimmed.lastIndexOf('.');
        return lastDot >= 0 ? trimmed.substring(lastDot + 1) : trimmed;
    }

    private String stripGenericSuffix(String className) {
        if (className == null) {
            return "";
        }
        String trimmed = className.trim();
        int genericIndex = trimmed.indexOf('<');
        return genericIndex >= 0 ? trimmed.substring(0, genericIndex) : trimmed;
    }

    private boolean isConfigFile(String fileName, String normalizedFilter) {
        if (isEmpty(fileName)) {
            return false;
        }
        String normalizedName = fileName.toLowerCase(Locale.ROOT);
        boolean isConfig = normalizedName.startsWith("application")
            && (normalizedName.endsWith(".yml") || normalizedName.endsWith(".yaml") || normalizedName.endsWith(".properties"));
        if (!isConfig) {
            return false;
        }
        return isEmpty(normalizedFilter) || normalizedName.contains(normalizedFilter);
    }

    private String readVirtualFileText(VirtualFile file) {
        if (file == null || file.isDirectory()) {
            return "";
        }
        PsiFile psiFile = PsiManager.getInstance(project).findFile(file);
        if (psiFile != null) {
            return psiFile.getText();
        }
        try {
            return new String(file.contentsToByteArray(), StandardCharsets.UTF_8);
        } catch (IOException ignore) {
            return "";
        }
    }

    private String relativize(VirtualFile file) {
        if (file == null || project.getBasePath() == null) {
            return file == null ? "" : file.getPath();
        }
        String path = file.getPath();
        String basePath = project.getBasePath().replace('\\', '/');
        String normalizedPath = path.replace('\\', '/');
        if (normalizedPath.startsWith(basePath + "/")) {
            return normalizedPath.substring(basePath.length() + 1);
        }
        return normalizedPath;
    }

    private <T> T runReadAction(final Computable<T> computable) {
        return ApplicationManager.getApplication().<T>runReadAction(new Computable<T>() {
            @Override
            public T compute() {
                return computable.compute();
            }
        });
    }

    private boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private interface FileMatcher {

        boolean matches(VirtualFile file);
    }
}
