package com.aitest.plugin.idea;

import com.aitest.plugin.core.model.ApiAnalysisResult;
import com.aitest.plugin.core.model.ApiEndpoint;
import com.aitest.plugin.core.model.EndpointParameter;
import com.aitest.plugin.core.model.ParameterLocation;
import com.intellij.openapi.module.Module;
import com.intellij.openapi.module.ModuleUtilCore;
import com.intellij.openapi.project.Project;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.PsiAnnotation;
import com.intellij.psi.PsiAnnotationMemberValue;
import com.intellij.psi.PsiArrayInitializerMemberValue;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiClassObjectAccessExpression;
import com.intellij.psi.PsiClassType;
import com.intellij.psi.PsiConstantEvaluationHelper;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiEnumConstant;
import com.intellij.psi.PsiExpression;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiJavaCodeReferenceElement;
import com.intellij.psi.PsiJavaFile;
import com.intellij.psi.PsiLiteralExpression;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiModifierListOwner;
import com.intellij.psi.PsiParameter;
import com.intellij.psi.PsiPrimitiveType;
import com.intellij.psi.PsiReference;
import com.intellij.psi.PsiType;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.psi.search.searches.AnnotatedElementsSearch;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class PsiEndpointScanner {

    private static final String REST_CONTROLLER = "org.springframework.web.bind.annotation.RestController";
    private static final String CONTROLLER = "org.springframework.stereotype.Controller";
    private static final String REQUEST_MAPPING = "org.springframework.web.bind.annotation.RequestMapping";
    private static final Map<String, String> SHORT_MAPPING_TO_METHOD;
    private static final Set<String> SIMPLE_TYPES = new LinkedHashSet<String>(Arrays.asList(
        "byte", "short", "int", "long", "float", "double", "boolean", "char",
        "Byte", "Short", "Integer", "Long", "Float", "Double", "Boolean", "Character",
        "String", "BigDecimal", "BigInteger", "Date", "LocalDate", "LocalDateTime", "LocalTime",
        "OffsetDateTime", "Instant", "UUID", "Object"
    ));

    static {
        Map<String, String> mappings = new LinkedHashMap<String, String>();
        mappings.put("org.springframework.web.bind.annotation.GetMapping", "GET");
        mappings.put("org.springframework.web.bind.annotation.PostMapping", "POST");
        mappings.put("org.springframework.web.bind.annotation.PutMapping", "PUT");
        mappings.put("org.springframework.web.bind.annotation.DeleteMapping", "DELETE");
        mappings.put("org.springframework.web.bind.annotation.PatchMapping", "PATCH");
        SHORT_MAPPING_TO_METHOD = Collections.unmodifiableMap(mappings);
    }

    private final Project project;
    private final GlobalSearchScope projectScope;
    private final JavaPsiFacade javaPsiFacade;
    private final PsiConstantEvaluationHelper constantEvaluationHelper;

    PsiEndpointScanner(Project project) {
        this.project = project;
        this.projectScope = GlobalSearchScope.projectScope(project);
        this.javaPsiFacade = JavaPsiFacade.getInstance(project);
        this.constantEvaluationHelper = javaPsiFacade.getConstantEvaluationHelper();
    }

    ApiAnalysisResult scan() {
        List<ApiEndpoint> endpoints = new ArrayList<ApiEndpoint>();
        for (PsiClass controllerClass : findControllerClasses()) {
            endpoints.addAll(scanController(controllerClass));
        }

        Collections.sort(endpoints, new Comparator<ApiEndpoint>() {
            @Override
            public int compare(ApiEndpoint left, ApiEndpoint right) {
                int moduleCompare = left.getModuleName().compareTo(right.getModuleName());
                if (moduleCompare != 0) {
                    return moduleCompare;
                }
                int packageCompare = left.getPackageName().compareTo(right.getPackageName());
                if (packageCompare != 0) {
                    return packageCompare;
                }
                int controllerCompare = left.getControllerClass().compareTo(right.getControllerClass());
                if (controllerCompare != 0) {
                    return controllerCompare;
                }
                int pathCompare = left.getPath().compareTo(right.getPath());
                if (pathCompare != 0) {
                    return pathCompare;
                }
                return left.getMethodName().compareTo(right.getMethodName());
            }
        });

        PsiDtoScanner.ScanResult dtoScanResult = new PsiDtoScanner(project).scan(endpoints);
        return new ApiAnalysisResult(endpoints, dtoScanResult.getDefinitions(), dtoScanResult.getUnresolvedTypes());
    }

    private List<ApiEndpoint> scanController(PsiClass controllerClass) {
        List<ApiEndpoint> endpoints = new ArrayList<ApiEndpoint>();
        MappingInfo classMapping = resolveMapping(controllerClass, new LinkedHashSet<String>());
        String classPath = classMapping == null ? "" : classMapping.path;
        String packageName = packageNameOf(controllerClass);
        String moduleName = moduleNameOf(controllerClass);

        for (PsiMethod method : controllerClass.getMethods()) {
            MappingInfo methodMapping = resolveMapping(method, new LinkedHashSet<String>());
            if (methodMapping == null) {
                continue;
            }

            String requestBodyType = null;
            List<EndpointParameter> parameters = new ArrayList<EndpointParameter>();
            for (PsiParameter parameter : method.getParameterList().getParameters()) {
                ParameterParseResult parsedParameter = parseParameter(parameter);
                if (parsedParameter == null) {
                    continue;
                }
                if (parsedParameter.location == ParameterLocation.BODY) {
                    requestBodyType = simpleName(parsedParameter.javaType);
                } else {
                    parameters.add(new EndpointParameter(
                        parsedParameter.name,
                        parsedParameter.javaType,
                        parsedParameter.location,
                        parsedParameter.required
                    ));
                }
            }

            SwaggerInfo swaggerInfo = extractSwaggerInfo(method);
            String fullPath = normalizePath(classPath, methodMapping.path);
            String displayName = isEmpty(swaggerInfo.summary) ? methodMapping.httpMethod + " " + fullPath : swaggerInfo.summary;
            PsiFile containingFile = controllerClass.getContainingFile();
            endpoints.add(new ApiEndpoint(
                "",
                moduleName,
                packageName,
                safe(controllerClass.getName()),
                safe(method.getName()),
                methodMapping.httpMethod,
                fullPath,
                requestBodyType,
                containingFile == null || containingFile.getVirtualFile() == null ? "" : containingFile.getVirtualFile().getPath(),
                displayName,
                swaggerInfo.summary,
                swaggerInfo.description,
                parameters
            ));
        }
        return endpoints;
    }

    private Set<PsiClass> findControllerClasses() {
        LinkedHashSet<PsiClass> classes = new LinkedHashSet<PsiClass>();
        collectAnnotatedClasses(classes, REST_CONTROLLER);
        collectAnnotatedClasses(classes, CONTROLLER);
        return classes;
    }

    private void collectAnnotatedClasses(Set<PsiClass> output, String annotationQualifiedName) {
        PsiClass annotationClass = javaPsiFacade.findClass(annotationQualifiedName, GlobalSearchScope.allScope(project));
        if (annotationClass == null) {
            return;
        }
        Collection<PsiClass> matches = AnnotatedElementsSearch.searchPsiClasses(annotationClass, projectScope).findAll();
        output.addAll(matches);
    }

    private MappingInfo resolveMapping(PsiModifierListOwner owner, Set<String> visitedAnnotations) {
        for (PsiAnnotation annotation : owner.getAnnotations()) {
            MappingInfo direct = toMappingInfo(annotation);
            if (direct != null) {
                return direct;
            }
        }
        for (PsiAnnotation annotation : owner.getAnnotations()) {
            String qualifiedName = annotation.getQualifiedName();
            if (isEmpty(qualifiedName) || !visitedAnnotations.add(qualifiedName)) {
                continue;
            }
            PsiClass annotationClass = annotation.resolveAnnotationType();
            if (annotationClass == null) {
                continue;
            }
            MappingInfo nested = resolveMapping(annotationClass, visitedAnnotations);
            if (nested != null) {
                return nested;
            }
        }
        return null;
    }

    private MappingInfo toMappingInfo(PsiAnnotation annotation) {
        String qualifiedName = annotation.getQualifiedName();
        if (isEmpty(qualifiedName)) {
            return null;
        }
        if (SHORT_MAPPING_TO_METHOD.containsKey(qualifiedName)) {
            return new MappingInfo(SHORT_MAPPING_TO_METHOD.get(qualifiedName), extractPath(annotation));
        }
        if (REQUEST_MAPPING.equals(qualifiedName)) {
            return new MappingInfo(extractRequestMethod(annotation), extractPath(annotation));
        }
        return null;
    }

    private String extractPath(PsiAnnotation annotation) {
        String value = readStringValue(annotation.findAttributeValue("value"));
        if (!isEmpty(value)) {
            return value;
        }
        value = readStringValue(annotation.findAttributeValue("path"));
        return isEmpty(value) ? "" : value;
    }

    private String extractRequestMethod(PsiAnnotation annotation) {
        PsiAnnotationMemberValue memberValue = annotation.findAttributeValue("method");
        if (memberValue instanceof PsiArrayInitializerMemberValue) {
            PsiAnnotationMemberValue[] initializers = ((PsiArrayInitializerMemberValue) memberValue).getInitializers();
            return initializers.length == 0 ? "GET" : extractEnumName(initializers[0]);
        }
        if (memberValue == null) {
            return "GET";
        }
        return extractEnumName(memberValue);
    }

    private String extractEnumName(PsiAnnotationMemberValue memberValue) {
        if (memberValue == null) {
            return "GET";
        }
        if (memberValue instanceof PsiReference) {
            PsiElement resolved = ((PsiReference) memberValue).resolve();
            if (resolved instanceof PsiEnumConstant) {
                return ((PsiEnumConstant) resolved).getName();
            }
        }
        String text = memberValue.getText();
        int lastDot = text.lastIndexOf('.');
        return lastDot >= 0 ? text.substring(lastDot + 1) : text;
    }

    private ParameterParseResult parseParameter(PsiParameter parameter) {
        if (parameter == null) {
            return null;
        }
        PsiType parameterType = parameter.getType();
        String javaType = toDisplayType(parameterType);
        String parameterName = safe(parameter.getName());

        PsiAnnotation requestBody = findAnnotation(parameter, "org.springframework.web.bind.annotation.RequestBody");
        if (requestBody != null) {
            return new ParameterParseResult(parameterName, javaType, ParameterLocation.BODY, readBooleanAttribute(requestBody, "required", true));
        }
        PsiAnnotation pathVariable = findAnnotation(parameter, "org.springframework.web.bind.annotation.PathVariable");
        if (pathVariable != null) {
            return new ParameterParseResult(resolveParameterName(parameterName, pathVariable), javaType, ParameterLocation.PATH, true);
        }
        PsiAnnotation requestParam = findAnnotation(parameter, "org.springframework.web.bind.annotation.RequestParam");
        if (requestParam != null) {
            return new ParameterParseResult(resolveParameterName(parameterName, requestParam), javaType, ParameterLocation.QUERY, readBooleanAttribute(requestParam, "required", true));
        }
        PsiAnnotation requestHeader = findAnnotation(parameter, "org.springframework.web.bind.annotation.RequestHeader");
        if (requestHeader != null) {
            return new ParameterParseResult(resolveParameterName(parameterName, requestHeader), javaType, ParameterLocation.HEADER, readBooleanAttribute(requestHeader, "required", true));
        }

        if (!isSimpleType(parameterType)) {
            return new ParameterParseResult(parameterName, javaType, ParameterLocation.MODEL_ATTRIBUTE, false);
        }
        return new ParameterParseResult(parameterName, javaType, ParameterLocation.QUERY, false);
    }

    private PsiAnnotation findAnnotation(PsiParameter parameter, String annotationQualifiedName) {
        for (PsiAnnotation annotation : parameter.getAnnotations()) {
            if (annotationQualifiedName.equals(annotation.getQualifiedName())) {
                return annotation;
            }
        }
        return null;
    }

    private String resolveParameterName(String fallback, PsiAnnotation annotation) {
        String value = readStringValue(annotation.findAttributeValue("value"));
        if (!isEmpty(value)) {
            return value;
        }
        value = readStringValue(annotation.findAttributeValue("name"));
        return isEmpty(value) ? fallback : value;
    }

    private boolean readBooleanAttribute(PsiAnnotation annotation, String attributeName, boolean defaultValue) {
        PsiAnnotationMemberValue memberValue = annotation.findAttributeValue(attributeName);
        if (memberValue instanceof PsiLiteralExpression) {
            Object value = ((PsiLiteralExpression) memberValue).getValue();
            return value instanceof Boolean ? ((Boolean) value).booleanValue() : defaultValue;
        }
        return defaultValue;
    }

    private String readStringValue(PsiAnnotationMemberValue memberValue) {
        if (memberValue == null) {
            return "";
        }
        if (memberValue instanceof PsiArrayInitializerMemberValue) {
            PsiAnnotationMemberValue[] initializers = ((PsiArrayInitializerMemberValue) memberValue).getInitializers();
            return initializers.length == 0 ? "" : readStringValue(initializers[0]);
        }
        if (memberValue instanceof PsiLiteralExpression) {
            Object value = ((PsiLiteralExpression) memberValue).getValue();
            return value == null ? "" : String.valueOf(value);
        }
        if (memberValue instanceof PsiClassObjectAccessExpression) {
            return memberValue.getText();
        }
        if (memberValue instanceof PsiExpression) {
            Object value = constantEvaluationHelper.computeConstantExpression((PsiExpression) memberValue);
            if (value != null) {
                return String.valueOf(value);
            }
        }
        return stripQuotes(memberValue.getText());
    }

    private SwaggerInfo extractSwaggerInfo(PsiMethod method) {
        SwaggerInfo info = new SwaggerInfo("", "");
        for (PsiAnnotation annotation : method.getAnnotations()) {
            String qualifiedName = annotation.getQualifiedName();
            if ("io.swagger.v3.oas.annotations.Operation".equals(qualifiedName)) {
                String summary = readStringValue(annotation.findAttributeValue("summary"));
                String description = readStringValue(annotation.findAttributeValue("description"));
                return new SwaggerInfo(summary, description);
            }
            if ("io.swagger.annotations.ApiOperation".equals(qualifiedName)) {
                String summary = readStringValue(annotation.findAttributeValue("value"));
                String description = readStringValue(annotation.findAttributeValue("notes"));
                return new SwaggerInfo(summary, description);
            }
        }
        return info;
    }

    private String moduleNameOf(PsiClass psiClass) {
        Module module = ModuleUtilCore.findModuleForPsiElement(psiClass);
        return module == null ? "" : safe(module.getName());
    }

    private String packageNameOf(PsiClass psiClass) {
        PsiFile file = psiClass.getContainingFile();
        if (file instanceof PsiJavaFile) {
            return safe(((PsiJavaFile) file).getPackageName());
        }
        return "";
    }

    private boolean isSimpleType(PsiType type) {
        if (type == null) {
            return true;
        }
        if (type instanceof PsiPrimitiveType) {
            return true;
        }
        if (type.getArrayDimensions() > 0) {
            return isSimpleType(type.getDeepComponentType());
        }
        String presentableText = toDisplayType(type);
        String simpleName = simpleName(presentableText);
        if (SIMPLE_TYPES.contains(simpleName)) {
            return true;
        }
        String lowerCase = simpleName.toLowerCase(Locale.ROOT);
        return "list".equals(lowerCase) || "set".equals(lowerCase) || "collection".equals(lowerCase) || "map".equals(lowerCase);
    }

    private String toDisplayType(PsiType type) {
        if (type == null) {
            return "";
        }
        if (type instanceof PsiClassType) {
            return type.getPresentableText();
        }
        return type.getPresentableText();
    }

    private String normalizePath(String classPath, String methodPath) {
        String left = trimSlashes(classPath);
        String right = trimSlashes(methodPath);
        if (isEmpty(left) && isEmpty(right)) {
            return "/";
        }
        if (isEmpty(left)) {
            return "/" + right;
        }
        if (isEmpty(right)) {
            return "/" + left;
        }
        return "/" + left + "/" + right;
    }

    private String trimSlashes(String path) {
        if (isEmpty(path)) {
            return "";
        }
        String value = path.trim();
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private String stripQuotes(String text) {
        if (text == null) {
            return "";
        }
        String value = text.trim();
        if (value.startsWith("\"") && value.endsWith("\"") && value.length() >= 2) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private String simpleName(String typeName) {
        if (typeName == null) {
            return "";
        }
        String trimmed = typeName.trim();
        int genericIndex = trimmed.indexOf('<');
        if (genericIndex >= 0) {
            trimmed = trimmed.substring(0, genericIndex);
        }
        int lastDot = trimmed.lastIndexOf('.');
        return lastDot >= 0 ? trimmed.substring(lastDot + 1) : trimmed;
    }

    private String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static final class MappingInfo {
        private final String httpMethod;
        private final String path;

        private MappingInfo(String httpMethod, String path) {
            this.httpMethod = httpMethod == null || httpMethod.trim().isEmpty() ? "GET" : httpMethod.trim();
            this.path = path == null ? "" : path.trim();
        }
    }

    private static final class ParameterParseResult {
        private final String name;
        private final String javaType;
        private final ParameterLocation location;
        private final boolean required;

        private ParameterParseResult(String name, String javaType, ParameterLocation location, boolean required) {
            this.name = name;
            this.javaType = javaType;
            this.location = location;
            this.required = required;
        }
    }

    private static final class SwaggerInfo {
        private final String summary;
        private final String description;

        private SwaggerInfo(String summary, String description) {
            this.summary = summary == null ? "" : summary.trim();
            this.description = description == null ? "" : description.trim();
        }
    }
}
