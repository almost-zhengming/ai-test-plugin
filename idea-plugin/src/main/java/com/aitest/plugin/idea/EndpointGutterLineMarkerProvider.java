package com.aitest.plugin.idea;

import com.intellij.codeHighlighting.Pass;
import com.intellij.codeInsight.daemon.LineMarkerInfo;
import com.intellij.codeInsight.daemon.LineMarkerProviderDescriptor;
import com.intellij.openapi.editor.markup.GutterIconRenderer;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.IconLoader;
import com.intellij.psi.JavaPsiFacade;
import com.intellij.psi.PsiAnnotation;
import com.intellij.psi.PsiAnnotationMemberValue;
import com.intellij.psi.PsiArrayInitializerMemberValue;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiConstantEvaluationHelper;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiExpression;
import com.intellij.psi.PsiIdentifier;
import com.intellij.psi.PsiJavaFile;
import com.intellij.psi.PsiLiteralExpression;
import com.intellij.psi.PsiMethod;
import com.intellij.psi.PsiModifierListOwner;
import com.intellij.psi.PsiManager;
import com.intellij.psi.PsiReference;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;

import javax.swing.Icon;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class EndpointGutterLineMarkerProvider extends LineMarkerProviderDescriptor {

    private static final Set<String> CONTROLLER_ANNOTATIONS = new LinkedHashSet<String>(Arrays.asList(
        "org.springframework.web.bind.annotation.RestController",
        "org.springframework.stereotype.Controller"
    ));
    private static final Set<String> REQUEST_MAPPING_ANNOTATIONS = new LinkedHashSet<String>(Arrays.asList(
        "org.springframework.web.bind.annotation.RequestMapping",
        "org.springframework.web.bind.annotation.GetMapping",
        "org.springframework.web.bind.annotation.PostMapping",
        "org.springframework.web.bind.annotation.PutMapping",
        "org.springframework.web.bind.annotation.DeleteMapping",
        "org.springframework.web.bind.annotation.PatchMapping"
    ));
    private static final Map<String, String> SHORT_MAPPING_TO_METHOD = createShortMappingMethods();
    private static final String REQUEST_MAPPING = "org.springframework.web.bind.annotation.RequestMapping";
    private static final Icon GUTTER_ICON = IconLoader.getIcon("/icons/ai-test-toolwindow.svg", EndpointGutterLineMarkerProvider.class);

    @Override
    public String getName() {
        return "AI 测试接口定位";
    }

    @Override
    public Icon getIcon() {
        return GUTTER_ICON;
    }

    @Override
    public LineMarkerInfo<?> getLineMarkerInfo(PsiElement element) {
        if (!(element instanceof PsiIdentifier) || !(element.getParent() instanceof PsiMethod)) {
            return null;
        }
        PsiMethod method = (PsiMethod) element.getParent();
        if (method.getNameIdentifier() != element) {
            return null;
        }
        return buildMarkerInfo(method, (PsiIdentifier) element);
    }

    private LineMarkerInfo<?> buildMarkerInfo(PsiMethod method, PsiIdentifier identifier) {
        if (method == null || identifier == null) {
            return null;
        }
        PsiClass containingClass = method.getContainingClass();
        if (containingClass == null || !isController(containingClass) || !hasRequestMapping(method)) {
            return null;
        }
        final Project project = method.getProject();
        String sourceFile = method.getContainingFile() == null || method.getContainingFile().getVirtualFile() == null
            ? ""
            : method.getContainingFile().getVirtualFile().getPath();
        final String controllerClass = containingClass.getName() == null ? "" : containingClass.getName();
        final String methodName = method.getName();
        return new LineMarkerInfo<PsiIdentifier>(
            identifier,
            identifier.getTextRange(),
            GUTTER_ICON,
            Pass.LINE_MARKERS,
            psiElement -> "在 AI 测试插件中打开并选中该接口",
            (mouseEvent, elt) -> AiTestToolWindowNavigator.openAndSelectEndpoint(project, sourceFile, controllerClass, methodName),
            GutterIconRenderer.Alignment.LEFT
        );
    }

    private boolean isController(PsiClass psiClass) {
        return hasAnyAnnotation(psiClass, CONTROLLER_ANNOTATIONS, new LinkedHashSet<String>());
    }

    private boolean hasRequestMapping(PsiMethod method) {
        return hasAnyAnnotation(method, REQUEST_MAPPING_ANNOTATIONS, new LinkedHashSet<String>());
    }

    private boolean hasAnyAnnotation(PsiModifierListOwner owner, Set<String> candidates, Set<String> visited) {
        if (owner == null) {
            return false;
        }
        for (PsiAnnotation annotation : owner.getAnnotations()) {
            if (matchesCandidate(annotation, candidates)) {
                return true;
            }
        }
        for (PsiAnnotation annotation : owner.getAnnotations()) {
            String qualifiedName = annotation.getQualifiedName();
            if (qualifiedName == null || !visited.add(qualifiedName)) {
                continue;
            }
            PsiClass annotationClass = annotation.resolveAnnotationType();
            if (annotationClass != null && hasAnyAnnotation(annotationClass, candidates, visited)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesCandidate(PsiAnnotation annotation, Set<String> candidates) {
        if (annotation == null) {
            return false;
        }
        String qualifiedName = annotation.getQualifiedName();
        if (qualifiedName != null && candidates.contains(qualifiedName)) {
            return true;
        }
        String shortName = annotation.getNameReferenceElement() == null
            ? ""
            : annotation.getNameReferenceElement().getReferenceName();
        if (shortName.isEmpty()) {
            return false;
        }
        for (String candidate : candidates) {
            int dot = candidate.lastIndexOf('.');
            String candidateShortName = dot >= 0 ? candidate.substring(dot + 1) : candidate;
            if (shortName.equals(candidateShortName)) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, String> createShortMappingMethods() {
        Map<String, String> mappings = new LinkedHashMap<String, String>();
        mappings.put("org.springframework.web.bind.annotation.GetMapping", "GET");
        mappings.put("org.springframework.web.bind.annotation.PostMapping", "POST");
        mappings.put("org.springframework.web.bind.annotation.PutMapping", "PUT");
        mappings.put("org.springframework.web.bind.annotation.DeleteMapping", "DELETE");
        mappings.put("org.springframework.web.bind.annotation.PatchMapping", "PATCH");
        return mappings;
    }

    private static final class EndpointActionContext {
        private final String method;
        private final String path;
        private final String fullUrl;
        private final String curlCommand;

        private EndpointActionContext(String method, String path, String fullUrl, String curlCommand) {
            this.method = safe(method, "GET");
            this.path = safe(path, "/");
            this.fullUrl = safe(fullUrl, this.path);
            this.curlCommand = safe(curlCommand, "curl '" + escapeShell(this.fullUrl) + "'");
        }

        static EndpointActionContext resolve(Project project, String sourceFile, String controllerClass, String methodName) {
            PsiMethod method = findMethod(project, sourceFile, controllerClass, methodName);
            PsiClass containingClass = method == null ? null : method.getContainingClass();
            String httpMethod = "GET";
            String endpointPath = "/";
            if (method != null && containingClass != null) {
                MappingInfo classMapping = resolveMapping(containingClass, new LinkedHashSet<String>(), project);
                MappingInfo methodMapping = resolveMapping(method, new LinkedHashSet<String>(), project);
                if (methodMapping != null) {
                    httpMethod = safe(methodMapping.httpMethod, "GET");
                    endpointPath = normalizePath(classMapping == null ? "" : classMapping.path, methodMapping.path);
                }
            }
            String baseUrl = resolveBaseUrl(project);
            String fullUrl = combineBaseUrl(baseUrl, endpointPath);
            return new EndpointActionContext(httpMethod, endpointPath, fullUrl, buildCurlCommand(httpMethod, fullUrl, resolveGlobalHeaders(project)));
        }

        static EndpointActionContext empty() {
            return new EndpointActionContext("GET", "/", "/", "curl '/'");
        }

        String getPath() {
            return path;
        }

        String getFullUrl() {
            return fullUrl;
        }

        String getCurlCommand() {
            return curlCommand;
        }

        @Override
        public boolean equals(Object object) {
            if (this == object) {
                return true;
            }
            if (!(object instanceof EndpointActionContext)) {
                return false;
            }
            EndpointActionContext other = (EndpointActionContext) object;
            return method.equals(other.method)
                && path.equals(other.path)
                && fullUrl.equals(other.fullUrl)
                && curlCommand.equals(other.curlCommand);
        }

        @Override
        public int hashCode() {
            int result = method.hashCode();
            result = 31 * result + path.hashCode();
            result = 31 * result + fullUrl.hashCode();
            result = 31 * result + curlCommand.hashCode();
            return result;
        }

        private static MappingInfo resolveMapping(PsiModifierListOwner owner, Set<String> visitedAnnotations, Project project) {
            if (owner == null) {
                return null;
            }
            for (PsiAnnotation annotation : owner.getAnnotations()) {
                MappingInfo direct = toMappingInfo(annotation, project);
                if (direct != null) {
                    return direct;
                }
            }
            for (PsiAnnotation annotation : owner.getAnnotations()) {
                String qualifiedName = annotation.getQualifiedName();
                if (qualifiedName == null || qualifiedName.trim().isEmpty() || !visitedAnnotations.add(qualifiedName)) {
                    continue;
                }
                PsiClass annotationClass = annotation.resolveAnnotationType();
                if (annotationClass == null) {
                    continue;
                }
                MappingInfo nested = resolveMapping(annotationClass, visitedAnnotations, project);
                if (nested != null) {
                    return nested;
                }
            }
            return null;
        }

        private static MappingInfo toMappingInfo(PsiAnnotation annotation, Project project) {
            String qualifiedName = annotation.getQualifiedName();
            if (qualifiedName == null || qualifiedName.trim().isEmpty()) {
                return null;
            }
            if (SHORT_MAPPING_TO_METHOD.containsKey(qualifiedName)) {
                return new MappingInfo(SHORT_MAPPING_TO_METHOD.get(qualifiedName), extractPath(annotation, project));
            }
            if (REQUEST_MAPPING.equals(qualifiedName)) {
                return new MappingInfo(extractRequestMethod(annotation), extractPath(annotation, project));
            }
            return null;
        }

        private static String extractPath(PsiAnnotation annotation, Project project) {
            String value = readStringValue(annotation.findAttributeValue("value"), project);
            if (!value.isEmpty()) {
                return value;
            }
            value = readStringValue(annotation.findAttributeValue("path"), project);
            return value;
        }

        private static String extractRequestMethod(PsiAnnotation annotation) {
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

        private static String extractEnumName(PsiAnnotationMemberValue memberValue) {
            if (memberValue instanceof PsiReference) {
                PsiElement resolved = ((PsiReference) memberValue).resolve();
                if (resolved != null) {
                    String resolvedText = resolved.toString();
                    int index = resolvedText.lastIndexOf(':');
                    if (index >= 0 && index + 1 < resolvedText.length()) {
                        return resolvedText.substring(index + 1).trim();
                    }
                }
            }
            String text = memberValue == null ? "GET" : memberValue.getText();
            int lastDot = text.lastIndexOf('.');
            return lastDot >= 0 ? text.substring(lastDot + 1) : text;
        }

        private static String readStringValue(PsiAnnotationMemberValue memberValue, Project project) {
            if (memberValue == null) {
                return "";
            }
            if (memberValue instanceof PsiArrayInitializerMemberValue) {
                PsiAnnotationMemberValue[] initializers = ((PsiArrayInitializerMemberValue) memberValue).getInitializers();
                return initializers.length == 0 ? "" : readStringValue(initializers[0], project);
            }
            if (memberValue instanceof PsiLiteralExpression) {
                Object value = ((PsiLiteralExpression) memberValue).getValue();
                return value == null ? "" : String.valueOf(value);
            }
            if (memberValue instanceof PsiExpression) {
                PsiConstantEvaluationHelper helper = JavaPsiFacade.getInstance(project).getConstantEvaluationHelper();
                Object value = helper.computeConstantExpression((PsiExpression) memberValue);
                if (value != null) {
                    return String.valueOf(value);
                }
            }
            String text = memberValue.getText();
            if (text == null) {
                return "";
            }
            String trimmed = text.trim();
            if (trimmed.startsWith("\"") && trimmed.endsWith("\"") && trimmed.length() >= 2) {
                return trimmed.substring(1, trimmed.length() - 1);
            }
            return trimmed;
        }

        private static String resolveBaseUrl(Project project) {
            PluginSettingsService settingsService = PluginSettingsService.getInstance(project);
            if (settingsService != null) {
                PluginSettingsService.PluginSettingsSnapshot snapshot = settingsService.snapshot();
                if (snapshot != null && !snapshot.getBaseUrl().trim().isEmpty()) {
                    return snapshot.getBaseUrl().trim();
                }
            }
            try {
                if (project.getBasePath() != null) {
                    IdeaServiceConfig config = new PsiConfigReader(project, java.nio.file.Paths.get(project.getBasePath())).read();
                    if (config != null && config.hasInferredBaseUrl()) {
                        return config.getInferredBaseUrl();
                    }
                }
            } catch (Exception ignore) {
            }
            return "http://127.0.0.1:8080";
        }

        private static Map<String, String> resolveGlobalHeaders(Project project) {
            Map<String, String> headers = new LinkedHashMap<String, String>();
            PluginSettingsService settingsService = PluginSettingsService.getInstance(project);
            if (settingsService == null) {
                return headers;
            }
            PluginSettingsService.PluginSettingsSnapshot snapshot = settingsService.snapshot();
            if (snapshot == null || snapshot.getGlobalHeaders().trim().isEmpty()) {
                return headers;
            }
            String[] lines = snapshot.getGlobalHeaders().split("\\r?\\n");
            for (String line : lines) {
                String trimmed = line == null ? "" : line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                int colonIndex = trimmed.indexOf(':');
                if (colonIndex <= 0) {
                    continue;
                }
                headers.put(trimmed.substring(0, colonIndex).trim(), trimmed.substring(colonIndex + 1).trim());
            }
            return headers;
        }

        private static String buildCurlCommand(String method, String fullUrl, Map<String, String> headers) {
            StringBuilder builder = new StringBuilder();
            builder.append("curl");
            if (!"GET".equalsIgnoreCase(method)) {
                builder.append(" -X ").append(method);
            }
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                builder.append(" -H '")
                    .append(escapeShell(entry.getKey()))
                    .append(": ")
                    .append(escapeShell(entry.getValue()))
                    .append("'");
            }
            builder.append(" '").append(escapeShell(fullUrl)).append("'");
            return builder.toString();
        }

        private static String combineBaseUrl(String baseUrl, String path) {
            String normalizedBaseUrl = safe(baseUrl, "http://127.0.0.1:8080");
            String normalizedPath = safe(path, "/");
            if (!normalizedPath.startsWith("/")) {
                normalizedPath = "/" + normalizedPath;
            }
            if (normalizedBaseUrl.endsWith("/")) {
                return normalizedBaseUrl.substring(0, normalizedBaseUrl.length() - 1) + normalizedPath;
            }
            return normalizedBaseUrl + normalizedPath;
        }

        private static String normalizePath(String classPath, String methodPath) {
            String left = trimSlashes(classPath);
            String right = trimSlashes(methodPath);
            if (left.isEmpty() && right.isEmpty()) {
                return "/";
            }
            if (left.isEmpty()) {
                return "/" + right;
            }
            if (right.isEmpty()) {
                return "/" + left;
            }
            return "/" + left + "/" + right;
        }

        private static String trimSlashes(String path) {
            String value = path == null ? "" : path.trim();
            while (value.startsWith("/")) {
                value = value.substring(1);
            }
            while (value.endsWith("/")) {
                value = value.substring(0, value.length() - 1);
            }
            return value;
        }

        private static String safe(String value, String fallback) {
            String normalized = value == null ? "" : value.trim();
            return normalized.isEmpty() ? fallback : normalized;
        }

        private static String escapeShell(String value) {
            return (value == null ? "" : value).replace("'", "'\"'\"'");
        }

        private static PsiMethod findMethod(Project project, String sourceFile, String controllerClass, String methodName) {
            if (project == null || sourceFile == null || sourceFile.trim().isEmpty() || methodName == null || methodName.trim().isEmpty()) {
                return null;
            }
            VirtualFile virtualFile = LocalFileSystem.getInstance().findFileByPath(sourceFile);
            if (virtualFile == null) {
                return null;
            }
            PsiElement psiFile = PsiManager.getInstance(project).findFile(virtualFile);
            if (!(psiFile instanceof PsiJavaFile)) {
                return null;
            }
            for (PsiClass psiClass : ((PsiJavaFile) psiFile).getClasses()) {
                if (controllerClass != null && !controllerClass.trim().isEmpty()) {
                    String simpleName = psiClass.getName() == null ? "" : psiClass.getName().trim();
                    if (!controllerClass.equals(simpleName)) {
                        continue;
                    }
                }
                for (PsiMethod psiMethod : psiClass.getMethods()) {
                    if (methodName.equals(psiMethod.getName())) {
                        return psiMethod;
                    }
                }
            }
            return null;
        }
    }

    private static final class MappingInfo {
        private final String httpMethod;
        private final String path;

        private MappingInfo(String httpMethod, String path) {
            this.httpMethod = httpMethod == null ? "GET" : httpMethod.trim();
            this.path = path == null ? "" : path.trim();
        }
    }
}
