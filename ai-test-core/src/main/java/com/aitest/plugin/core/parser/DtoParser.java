package com.aitest.plugin.core.parser;

import com.aitest.plugin.core.model.DtoDefinition;
import com.aitest.plugin.core.model.DtoField;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

final class DtoParser {

    private static final Pattern FIELD_PATTERN = Pattern.compile(
        "(?:private|protected|public)?\\s*(?!class\\b|interface\\b|enum\\b)(?:static\\s+)?(?:final\\s+)?([\\w<>, ?\\[\\].]+)\\s+(\\w+)\\s*;$",
        Pattern.DOTALL
    );

    DtoDefinition parse(Path file) throws IOException {
        String source = JavaSourceUtils.stripComments(JavaSourceUtils.readSource(file));
        if (source.contains(" enum ")) {
            return new DtoDefinition(file.getFileName().toString().replace(".java", ""), file.toString(), Collections.<DtoField>emptyList());
        }

        String className = JavaSourceUtils.extractClassName(source);
        String classBody = JavaSourceUtils.extractClassBody(source, className);

        List<DtoField> fields = new ArrayList<DtoField>();
        for (TopLevelMember member : JavaSourceUtils.extractTopLevelMembers(classBody)) {
            if (member.isBlockMember()) {
                continue;
            }
            String declaration = member.getDeclaration();
            List<JavaAnnotation> annotations = JavaAnnotationParser.parse(declaration);
            String cleaned = JavaAnnotationParser.stripAnnotations(declaration)
                .replace('\n', ' ')
                .replace('\r', ' ')
                .replaceAll("\\s+", " ")
                .trim();
            java.util.regex.Matcher matcher = FIELD_PATTERN.matcher(cleaned);
            if (!matcher.find()) {
                continue;
            }
            String javaType = matcher.group(1).trim();
            String fieldName = matcher.group(2).trim();

            List<String> constraints = extractConstraints(annotations);
            boolean required = isRequired(constraints);
            fields.add(new DtoField(fieldName, javaType, required, constraints));
        }

        return new DtoDefinition(className, file.toString(), fields);
    }

    private List<String> extractConstraints(List<JavaAnnotation> annotations) {
        List<String> constraints = new ArrayList<String>();
        for (JavaAnnotation annotation : annotations) {
            String name = annotation.getName();
            if (isValidationAnnotation(name)) {
                String attributes = annotation.getAttributes();
                constraints.add(attributes.isEmpty() ? name : name + "(" + compactAttributes(attributes) + ")");
            }
        }
        return constraints;
    }

    private boolean isRequired(List<String> constraints) {
        for (String constraint : constraints) {
            if (constraint.startsWith("NotNull") || constraint.startsWith("NotBlank") || constraint.startsWith("NotEmpty")) {
                return true;
            }
        }
        return false;
    }

    private boolean isValidationAnnotation(String name) {
        return "NotNull".equals(name)
            || "NotBlank".equals(name)
            || "NotEmpty".equals(name)
            || "Size".equals(name)
            || "Pattern".equals(name)
            || "Min".equals(name)
            || "Max".equals(name)
            || "Email".equals(name)
            || "Length".equals(name);
    }

    private String compactAttributes(String text) {
        return text.replace('\n', ' ')
            .replace('\r', ' ')
            .replaceAll("\\s+", " ")
            .trim();
    }
}
