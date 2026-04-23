package com.aitest.plugin.core.source;

import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.ApiEndpoint;
import com.aitest.plugin.core.model.DtoDefinition;
import com.aitest.plugin.core.model.DtoField;
import com.aitest.plugin.core.model.EndpointParameter;
import com.aitest.plugin.core.model.ParameterLocation;

import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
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
import java.util.stream.Stream;

public final class SourceSnippetReader implements SourceProvider {

    private static final Pattern FIELD_DECLARATION_PATTERN = Pattern.compile(
        "(?:private|protected|public)\\s+(?:final\\s+)?([A-Z][A-Za-z0-9_]*)\\s+(\\w+)\\s*(?:=|;)"
    );
    private static final Pattern CAPITALIZED_TOKEN_PATTERN = Pattern.compile("\\b([A-Z][A-Za-z0-9_]*)\\b");
    private static final Pattern METHOD_SIGNATURE_PATTERN = Pattern.compile(
        "(?m)^\\s*(?:public|protected|private)\\s+(?:static\\s+|final\\s+|synchronized\\s+|abstract\\s+)*[\\w<>, ?\\[\\].@]+\\s+\\w+\\s*\\([\\s\\S]*?\\)\\s*(?:throws [^{]+)?\\{"
    );
    private static final Pattern QUALIFIED_METHOD_CALL_PATTERN = Pattern.compile("\\b(\\w+)\\s*\\.\\s*(\\w+)\\s*\\(");
    private static final Pattern SIMPLE_METHOD_CALL_PATTERN = Pattern.compile("\\b(\\w+)\\s*\\(");
    private static final List<String> DEPENDENCY_TYPE_SUFFIXES = Arrays.asList(
        "service", "mapper", "repository", "dao", "client", "facade", "manager"
    );
    private static final Set<String> IGNORED_CALL_NAMES = new LinkedHashSet<String>(Arrays.asList(
        "if", "for", "while", "switch", "catch", "return", "new", "throw", "this", "super"
    ));

    private final Path projectRoot;

    public SourceSnippetReader(Path projectRoot) {
        this.projectRoot = projectRoot;
    }

    public String readEndpointMethod(ApiEndpoint endpoint) throws IOException {
        if (endpoint == null || isEmpty(endpoint.getSourceFile())) {
            return "";
        }
        Path file = Paths.get(endpoint.getSourceFile());
        String source = readFile(file);
        String signatureNeedle = endpoint.getMethodName() + "(";
        int signatureIndex = source.indexOf(signatureNeedle);
        if (signatureIndex < 0) {
            return source;
        }
        int declarationStart = findDeclarationStart(source, signatureIndex);
        int bodyStart = source.indexOf('{', signatureIndex);
        if (bodyStart < 0) {
            return source.substring(declarationStart);
        }
        int bodyEnd = findMatchingBrace(source, bodyStart);
        if (bodyEnd < 0) {
            return source.substring(declarationStart);
        }
        return source.substring(declarationStart, bodyEnd + 1).trim();
    }

    public String readClass(String className) throws IOException {
        if (isEmpty(className)) {
            return "";
        }
        Path qualifiedMatch = findClassFileByQualifiedName(className);
        if (qualifiedMatch != null) {
            return readFile(qualifiedMatch);
        }
        final List<Path> matches = findMatchingClassFiles(simpleName(className));
        if (matches.isEmpty()) {
            return "";
        }
        return readFile(matches.get(0));
    }

    public String readClassBySimpleName(String className) throws IOException {
        return readClass(className);
    }

    public String readMethod(String className, String methodName) throws IOException {
        if (isEmpty(className) || isEmpty(methodName)) {
            return "";
        }
        String classSource = readClass(className);
        if (isEmpty(classSource)) {
            return "";
        }
        return extractMethodSource(classSource, methodName);
    }

    public String readClassStructure(String className) throws IOException {
        String classSource = readClass(className);
        if (isEmpty(classSource)) {
            return "";
        }
        List<String> signatures = extractMethodSignatures(classSource);
        if (signatures.isEmpty()) {
            return trimSource(classSource);
        }
        StringBuilder builder = new StringBuilder();
        builder.append("Class: ").append(simpleName(className)).append('\n')
            .append("Methods").append('\n');
        for (String signature : signatures) {
            builder.append("- ").append(signature).append('\n');
        }
        return trimSource(builder.toString().trim());
    }

    public String readDto(String className, ApiAnalysisResult analysisResult, int maxDepth) throws IOException {
        if (isEmpty(className)) {
            return "";
        }
        LinkedHashSet<String> visited = new LinkedHashSet<String>();
        StringBuilder builder = new StringBuilder();
        appendDto(builder, simpleName(className), analysisResult, 0, Math.max(1, maxDepth), visited);
        if (builder.length() > 0) {
            return trimSource(builder.toString().trim());
        }
        return trimSource(readClass(className));
    }

    public String readConfig(String fileNameFilter) throws IOException {
        List<Path> matches = findConfigFiles(fileNameFilter);
        if (matches.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < matches.size(); i++) {
            if (i > 0) {
                builder.append('\n').append('\n');
            }
            Path file = matches.get(i);
            builder.append("### ").append(projectRoot.relativize(file)).append('\n')
                .append(readFile(file).trim());
        }
        return trimSource(builder.toString().trim());
    }

    public String readMapperXml(String className) throws IOException {
        if (isEmpty(className)) {
            return "";
        }
        String simpleName = simpleName(className);
        Path qualifiedMatch = findResourceFileByQualifiedName(className, ".xml");
        if (qualifiedMatch != null) {
            return trimSource(readFile(qualifiedMatch));
        }
        try (Stream<Path> pathStream = Files.walk(projectRoot)) {
            Path match = pathStream
                .filter(Files::isRegularFile)
                .filter(path -> path.getFileName().toString().equals(simpleName + ".xml"))
                .findFirst()
                .orElse(null);
            return match == null ? "" : trimSource(readFile(match));
        }
    }

    public String readCallChain(String className, String methodName, int maxDepth) throws IOException {
        if (isEmpty(className) || isEmpty(methodName)) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        LinkedHashSet<String> visited = new LinkedHashSet<String>();
        appendCallChain(builder, className, methodName, 0, Math.max(0, maxDepth), visited);
        return trimSource(builder.toString().trim());
    }

    public Map<String, String> readEndpointContext(ApiEndpoint endpoint,
                                                   ApiAnalysisResult analysisResult,
                                                   int maxRelatedClasses,
                                                   int maxDepth) throws IOException {
        LinkedHashMap<String, String> sources = new LinkedHashMap<String, String>();
        if (endpoint == null) {
            return sources;
        }

        String controllerSource = readClassBySimpleName(endpoint.getControllerClass());
        String methodSource = readEndpointMethod(endpoint);
        sources.put(endpoint.getControllerClass() + "#" + endpoint.getMethodName(), trimSource(methodSource));
        if (!isEmpty(controllerSource)) {
            sources.put(endpoint.getControllerClass(), trimSource(controllerSource));
        }

        Set<String> visited = new LinkedHashSet<String>();
        visited.add(endpoint.getControllerClass());

        List<ClassDepth> queue = new ArrayList<ClassDepth>();
        enqueueIfPresent(queue, visited, endpoint.getRequestBodyType(), 0);
        enqueueCommonEndpointCandidates(queue, visited, endpoint);
        if (endpoint.getParameters() != null) {
            for (EndpointParameter parameter : endpoint.getParameters()) {
                if (parameter.getLocation() == ParameterLocation.MODEL_ATTRIBUTE) {
                    enqueueIfPresent(queue, visited, simpleName(parameter.getJavaType()), 0);
                }
            }
        }

        Map<String, String> controllerFields = extractFieldTypeByName(controllerSource);
        for (Map.Entry<String, String> entry : controllerFields.entrySet()) {
            if (containsWord(methodSource, entry.getKey())) {
                enqueueIfPresent(queue, visited, entry.getValue(), 1);
            }
        }
        for (String token : extractClassTokens(methodSource)) {
            enqueueIfPresent(queue, visited, token, 0);
        }

        int added = 0;
        for (int index = 0; index < queue.size() && added < maxRelatedClasses; index++) {
            ClassDepth classDepth = queue.get(index);
            String source = readClassBySimpleName(classDepth.className);
            if (isEmpty(source)) {
                continue;
            }
            sources.put(classDepth.className, trimSource(source));
            added++;
            if (classDepth.depth >= maxDepth) {
                continue;
            }

            Map<String, String> nestedFields = extractFieldTypeByName(source);
            for (Map.Entry<String, String> entry : nestedFields.entrySet()) {
                if (isLikelyDependencyType(entry.getValue())) {
                    enqueueIfPresent(queue, visited, entry.getValue(), classDepth.depth + 1);
                }
            }
            for (String token : extractClassTokens(source)) {
                if (isLikelyDependencyType(token)) {
                    enqueueIfPresent(queue, visited, token, classDepth.depth + 1);
                }
            }
        }
        appendMapperXmlSources(sources, endpoint, visited);

        if (analysisResult != null) {
            for (String dtoName : analysisResult.getDtoDefinitions().keySet()) {
                if (sources.containsKey(dtoName)) {
                    continue;
                }
                if (containsWord(methodSource, dtoName) || containsWord(controllerSource, dtoName)) {
                    String dtoSource = readClassBySimpleName(dtoName);
                    if (!isEmpty(dtoSource)) {
                        sources.put(dtoName, trimSource(dtoSource));
                    }
                }
            }
        }
        return sources;
    }

    private void enqueueCommonEndpointCandidates(List<ClassDepth> queue, Set<String> visited, ApiEndpoint endpoint) throws IOException {
        if (endpoint == null) {
            return;
        }
        String controllerStem = stripEndpointTypeSuffix(endpoint.getControllerClass());
        if (!isEmpty(controllerStem)) {
            enqueueIfPresent(queue, visited, controllerStem, 0);
            enqueueIfPresent(queue, visited, controllerStem + "ServiceImpl", 1);
            enqueueIfPresent(queue, visited, controllerStem + "Mapper", 1);
        }

        String bodyStem = stripEndpointTypeSuffix(endpoint.getRequestBodyType());
        if (!isEmpty(bodyStem)) {
            enqueueIfPresent(queue, visited, bodyStem, 0);
            enqueueIfPresent(queue, visited, bodyStem + "ServiceImpl", 1);
            enqueueIfPresent(queue, visited, bodyStem + "Mapper", 1);
        }

        if (endpoint.getParameters() != null) {
            for (EndpointParameter parameter : endpoint.getParameters()) {
                if (parameter.getLocation() != ParameterLocation.MODEL_ATTRIBUTE) {
                    continue;
                }
                String parameterStem = stripEndpointTypeSuffix(parameter.getJavaType());
                if (!isEmpty(parameterStem)) {
                    enqueueIfPresent(queue, visited, parameterStem, 0);
                    enqueueIfPresent(queue, visited, parameterStem + "Mapper", 1);
                }
            }
        }
    }

    private void appendMapperXmlSources(Map<String, String> sources, ApiEndpoint endpoint, Set<String> visited) throws IOException {
        if (sources == null || endpoint == null) {
            return;
        }
        LinkedHashSet<String> mapperCandidates = new LinkedHashSet<String>();
        for (String visitedClass : visited) {
            if (!isEmpty(visitedClass) && visitedClass.endsWith("Mapper")) {
                mapperCandidates.add(visitedClass);
            }
        }
        String controllerStem = stripEndpointTypeSuffix(endpoint.getControllerClass());
        if (!isEmpty(controllerStem)) {
            mapperCandidates.add(controllerStem + "Mapper");
        }
        String bodyStem = stripEndpointTypeSuffix(endpoint.getRequestBodyType());
        if (!isEmpty(bodyStem)) {
            mapperCandidates.add(bodyStem + "Mapper");
        }
        for (String mapperCandidate : mapperCandidates) {
            String mapperXml = readMapperXml(mapperCandidate);
            if (!isEmpty(mapperXml) && !sources.containsKey(mapperCandidate + ".xml")) {
                sources.put(mapperCandidate + ".xml", mapperXml);
            }
        }
    }

    private int findDeclarationStart(String source, int signatureIndex) {
        int searchIndex = signatureIndex;
        while (searchIndex > 0) {
            int previousNewLine = source.lastIndexOf('\n', searchIndex - 1);
            if (previousNewLine < 0) {
                return 0;
            }
            String line = source.substring(previousNewLine + 1, searchIndex).trim();
            if (line.startsWith("@") || line.isEmpty()) {
                searchIndex = previousNewLine;
                continue;
            }
            return previousNewLine + 1;
        }
        return 0;
    }

    private int findMatchingBrace(String source, int openBraceIndex) {
        int depth = 0;
        for (int i = openBraceIndex; i < source.length(); i++) {
            char ch = source.charAt(i);
            if (ch == '{') {
                depth++;
            } else if (ch == '}') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private Path findClassFileByQualifiedName(String className) throws IOException {
        String normalized = stripGenericSuffix(className).trim();
        if (normalized.indexOf('.') < 0) {
            return null;
        }
        String relativePath = normalized.replace('.', '/') + ".java";
        try (Stream<Path> pathStream = Files.walk(projectRoot)) {
            return pathStream
                .filter(Files::isRegularFile)
                .filter(path -> normalizePath(path).endsWith(relativePath))
                .findFirst()
                .orElse(null);
        }
    }

    private Path findResourceFileByQualifiedName(String className, String suffix) throws IOException {
        String normalized = stripGenericSuffix(className).trim();
        if (normalized.indexOf('.') < 0) {
            return null;
        }
        String relativePath = normalized.replace('.', '/') + suffix;
        try (Stream<Path> pathStream = Files.walk(projectRoot)) {
            return pathStream
                .filter(Files::isRegularFile)
                .filter(path -> normalizePath(path).endsWith(relativePath))
                .findFirst()
                .orElse(null);
        }
    }

    private List<Path> findMatchingClassFiles(final String className) throws IOException {
        final List<Path> matches = new ArrayList<Path>();
        try (Stream<Path> pathStream = Files.walk(projectRoot)) {
            pathStream
                .filter(Files::isRegularFile)
                .filter(path -> path.getFileName().toString().equals(className + ".java"))
                .forEach(matches::add);
        }
        return matches;
    }

    private List<Path> findConfigFiles(String fileNameFilter) throws IOException {
        final List<Path> matches = new ArrayList<Path>();
        final String normalizedFilter = fileNameFilter == null ? "" : fileNameFilter.trim().toLowerCase(Locale.ROOT);
        try (Stream<Path> pathStream = Files.walk(projectRoot)) {
            pathStream
                .filter(Files::isRegularFile)
                .filter(path -> {
                    String fileName = path.getFileName().toString().toLowerCase(Locale.ROOT);
                    boolean isConfig = fileName.startsWith("application")
                        && (fileName.endsWith(".yml") || fileName.endsWith(".yaml") || fileName.endsWith(".properties"));
                    if (!isConfig) {
                        return false;
                    }
                    return normalizedFilter.isEmpty() || fileName.contains(normalizedFilter);
                })
                .forEach(matches::add);
        }
        return matches;
    }

    private String normalizePath(Path path) {
        return path.toString().replace('\\', '/');
    }

    private void appendCallChain(StringBuilder builder,
                                 String className,
                                 String methodName,
                                 int depth,
                                 int maxDepth,
                                 Set<String> visited) throws IOException {
        String normalizedClassName = simpleName(className);
        String visitKey = normalizedClassName + "#" + methodName;
        if (visited.contains(visitKey)) {
            return;
        }
        visited.add(visitKey);

        String classSource = readClass(normalizedClassName);
        if (isEmpty(classSource)) {
            return;
        }
        String methodSource = extractMethodSource(classSource, methodName);
        if (isEmpty(methodSource)) {
            return;
        }

        if (builder.length() > 0) {
            builder.append('\n').append('\n');
        }
        builder.append("Depth ").append(depth).append(": ")
            .append(normalizedClassName).append('#').append(methodName).append('\n')
            .append(methodSource);

        if (depth >= maxDepth) {
            return;
        }

        Map<String, String> fieldTypes = extractFieldTypeByName(classSource);
        for (MethodCall methodCall : extractMethodCalls(methodSource)) {
            String targetClass = normalizedClassName;
            if (!isEmpty(methodCall.qualifier)) {
                targetClass = fieldTypes.containsKey(methodCall.qualifier)
                    ? fieldTypes.get(methodCall.qualifier)
                    : methodCall.qualifier;
            }
            if (isJavaBuiltinType(simpleName(targetClass))) {
                continue;
            }
            appendCallChain(builder, targetClass, methodCall.methodName, depth + 1, maxDepth, visited);
        }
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

    private List<String> extractClassTokens(String source) {
        List<String> tokens = new ArrayList<String>();
        if (isEmpty(source)) {
            return tokens;
        }
        Matcher matcher = CAPITALIZED_TOKEN_PATTERN.matcher(source);
        while (matcher.find()) {
            String token = matcher.group(1);
            if (tokens.contains(token) || isJavaBuiltinType(token)) {
                continue;
            }
            tokens.add(token);
        }
        return tokens;
    }

    private void enqueueIfPresent(List<ClassDepth> queue,
                                  Set<String> visited,
                                  String className,
                                  int depth) {
        if (isEmpty(className)) {
            return;
        }
        String normalized = simpleName(className);
        if (isEmpty(normalized) || visited.contains(normalized) || isJavaBuiltinType(normalized)) {
            return;
        }
        visited.add(normalized);
        queue.add(new ClassDepth(normalized, depth));
    }

    private String simpleName(String className) {
        if (className == null) {
            return "";
        }
        String trimmed = stripGenericSuffix(className).trim();
        int lastDotIndex = trimmed.lastIndexOf('.');
        return lastDotIndex >= 0 ? trimmed.substring(lastDotIndex + 1) : trimmed;
    }

    private String stripEndpointTypeSuffix(String className) {
        String normalized = simpleName(className);
        if (isEmpty(normalized)) {
            return "";
        }
        String[] suffixes = {
            "Controller", "ServiceImpl", "Service", "Mapper",
            "SaveDTO", "QueryDTO", "ExportDTO", "ImportDTO", "DTO",
            "Request", "Response", "VO"
        };
        for (String suffix : suffixes) {
            if (normalized.endsWith(suffix) && normalized.length() > suffix.length()) {
                return normalized.substring(0, normalized.length() - suffix.length());
            }
        }
        return normalized;
    }

    private String stripGenericSuffix(String className) {
        if (className == null) {
            return "";
        }
        String trimmed = className.trim();
        int genericIndex = trimmed.indexOf('<');
        if (genericIndex >= 0) {
            trimmed = trimmed.substring(0, genericIndex);
        }
        return trimmed;
    }

    private boolean containsWord(String source, String word) {
        if (isEmpty(source) || isEmpty(word)) {
            return false;
        }
        return source.matches("(?s).*\\b" + Pattern.quote(word) + "\\b.*");
    }

    private boolean isLikelyDependencyType(String className) {
        if (isEmpty(className)) {
            return false;
        }
        String lowerCase = className.toLowerCase(Locale.ROOT);
        for (String suffix : DEPENDENCY_TYPE_SUFFIXES) {
            if (lowerCase.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    private boolean isJavaBuiltinType(String className) {
        return Arrays.asList(
            "String", "Long", "Integer", "Boolean", "Double", "Float", "Object",
            "List", "Set", "Map", "Collection", "Optional", "ResponseEntity",
            "RequestBody", "RequestParam", "RequestHeader", "PathVariable"
        ).contains(className);
    }

    private String trimSource(String source) {
        if (isEmpty(source)) {
            return "";
        }
        String trimmed = source.trim();
        int maxLength = 8192;
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength) + "\n// ...truncated";
    }

    private String extractMethodSource(String source, String methodName) {
        String signatureNeedle = methodName + "(";
        int signatureIndex = source.indexOf(signatureNeedle);
        if (signatureIndex < 0) {
            return "";
        }
        int declarationStart = findDeclarationStart(source, signatureIndex);
        int bodyStart = source.indexOf('{', signatureIndex);
        if (bodyStart < 0) {
            return trimSource(source.substring(declarationStart));
        }
        int bodyEnd = findMatchingBrace(source, bodyStart);
        if (bodyEnd < 0) {
            return trimSource(source.substring(declarationStart));
        }
        return trimSource(source.substring(declarationStart, bodyEnd + 1).trim());
    }

    private List<String> extractMethodSignatures(String source) {
        List<String> signatures = new ArrayList<String>();
        Matcher matcher = METHOD_SIGNATURE_PATTERN.matcher(source);
        while (matcher.find()) {
            String signature = matcher.group()
                .replace('\n', ' ')
                .replace('\r', ' ')
                .replaceAll("\\s+", " ")
                .trim();
            if (signature.endsWith("{")) {
                signature = signature.substring(0, signature.length() - 1).trim();
            }
            signatures.add(signature);
        }
        return signatures;
    }

    private List<MethodCall> extractMethodCalls(String methodSource) {
        LinkedHashMap<String, MethodCall> calls = new LinkedHashMap<String, MethodCall>();
        String body = extractMethodBody(methodSource);
        Matcher qualifiedMatcher = QUALIFIED_METHOD_CALL_PATTERN.matcher(body);
        while (qualifiedMatcher.find()) {
            String qualifier = qualifiedMatcher.group(1);
            String methodName = qualifiedMatcher.group(2);
            if (isIgnoredCall(methodName)) {
                continue;
            }
            String key = qualifier + "#" + methodName;
            if (!calls.containsKey(key)) {
                calls.put(key, new MethodCall(qualifier, methodName));
            }
        }

        Matcher simpleMatcher = SIMPLE_METHOD_CALL_PATTERN.matcher(body);
        while (simpleMatcher.find()) {
            int start = simpleMatcher.start(1);
            if (start > 0 && body.charAt(start - 1) == '.') {
                continue;
            }
            String methodName = simpleMatcher.group(1);
            if (isIgnoredCall(methodName)) {
                continue;
            }
            String key = "#" + methodName;
            if (!calls.containsKey(key)) {
                calls.put(key, new MethodCall("", methodName));
            }
        }
        return new ArrayList<MethodCall>(calls.values());
    }

    private String extractMethodBody(String methodSource) {
        if (isEmpty(methodSource)) {
            return "";
        }
        int bodyStart = methodSource.indexOf('{');
        int bodyEnd = methodSource.lastIndexOf('}');
        if (bodyStart < 0 || bodyEnd <= bodyStart) {
            return methodSource;
        }
        return methodSource.substring(bodyStart + 1, bodyEnd);
    }

    private boolean isIgnoredCall(String methodName) {
        return isEmpty(methodName) || IGNORED_CALL_NAMES.contains(methodName);
    }

    private void appendDto(StringBuilder builder,
                           String className,
                           ApiAnalysisResult analysisResult,
                           int depth,
                           int maxDepth,
                           Set<String> visited) throws IOException {
        if (isEmpty(className) || visited.contains(className)) {
            return;
        }
        visited.add(className);
        DtoDefinition definition = analysisResult == null ? null : analysisResult.getDtoDefinitions().get(className);
        if (definition == null) {
            String source = readClass(className);
            if (!isEmpty(source)) {
                if (builder.length() > 0) {
                    builder.append('\n').append('\n');
                }
                builder.append("DTO: ").append(className).append('\n')
                    .append(trimSource(source));
            }
            return;
        }

        if (builder.length() > 0) {
            builder.append('\n').append('\n');
        }
        builder.append("DTO: ").append(definition.getClassName()).append('\n');
        for (DtoField field : definition.getFields()) {
            builder.append("- ")
                .append(field.getJavaType()).append(' ')
                .append(field.getName())
                .append(" required=").append(field.isRequired());
            if (!field.getConstraints().isEmpty()) {
                builder.append(" constraints=").append(field.getConstraints());
            }
            builder.append('\n');
        }
        if (depth >= maxDepth - 1) {
            return;
        }
        for (DtoField field : definition.getFields()) {
            String nestedType = simpleName(field.getJavaType());
            if (analysisResult != null && analysisResult.getDtoDefinitions().containsKey(nestedType)) {
                appendDto(builder, nestedType, analysisResult, depth + 1, maxDepth, visited);
            }
        }
    }

    private String readFile(Path file) throws IOException {
        InputStream inputStream = Files.newInputStream(file);
        try {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = inputStream.read(buffer)) >= 0) {
                outputStream.write(buffer, 0, read);
            }
            return new String(outputStream.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            inputStream.close();
        }
    }

    private static final class ClassDepth {
        private final String className;
        private final int depth;

        private ClassDepth(String className, int depth) {
            this.className = className;
            this.depth = depth;
        }
    }

    private static final class MethodCall {
        private final String qualifier;
        private final String methodName;

        private MethodCall(String qualifier, String methodName) {
            this.qualifier = qualifier == null ? "" : qualifier;
            this.methodName = methodName == null ? "" : methodName;
        }
    }
}
