package com.aitest.plugin.core.parser;

import com.aitest.plugin.core.model.ApiEndpoint;
import com.aitest.plugin.core.model.EndpointParameter;
import com.aitest.plugin.core.model.ParameterLocation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class SpringControllerParser {

    private static final Pattern ACCESS_MODIFIER_PATTERN = Pattern.compile("\\b(public|protected|private)\\b");
    private static final Pattern METHOD_SIGNATURE_PATTERN = Pattern.compile(
        "(?:public|protected|private)\\s+(?!class\\b|interface\\b|enum\\b)(?:static\\s+)?[\\w<>, ?\\[\\].]+\\s+(\\w+)\\s*\\((.*)\\)\\s*(?:throws .*?)?$",
        Pattern.DOTALL
    );

    List<ApiEndpoint> parse(Path file) throws IOException {
        String source = JavaSourceUtils.stripComments(JavaSourceUtils.readSource(file));
        if (!isController(source)) {
            return Collections.emptyList();
        }

        String packageName = JavaSourceUtils.extractPackageName(source);
        String className = JavaSourceUtils.extractClassName(source);
        String classBody = JavaSourceUtils.extractClassBody(source, className);
        String classPrefix = extractClassMapping(source, className);

        List<ApiEndpoint> endpoints = new ArrayList<ApiEndpoint>();
        for (TopLevelMember member : JavaSourceUtils.extractTopLevelMembers(classBody)) {
            if (!member.isBlockMember()) {
                continue;
            }
            String declaration = member.getDeclaration();
            int signatureStart = findSignatureStart(declaration);
            if (signatureStart < 0) {
                continue;
            }

            List<JavaAnnotation> annotations = JavaAnnotationParser.parse(declaration.substring(0, signatureStart));
            String signature = declaration.substring(signatureStart)
                .replace('\n', ' ')
                .replace('\r', ' ')
                .replaceAll("\\s+", " ")
                .trim();

            Matcher matcher = METHOD_SIGNATURE_PATTERN.matcher(signature);
            if (!matcher.find()) {
                continue;
            }

            String methodName = matcher.group(1);
            String parameterBlock = matcher.group(2);

            RequestMappingInfo mappingInfo = extractMethodMapping(annotations);
            if (mappingInfo == null) {
                continue;
            }

            SwaggerInfo swaggerInfo = extractSwaggerInfo(annotations);

            List<EndpointParameter> parameters = new ArrayList<EndpointParameter>();
            String requestBodyType = null;
            for (String parameter : JavaSourceUtils.splitTopLevel(parameterBlock, ',')) {
                if (parameter.trim().isEmpty()) {
                    continue;
                }
                EndpointParameter endpointParameter = parseParameter(parameter);
                if (endpointParameter == null) {
                    continue;
                }
                if (endpointParameter.getLocation() == ParameterLocation.BODY) {
                    requestBodyType = JavaSourceUtils.simpleName(endpointParameter.getJavaType());
                } else {
                    parameters.add(endpointParameter);
                }
            }

            String normalizedPath = JavaSourceUtils.normalizePath(classPrefix, mappingInfo.path);
            String displayName = isEmpty(swaggerInfo.summary) ? mappingInfo.httpMethod + " " + normalizedPath : swaggerInfo.summary;

            endpoints.add(new ApiEndpoint(
                packageName,
                className,
                methodName,
                mappingInfo.httpMethod,
                normalizedPath,
                requestBodyType,
                file.toAbsolutePath().normalize().toString(),
                displayName,
                swaggerInfo.summary,
                swaggerInfo.description,
                parameters
            ));
        }
        return endpoints;
    }

    private int findSignatureStart(String declaration) {
        Matcher matcher = ACCESS_MODIFIER_PATTERN.matcher(declaration);
        return matcher.find() ? matcher.start() : -1;
    }

    private boolean isController(String source) {
        return source.contains("@RestController") || source.contains("@Controller");
    }

    private String extractClassMapping(String source, String className) {
        int classIndex = source.indexOf("class " + className);
        if (classIndex < 0) {
            return "";
        }
        String beforeClass = source.substring(0, classIndex);
        List<JavaAnnotation> annotations = JavaAnnotationParser.parse(beforeClass);
        RequestMappingInfo info = null;
        for (JavaAnnotation annotation : annotations) {
            RequestMappingInfo candidate = toRequestMapping(annotation);
            if (candidate != null) {
                info = candidate;
            }
        }
        return info == null ? "" : info.path;
    }

    private RequestMappingInfo extractMethodMapping(List<JavaAnnotation> annotations) {
        for (JavaAnnotation annotation : annotations) {
            RequestMappingInfo info = toRequestMapping(annotation);
            if (info != null) {
                return info;
            }
        }
        return null;
    }

    private RequestMappingInfo toRequestMapping(JavaAnnotation annotation) {
        String name = annotation.getName();
        if ("GetMapping".equals(name)) {
            return new RequestMappingInfo("GET", extractPath(annotation.getAttributes()));
        }
        if ("PostMapping".equals(name)) {
            return new RequestMappingInfo("POST", extractPath(annotation.getAttributes()));
        }
        if ("PutMapping".equals(name)) {
            return new RequestMappingInfo("PUT", extractPath(annotation.getAttributes()));
        }
        if ("DeleteMapping".equals(name)) {
            return new RequestMappingInfo("DELETE", extractPath(annotation.getAttributes()));
        }
        if ("PatchMapping".equals(name)) {
            return new RequestMappingInfo("PATCH", extractPath(annotation.getAttributes()));
        }
        if ("RequestMapping".equals(name)) {
            return new RequestMappingInfo(extractHttpMethod(annotation.getAttributes()), extractPath(annotation.getAttributes()));
        }
        return null;
    }

    private String extractHttpMethod(String attributes) {
        String methodValue = JavaSourceUtils.extractAttributeValue(attributes, "method");
        if (methodValue == null || methodValue.isEmpty()) {
            return "GET";
        }
        if (methodValue.contains("RequestMethod.")) {
            return methodValue.substring(methodValue.indexOf("RequestMethod.") + "RequestMethod.".length())
                .replace("}", "")
                .replace("{", "")
                .split(",")[0]
                .trim();
        }
        return "GET";
    }

    private String extractPath(String attributes) {
        String value = JavaSourceUtils.extractAttributeValue(attributes, "value");
        if (value.isEmpty()) {
            value = JavaSourceUtils.extractAttributeValue(attributes, "path");
        }
        if (!value.isEmpty()) {
            String quoted = JavaSourceUtils.extractFirstQuotedValue(value);
            if (!quoted.isEmpty()) {
                return quoted;
            }
        }
        String firstQuoted = JavaSourceUtils.extractFirstQuotedValue(attributes);
        return firstQuoted.isEmpty() ? "" : firstQuoted;
    }

    private EndpointParameter parseParameter(String parameterText) {
        List<JavaAnnotation> annotations = JavaAnnotationParser.parse(parameterText);
        String cleaned = JavaAnnotationParser.stripAnnotations(parameterText)
            .replace("final ", " ")
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim();
        if (cleaned.isEmpty()) {
            return null;
        }

        String[] tokens = cleaned.split("\\s+");
        if (tokens.length < 2) {
            return null;
        }

        String name = tokens[tokens.length - 1];
        StringBuilder typeBuilder = new StringBuilder();
        for (int i = 0; i < tokens.length - 1; i++) {
            if (i > 0) {
                typeBuilder.append(' ');
            }
            typeBuilder.append(tokens[i]);
        }
        String javaType = typeBuilder.toString().trim();

        ParameterLocation location = inferLocation(annotations, javaType);
        boolean required = isRequired(annotations, location);
        return new EndpointParameter(name, javaType, location, required);
    }

    private SwaggerInfo extractSwaggerInfo(List<JavaAnnotation> annotations) {
        for (JavaAnnotation annotation : annotations) {
            if ("Operation".equals(annotation.getName())) {
                String summary = extractQuotedAttribute(annotation.getAttributes(), "summary");
                String description = extractQuotedAttribute(annotation.getAttributes(), "description");
                return new SwaggerInfo(summary, description);
            }
            if ("ApiOperation".equals(annotation.getName())) {
                String summary = extractQuotedAttribute(annotation.getAttributes(), "value");
                String description = extractQuotedAttribute(annotation.getAttributes(), "notes");
                return new SwaggerInfo(summary, description);
            }
        }
        return new SwaggerInfo("", "");
    }

    private String extractQuotedAttribute(String attributes, String key) {
        return JavaSourceUtils.extractFirstQuotedValue(JavaSourceUtils.extractAttributeValue(attributes, key));
    }

    private ParameterLocation inferLocation(List<JavaAnnotation> annotations, String javaType) {
        for (JavaAnnotation annotation : annotations) {
            String name = annotation.getName();
            if ("RequestBody".equals(name)) {
                return ParameterLocation.BODY;
            }
            if ("RequestParam".equals(name)) {
                return ParameterLocation.QUERY;
            }
            if ("PathVariable".equals(name)) {
                return ParameterLocation.PATH;
            }
            if ("RequestHeader".equals(name)) {
                return ParameterLocation.HEADER;
            }
        }
        if (!JavaSourceUtils.isSimpleType(JavaSourceUtils.simpleName(javaType))) {
            return ParameterLocation.MODEL_ATTRIBUTE;
        }
        return ParameterLocation.UNKNOWN;
    }

    private boolean isRequired(List<JavaAnnotation> annotations, ParameterLocation location) {
        for (JavaAnnotation annotation : annotations) {
            String name = annotation.getName();
            if ("NotNull".equals(name) || "NotBlank".equals(name) || "NotEmpty".equals(name)) {
                return true;
            }
            if ("PathVariable".equals(name)) {
                return true;
            }
            if ("RequestParam".equals(name) || "RequestHeader".equals(name)) {
                String requiredValue = JavaSourceUtils.extractAttributeValue(annotation.getAttributes(), "required");
                if (requiredValue.isEmpty()) {
                    return true;
                }
                return !"false".equals(requiredValue);
            }
        }
        return location == ParameterLocation.PATH;
    }

    private boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static final class RequestMappingInfo {
        private final String httpMethod;
        private final String path;

        private RequestMappingInfo(String httpMethod, String path) {
            this.httpMethod = httpMethod;
            this.path = path == null ? "" : path;
        }
    }

    private static final class SwaggerInfo {
        private final String summary;
        private final String description;

        private SwaggerInfo(String summary, String description) {
            this.summary = summary == null ? "" : summary;
            this.description = description == null ? "" : description;
        }
    }
}
