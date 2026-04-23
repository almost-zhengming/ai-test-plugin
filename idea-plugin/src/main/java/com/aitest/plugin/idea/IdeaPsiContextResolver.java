package com.aitest.plugin.idea;

import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.ApiEndpoint;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;

import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class IdeaPsiContextResolver {

    private static final List<String> DEPENDENCY_SUFFIXES = Arrays.asList(
        "service", "mapper", "repository", "dao", "client", "facade", "manager"
    );
    private static final Pattern FIELD_DECLARATION_PATTERN = Pattern.compile(
        "(?:private|protected|public)\\s+(?:final\\s+)?([A-Z][A-Za-z0-9_]*)\\s+(\\w+)\\s*(?:=|;)"
    );

    private final Project project;

    IdeaPsiContextResolver(Project project) {
        this.project = project;
    }

    Map<String, String> resolve(ApiEndpoint endpoint,
                                ApiAnalysisResult analysisResult,
                                int maxClasses,
                                int maxDepth) {
        LinkedHashMap<String, String> sources = new LinkedHashMap<String, String>();
        if (endpoint == null || isEmpty(endpoint.getSourceFile())) {
            return sources;
        }
        try {
            Object controllerClass = findControllerClass(endpoint);
            if (controllerClass == null) {
                return sources;
            }
            Object endpointMethod = findMethod(controllerClass, endpoint.getMethodName());
            String methodText = endpointMethod == null ? "" : safeString(invoke(endpointMethod, "getText"));
            String controllerText = safeString(invoke(controllerClass, "getText"));

            sources.put(endpoint.getControllerClass() + "#" + endpoint.getMethodName(), trim(methodText));
            sources.put(endpoint.getControllerClass(), trim(controllerText));

            LinkedHashSet<String> visited = new LinkedHashSet<String>();
            visited.add(endpoint.getControllerClass());
            List<ClassDepth> queue = new ArrayList<ClassDepth>();

            Map<String, String> fieldTypes = extractControllerFieldTypes(controllerClass);
            for (Map.Entry<String, String> entry : fieldTypes.entrySet()) {
                if (containsWord(methodText, entry.getKey())) {
                    enqueueBySimpleName(queue, visited, entry.getValue(), 1);
                }
            }
            if (analysisResult != null && !isEmpty(endpoint.getRequestBodyType())) {
                enqueueBySimpleName(queue, visited, endpoint.getRequestBodyType(), 0);
            }

            int added = 0;
            for (int i = 0; i < queue.size() && added < maxClasses; i++) {
                ClassDepth classDepth = queue.get(i);
                Object psiClass = findClassBySimpleName(classDepth.className);
                if (psiClass == null) {
                    continue;
                }
                String source = safeString(invoke(psiClass, "getText"));
                sources.put(classDepth.className, trim(source));
                added++;
                if (classDepth.depth >= maxDepth) {
                    continue;
                }
                Map<String, String> nestedFields = extractFieldTypeByName(source);
                for (Map.Entry<String, String> entry : nestedFields.entrySet()) {
                    if (containsWord(source, entry.getKey()) && isLikelyDependency(entry.getValue())) {
                        enqueueBySimpleName(queue, visited, entry.getValue(), classDepth.depth + 1);
                    }
                }
                for (String qualifier : extractQualifierCandidates(source)) {
                    String typeName = nestedFields.get(qualifier);
                    if (isLikelyDependency(typeName)) {
                        enqueueBySimpleName(queue, visited, typeName, classDepth.depth + 1);
                    }
                }
            }
        } catch (Exception ignored) {
            return sources;
        }
        return sources;
    }

    private Object findControllerClass(ApiEndpoint endpoint) throws Exception {
        VirtualFile virtualFile = LocalFileSystem.getInstance().findFileByPath(endpoint.getSourceFile());
        if (virtualFile == null) {
            return null;
        }
        Class<?> psiManagerClass = Class.forName("com.intellij.psi.PsiManager");
        Object psiManager = psiManagerClass.getMethod("getInstance", Project.class).invoke(null, project);
        Object psiFile = psiManagerClass.getMethod("findFile", Class.forName("com.intellij.openapi.vfs.VirtualFile"))
            .invoke(psiManager, virtualFile);
        if (psiFile == null) {
            return null;
        }
        Object classesArray = invoke(psiFile, "getClasses");
        int length = classesArray == null ? 0 : Array.getLength(classesArray);
        for (int i = 0; i < length; i++) {
            Object psiClass = Array.get(classesArray, i);
            if (endpoint.getControllerClass().equals(safeString(invoke(psiClass, "getName")))) {
                return psiClass;
            }
        }
        return null;
    }

    private Object findMethod(Object psiClass, String methodName) throws Exception {
        if (psiClass == null || isEmpty(methodName)) {
            return null;
        }
        Object methodsArray = invoke(psiClass, "findMethodsByName", new Class<?>[] {String.class, boolean.class}, methodName, Boolean.FALSE);
        int length = methodsArray == null ? 0 : Array.getLength(methodsArray);
        return length == 0 ? null : Array.get(methodsArray, 0);
    }

    private Map<String, String> extractControllerFieldTypes(Object psiClass) throws Exception {
        LinkedHashMap<String, String> fields = new LinkedHashMap<String, String>();
        if (psiClass == null) {
            return fields;
        }
        Object fieldsArray = invoke(psiClass, "getFields");
        int length = fieldsArray == null ? 0 : Array.getLength(fieldsArray);
        for (int i = 0; i < length; i++) {
            Object field = Array.get(fieldsArray, i);
            String fieldName = safeString(invoke(field, "getName"));
            Object type = invoke(field, "getType");
            String typeName = simpleName(safeString(invoke(type, "getPresentableText")));
            if (!isEmpty(fieldName) && !isEmpty(typeName)) {
                fields.put(fieldName, typeName);
            }
        }
        return fields;
    }

    private void enqueueBySimpleName(List<ClassDepth> queue, Set<String> visited, String className, int depth) throws Exception {
        String normalized = simpleName(className);
        if (isEmpty(normalized) || visited.contains(normalized)) {
            return;
        }
        if (!isLikelyDependency(normalized) && !looksLikeDto(normalized)) {
            return;
        }
        Object psiClass = findClassBySimpleName(normalized);
        if (psiClass == null) {
            return;
        }
        visited.add(normalized);
        queue.add(new ClassDepth(normalized, depth));
    }

    private Object findClassBySimpleName(String simpleName) throws Exception {
        Class<?> cacheClass = Class.forName("com.intellij.psi.search.PsiShortNamesCache");
        Object cache = cacheClass.getMethod("getInstance", Project.class).invoke(null, project);
        Class<?> scopeClass = Class.forName("com.intellij.psi.search.GlobalSearchScope");
        Object scope = scopeClass.getMethod("projectScope", Project.class).invoke(null, project);
        Object classesArray = cacheClass.getMethod("getClassesByName", String.class, scopeClass)
            .invoke(cache, simpleName, scope);
        int length = classesArray == null ? 0 : Array.getLength(classesArray);
        return length == 0 ? null : Array.get(classesArray, 0);
    }

    private Object invoke(Object target, String methodName) throws Exception {
        if (target == null) {
            return null;
        }
        Method method = target.getClass().getMethod(methodName);
        return method.invoke(target);
    }

    private Object invoke(Object target, String methodName, Class<?>[] parameterTypes, Object... args) throws Exception {
        if (target == null) {
            return null;
        }
        Method method = target.getClass().getMethod(methodName, parameterTypes);
        return method.invoke(target, args);
    }

    private Map<String, String> extractFieldTypeByName(String source) {
        LinkedHashMap<String, String> fields = new LinkedHashMap<String, String>();
        if (isEmpty(source)) {
            return fields;
        }
        Matcher matcher = FIELD_DECLARATION_PATTERN.matcher(source);
        while (matcher.find()) {
            fields.put(matcher.group(2), matcher.group(1));
        }
        return fields;
    }

    private List<String> extractQualifierCandidates(String source) {
        List<String> qualifiers = new ArrayList<String>();
        if (isEmpty(source)) {
            return qualifiers;
        }
        Matcher matcher = Pattern.compile("\\b(\\w+)\\s*\\.\\s*\\w+\\s*\\(").matcher(source);
        while (matcher.find()) {
            String qualifier = matcher.group(1);
            if (!qualifiers.contains(qualifier)) {
                qualifiers.add(qualifier);
            }
        }
        return qualifiers;
    }

    private boolean containsWord(String source, String word) {
        if (isEmpty(source) || isEmpty(word)) {
            return false;
        }
        return source.matches("(?s).*\\b" + Pattern.quote(word) + "\\b.*");
    }

    private boolean isLikelyDependency(String className) {
        if (isEmpty(className)) {
            return false;
        }
        String lowerCase = className.toLowerCase(Locale.ROOT);
        for (String suffix : DEPENDENCY_SUFFIXES) {
            if (lowerCase.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    private boolean looksLikeDto(String className) {
        if (isEmpty(className)) {
            return false;
        }
        String lowerCase = className.toLowerCase(Locale.ROOT);
        return lowerCase.endsWith("request") || lowerCase.endsWith("dto") || lowerCase.endsWith("response");
    }

    private String simpleName(String className) {
        if (className == null) {
            return "";
        }
        String trimmed = className.trim();
        int genericIndex = trimmed.indexOf('<');
        if (genericIndex >= 0) {
            trimmed = trimmed.substring(0, genericIndex);
        }
        int lastDot = trimmed.lastIndexOf('.');
        return lastDot >= 0 ? trimmed.substring(lastDot + 1) : trimmed;
    }

    private String trim(String source) {
        if (isEmpty(source)) {
            return "";
        }
        String trimmed = source.trim();
        return trimmed.length() <= 6000 ? trimmed : trimmed.substring(0, 6000) + "\n// ...truncated";
    }

    private String safeString(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static final class ClassDepth {
        private final String className;
        private final int depth;

        private ClassDepth(String className, int depth) {
            this.className = className;
            this.depth = depth;
        }
    }
}
