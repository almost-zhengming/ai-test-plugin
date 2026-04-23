package com.aitest.plugin.core.parser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class JavaSourceUtils {

    private static final Pattern PACKAGE_PATTERN = Pattern.compile("\\bpackage\\s+([\\w.]+)\\s*;");
    private static final Pattern CLASS_PATTERN = Pattern.compile("\\bclass\\s+(\\w+)");
    private static final Set<String> SIMPLE_TYPES = new LinkedHashSet<String>(Arrays.asList(
        "byte", "short", "int", "long", "float", "double", "boolean", "char",
        "Byte", "Short", "Integer", "Long", "Float", "Double", "Boolean", "Character",
        "String", "BigDecimal", "BigInteger", "Date", "LocalDate", "LocalDateTime", "LocalTime",
        "OffsetDateTime", "Instant", "UUID", "Object"
    ));
    private static final Set<String> CONTAINER_TYPES = new LinkedHashSet<String>(Arrays.asList(
        "List", "Set", "Collection", "Map", "Optional", "Iterable", "ArrayList", "HashSet"
    ));

    private JavaSourceUtils() {
    }

    static String readSource(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    static String stripComments(String text) {
        StringBuilder builder = new StringBuilder();
        boolean inString = false;
        boolean inChar = false;
        for (int i = 0; i < text.length(); i++) {
            char current = text.charAt(i);
            char next = i + 1 < text.length() ? text.charAt(i + 1) : '\0';

            if (!inChar && current == '"' && !isEscaped(text, i)) {
                inString = !inString;
                builder.append(current);
                continue;
            }
            if (!inString && current == '\'' && !isEscaped(text, i)) {
                inChar = !inChar;
                builder.append(current);
                continue;
            }
            if (inString || inChar) {
                builder.append(current);
                continue;
            }

            if (current == '/' && next == '/') {
                i += 2;
                while (i < text.length() && text.charAt(i) != '\n') {
                    i++;
                }
                if (i < text.length()) {
                    builder.append('\n');
                }
                continue;
            }
            if (current == '/' && next == '*') {
                i += 2;
                while (i + 1 < text.length() && !(text.charAt(i) == '*' && text.charAt(i + 1) == '/')) {
                    i++;
                }
                i++;
                continue;
            }

            builder.append(current);
        }
        return builder.toString();
    }

    static String extractPackageName(String source) {
        Matcher matcher = PACKAGE_PATTERN.matcher(source);
        return matcher.find() ? matcher.group(1) : "";
    }

    static String extractClassName(String source) {
        Matcher matcher = CLASS_PATTERN.matcher(source);
        return matcher.find() ? matcher.group(1) : "";
    }

    static String extractClassBody(String source, String className) {
        int classIndex = source.indexOf("class " + className);
        if (classIndex < 0) {
            return "";
        }
        int openBrace = source.indexOf('{', classIndex);
        if (openBrace < 0) {
            return "";
        }
        int closeBrace = findMatchingBrace(source, openBrace);
        if (closeBrace < 0) {
            return "";
        }
        return source.substring(openBrace + 1, closeBrace);
    }

    static int findMatchingBrace(String text, int openBrace) {
        int depth = 0;
        boolean inString = false;
        boolean inChar = false;
        for (int i = openBrace; i < text.length(); i++) {
            char current = text.charAt(i);
            if (!inChar && current == '"' && !isEscaped(text, i)) {
                inString = !inString;
            } else if (!inString && current == '\'' && !isEscaped(text, i)) {
                inChar = !inChar;
            }
            if (inString || inChar) {
                continue;
            }
            if (current == '{') {
                depth++;
            } else if (current == '}') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    static boolean isSimpleType(String typeName) {
        if (typeName == null || typeName.isEmpty()) {
            return true;
        }
        String simple = simpleName(typeName);
        if (simple.endsWith("[]")) {
            return isSimpleType(simple.substring(0, simple.length() - 2));
        }
        return SIMPLE_TYPES.contains(simple);
    }

    static boolean isContainerType(String typeName) {
        return CONTAINER_TYPES.contains(simpleName(typeName));
    }

    static List<String> splitTopLevel(String input, char delimiter) {
        List<String> parts = new ArrayList<String>();
        if (input == null || input.trim().isEmpty()) {
            return parts;
        }
        int round = 0;
        int angle = 0;
        int square = 0;
        int brace = 0;
        boolean inString = false;
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            if (ch == '"' && !isEscaped(input, i)) {
                inString = !inString;
            }
            if (!inString) {
                if (ch == '(') {
                    round++;
                } else if (ch == ')') {
                    round--;
                } else if (ch == '<') {
                    angle++;
                } else if (ch == '>') {
                    angle--;
                } else if (ch == '[') {
                    square++;
                } else if (ch == ']') {
                    square--;
                } else if (ch == '{') {
                    brace++;
                } else if (ch == '}') {
                    brace--;
                } else if (ch == delimiter && round == 0 && angle == 0 && square == 0 && brace == 0) {
                    parts.add(current.toString().trim());
                    current.setLength(0);
                    continue;
                }
            }
            current.append(ch);
        }
        String tail = current.toString().trim();
        if (!tail.isEmpty()) {
            parts.add(tail);
        }
        return parts;
    }

    static String simpleName(String typeName) {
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

    static String normalizePath(String prefix, String suffix) {
        String left = prefix == null ? "" : prefix.trim();
        String right = suffix == null ? "" : suffix.trim();
        if (left.isEmpty() && right.isEmpty()) {
            return "/";
        }
        if (left.isEmpty()) {
            return normalizeSinglePath(right);
        }
        if (right.isEmpty()) {
            return normalizeSinglePath(left);
        }
        return normalizeSinglePath(left + "/" + right);
    }

    static String normalizeSinglePath(String path) {
        if (path == null || path.trim().isEmpty()) {
            return "/";
        }
        String normalized = path.trim().replaceAll("/+", "/");
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    static String extractAttributeValue(String attributes, String key) {
        if (attributes == null || attributes.isEmpty()) {
            return "";
        }
        Pattern pattern = Pattern.compile("\\b" + Pattern.quote(key) + "\\s*=\\s*(\\{[^}]*\\}|\"[^\"]*\"|[^,]+)");
        Matcher matcher = pattern.matcher(attributes);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }
        return "";
    }

    static String extractFirstQuotedValue(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        Matcher matcher = Pattern.compile("\"([^\"]*)\"").matcher(text);
        return matcher.find() ? matcher.group(1) : "";
    }

    static List<String> extractReferencedTypes(String typeDeclaration) {
        List<String> candidates = new ArrayList<String>();
        if (typeDeclaration == null || typeDeclaration.trim().isEmpty()) {
            return candidates;
        }
        Matcher matcher = Pattern.compile("[A-Z][A-Za-z0-9_]*").matcher(typeDeclaration);
        while (matcher.find()) {
            String token = matcher.group();
            if (isSimpleType(token) || isContainerType(token)) {
                continue;
            }
            if (!candidates.contains(token)) {
                candidates.add(token);
            }
        }
        return candidates;
    }

    static List<TopLevelMember> extractTopLevelMembers(String classBody) {
        List<TopLevelMember> members = new ArrayList<TopLevelMember>();
        StringBuilder current = new StringBuilder();
        int depth = 0;
        boolean inString = false;
        boolean inChar = false;

        for (int i = 0; i < classBody.length(); i++) {
            char ch = classBody.charAt(i);
            if (depth == 0) {
                current.append(ch);
            }

            if (!inChar && ch == '"' && !isEscaped(classBody, i)) {
                inString = !inString;
                continue;
            }
            if (!inString && ch == '\'' && !isEscaped(classBody, i)) {
                inChar = !inChar;
                continue;
            }
            if (inString || inChar) {
                continue;
            }

            if (ch == '{') {
                if (depth == 0) {
                    String declaration = trimTrailing(current.toString(), '{').trim();
                    if (!declaration.isEmpty()) {
                        members.add(new TopLevelMember(declaration, true));
                    }
                    current.setLength(0);
                }
                depth++;
            } else if (ch == '}') {
                if (depth > 0) {
                    depth--;
                }
            } else if (ch == ';' && depth == 0) {
                String declaration = current.toString().trim();
                if (!declaration.isEmpty()) {
                    members.add(new TopLevelMember(declaration, false));
                }
                current.setLength(0);
            }
        }
        return members;
    }

    private static String trimTrailing(String text, char trailingChar) {
        int end = text.length();
        while (end > 0 && Character.isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        if (end > 0 && text.charAt(end - 1) == trailingChar) {
            return text.substring(0, end - 1);
        }
        return text;
    }

    private static boolean isEscaped(String text, int index) {
        int slashCount = 0;
        for (int i = index - 1; i >= 0 && text.charAt(i) == '\\'; i--) {
            slashCount++;
        }
        return slashCount % 2 == 1;
    }
}
