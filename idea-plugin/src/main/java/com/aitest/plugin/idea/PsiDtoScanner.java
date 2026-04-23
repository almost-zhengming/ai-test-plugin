package com.aitest.plugin.idea;

import com.aitest.plugin.core.model.ApiEndpoint;
import com.aitest.plugin.core.model.DtoDefinition;
import com.aitest.plugin.core.model.DtoField;
import com.aitest.plugin.core.model.EndpointParameter;
import com.aitest.plugin.core.model.ParameterLocation;
import com.intellij.openapi.project.Project;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.PsiAnnotation;
import com.intellij.psi.PsiAnnotationParameterList;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiClassType;
import com.intellij.psi.PsiField;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiModifier;
import com.intellij.psi.PsiPrimitiveType;
import com.intellij.psi.PsiType;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.psi.search.PsiShortNamesCache;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class PsiDtoScanner {

    private static final Set<String> VALIDATION_ANNOTATIONS = new LinkedHashSet<String>(Arrays.asList(
        "NotNull", "NotBlank", "NotEmpty", "Size", "Pattern", "Min", "Max", "Email", "Length"
    ));
    private static final Set<String> SIMPLE_TYPES = new LinkedHashSet<String>(Arrays.asList(
        "byte", "short", "int", "long", "float", "double", "boolean", "char",
        "Byte", "Short", "Integer", "Long", "Float", "Double", "Boolean", "Character",
        "String", "BigDecimal", "BigInteger", "Date", "LocalDate", "LocalDateTime", "LocalTime",
        "OffsetDateTime", "Instant", "UUID", "Object"
    ));

    private final Project project;
    private final GlobalSearchScope projectScope;
    private final JavaPsiFacade javaPsiFacade;
    private final PsiShortNamesCache shortNamesCache;

    PsiDtoScanner(Project project) {
        this.project = project;
        this.projectScope = GlobalSearchScope.projectScope(project);
        this.javaPsiFacade = JavaPsiFacade.getInstance(project);
        this.shortNamesCache = PsiShortNamesCache.getInstance(project);
    }

    ScanResult scan(List<ApiEndpoint> endpoints) {
        LinkedHashMap<String, DtoDefinition> definitions = new LinkedHashMap<String, DtoDefinition>();
        LinkedHashSet<String> unresolvedTypes = new LinkedHashSet<String>();
        Deque<String> queue = new ArrayDeque<String>();
        LinkedHashSet<String> queued = new LinkedHashSet<String>();

        for (ApiEndpoint endpoint : endpoints) {
            if (!isEmpty(endpoint.getRequestBodyType())) {
                enqueue(queue, queued, endpoint.getRequestBodyType());
            }
            for (EndpointParameter parameter : endpoint.getParameters()) {
                if (parameter.getLocation() == ParameterLocation.MODEL_ATTRIBUTE) {
                    enqueue(queue, queued, parameter.getJavaType());
                }
            }
        }

        while (!queue.isEmpty()) {
            String typeName = queue.removeFirst();
            String simpleName = simpleName(typeName);
            if (definitions.containsKey(simpleName) || unresolvedTypes.contains(simpleName) || isSimpleType(simpleName)) {
                continue;
            }
            PsiClass psiClass = resolveClass(typeName);
            if (psiClass == null) {
                unresolvedTypes.add(simpleName);
                continue;
            }

            DtoDefinition definition = toDtoDefinition(psiClass);
            definitions.put(definition.getClassName(), definition);
            for (DtoField field : definition.getFields()) {
                for (String referencedType : extractReferencedTypes(field.getJavaType())) {
                    enqueue(queue, queued, referencedType);
                }
            }
        }

        return new ScanResult(definitions, unresolvedTypes);
    }

    private DtoDefinition toDtoDefinition(PsiClass psiClass) {
        List<DtoField> fields = new ArrayList<DtoField>();
        for (PsiField field : psiClass.getAllFields()) {
            if (field.hasModifierProperty(PsiModifier.STATIC)) {
                continue;
            }
            List<String> constraints = new ArrayList<String>();
            boolean required = false;
            for (PsiAnnotation annotation : field.getAnnotations()) {
                String annotationName = simpleName(annotation.getQualifiedName());
                if (!VALIDATION_ANNOTATIONS.contains(annotationName)) {
                    continue;
                }
                String parameters = annotationParameters(annotation.getParameterList());
                constraints.add(parameters.isEmpty() ? annotationName : annotationName + parameters);
                if ("NotNull".equals(annotationName) || "NotBlank".equals(annotationName) || "NotEmpty".equals(annotationName)) {
                    required = true;
                }
            }
            fields.add(new DtoField(
                field.getName(),
                toDisplayType(field.getType()),
                required,
                constraints
            ));
        }
        PsiFile file = psiClass.getContainingFile();
        return new DtoDefinition(
            psiClass.getName(),
            file == null || file.getVirtualFile() == null ? "" : file.getVirtualFile().getPath(),
            fields
        );
    }

    private List<String> extractReferencedTypes(String javaType) {
        List<String> referenced = new ArrayList<String>();
        if (isEmpty(javaType)) {
            return referenced;
        }
        int genericStart = javaType.indexOf('<');
        if (genericStart >= 0) {
            int genericEnd = javaType.lastIndexOf('>');
            if (genericEnd > genericStart) {
                String genericBody = javaType.substring(genericStart + 1, genericEnd);
                for (String part : genericBody.split(",")) {
                    String candidate = simpleName(part.trim());
                    if (!candidate.isEmpty() && !isSimpleType(candidate)) {
                        referenced.add(candidate);
                    }
                }
            }
            javaType = javaType.substring(0, genericStart);
        }
        String candidate = simpleName(javaType);
        if (!candidate.isEmpty() && !isSimpleType(candidate)) {
            referenced.add(candidate);
        }
        return referenced;
    }

    private void enqueue(Deque<String> queue, Set<String> queued, String typeName) {
        String candidate = simpleName(typeName);
        if (candidate.isEmpty() || isSimpleType(candidate)) {
            return;
        }
        if (queued.add(candidate)) {
            queue.addLast(candidate);
        }
    }

    private PsiClass resolveClass(String typeName) {
        if (isEmpty(typeName)) {
            return null;
        }
        if (typeName.contains(".")) {
            PsiClass psiClass = javaPsiFacade.findClass(typeName, projectScope);
            if (psiClass != null) {
                return psiClass;
            }
        }
        PsiClass[] classes = shortNamesCache.getClassesByName(simpleName(typeName), projectScope);
        return classes.length == 0 ? null : classes[0];
    }

    private String toDisplayType(PsiType type) {
        if (type == null) {
            return "";
        }
        if (type instanceof PsiPrimitiveType) {
            return type.getPresentableText();
        }
        if (type instanceof PsiClassType) {
            return type.getPresentableText();
        }
        return type.getPresentableText();
    }

    private String annotationParameters(PsiAnnotationParameterList parameterList) {
        if (parameterList == null) {
            return "";
        }
        String text = parameterList.getText();
        return "()".equals(text) ? "" : text;
    }

    private boolean isSimpleType(String typeName) {
        if (isEmpty(typeName)) {
            return true;
        }
        String candidate = simpleName(typeName);
        if (candidate.endsWith("[]")) {
            return isSimpleType(candidate.substring(0, candidate.length() - 2));
        }
        if (SIMPLE_TYPES.contains(candidate)) {
            return true;
        }
        String lowerCase = candidate.toLowerCase(Locale.ROOT);
        return "list".equals(lowerCase) || "set".equals(lowerCase) || "collection".equals(lowerCase) || "map".equals(lowerCase);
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

    private boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    static final class ScanResult {

        private final Map<String, DtoDefinition> definitions;
        private final Set<String> unresolvedTypes;

        private ScanResult(Map<String, DtoDefinition> definitions, Set<String> unresolvedTypes) {
            this.definitions = definitions;
            this.unresolvedTypes = unresolvedTypes;
        }

        Map<String, DtoDefinition> getDefinitions() {
            return definitions;
        }

        Set<String> getUnresolvedTypes() {
            return unresolvedTypes;
        }
    }
}
