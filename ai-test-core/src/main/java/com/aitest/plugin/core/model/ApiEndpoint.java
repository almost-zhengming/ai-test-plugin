package com.aitest.plugin.core.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.List;

public final class ApiEndpoint {

    private final String endpointId;
    private final String moduleName;
    private final String packageName;
    private final String controllerClass;
    private final String methodName;
    private final String httpMethod;
    private final String path;
    private final String requestBodyType;
    private final String sourceFile;
    private final String displayName;
    private final String swaggerSummary;
    private final String swaggerDescription;
    private final List<EndpointParameter> parameters;

    public ApiEndpoint(String controllerClass,
                       String methodName,
                       String httpMethod,
                       String path,
                       String requestBodyType,
                       List<EndpointParameter> parameters) {
        this(
            "",
            "",
            "",
            controllerClass,
            methodName,
            httpMethod,
            path,
            requestBodyType,
            "",
            "",
            "",
            "",
            parameters
        );
    }

    public ApiEndpoint(String endpointId,
                       String moduleName,
                       String packageName,
                       String controllerClass,
                       String methodName,
                       String httpMethod,
                       String path,
                       String requestBodyType,
                       String sourceFile,
                       String displayName,
                       String swaggerSummary,
                       String swaggerDescription,
                       List<EndpointParameter> parameters) {
        this.endpointId = isEmpty(endpointId)
            ? generateEndpointId(moduleName, packageName, controllerClass, methodName, httpMethod, path)
            : endpointId;
        this.moduleName = moduleName == null ? "" : moduleName;
        this.packageName = packageName;
        this.controllerClass = controllerClass;
        this.methodName = methodName;
        this.httpMethod = httpMethod;
        this.path = path;
        this.requestBodyType = requestBodyType;
        this.sourceFile = sourceFile;
        this.displayName = displayName;
        this.swaggerSummary = swaggerSummary;
        this.swaggerDescription = swaggerDescription;
        this.parameters = parameters == null ? Collections.<EndpointParameter>emptyList() : Collections.unmodifiableList(parameters);
    }

    public ApiEndpoint(String packageName,
                       String controllerClass,
                       String methodName,
                       String httpMethod,
                       String path,
                       String requestBodyType,
                       String sourceFile,
                       String displayName,
                       String swaggerSummary,
                       String swaggerDescription,
                       List<EndpointParameter> parameters) {
        this(
            "",
            "",
            packageName,
            controllerClass,
            methodName,
            httpMethod,
            path,
            requestBodyType,
            sourceFile,
            displayName,
            swaggerSummary,
            swaggerDescription,
            parameters
        );
    }

    public String getEndpointId() {
        return endpointId;
    }

    public String getModuleName() {
        return moduleName;
    }

    public String getPackageName() {
        return packageName;
    }

    public String getControllerClass() {
        return controllerClass;
    }

    public String getMethodName() {
        return methodName;
    }

    public String getHttpMethod() {
        return httpMethod;
    }

    public String getPath() {
        return path;
    }

    public String getRequestBodyType() {
        return requestBodyType;
    }

    public String getSourceFile() {
        return sourceFile;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getSwaggerSummary() {
        return swaggerSummary;
    }

    public String getSwaggerDescription() {
        return swaggerDescription;
    }

    public List<EndpointParameter> getParameters() {
        return parameters;
    }

    @Override
    public String toString() {
        if (displayName != null && !displayName.trim().isEmpty()) {
            return displayName.trim();
        }
        return httpMethod + " " + path;
    }

    private static String generateEndpointId(String moduleName,
                                             String packageName,
                                             String controllerClass,
                                             String methodName,
                                             String httpMethod,
                                             String path) {
        String seed = safe(moduleName) + "|" + safe(packageName) + "|" + safe(controllerClass) + "|"
            + safe(methodName) + "|" + safe(httpMethod) + "|" + safe(path);
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(seed.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte current : bytes) {
                builder.append(String.format("%02x", current & 0xff));
            }
            return builder.toString();
        } catch (NoSuchAlgorithmException exception) {
            return Integer.toHexString(seed.hashCode());
        }
    }

    private static boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
