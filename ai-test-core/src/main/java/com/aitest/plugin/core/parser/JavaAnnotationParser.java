package com.aitest.plugin.core.parser;

import java.util.ArrayList;
import java.util.List;

final class JavaAnnotationParser {

    private JavaAnnotationParser() {
    }

    static List<JavaAnnotation> parse(String text) {
        List<JavaAnnotation> annotations = new ArrayList<JavaAnnotation>();
        if (text == null || text.isEmpty()) {
            return annotations;
        }

        int index = 0;
        while (index < text.length()) {
            int atIndex = text.indexOf('@', index);
            if (atIndex < 0) {
                break;
            }

            int nameStart = atIndex + 1;
            int nameEnd = nameStart;
            while (nameEnd < text.length() && isAnnotationNameChar(text.charAt(nameEnd))) {
                nameEnd++;
            }
            if (nameEnd == nameStart) {
                index = atIndex + 1;
                continue;
            }

            String name = text.substring(nameStart, nameEnd);
            String attributes = "";
            int cursor = skipWhitespace(text, nameEnd);
            if (cursor < text.length() && text.charAt(cursor) == '(') {
                int end = findClosingParenthesis(text, cursor);
                if (end > cursor) {
                    attributes = text.substring(cursor + 1, end);
                    index = end + 1;
                } else {
                    index = cursor + 1;
                }
            } else {
                index = nameEnd;
            }

            annotations.add(new JavaAnnotation(JavaSourceUtils.simpleName(name), attributes));
        }
        return annotations;
    }

    static String stripAnnotations(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        StringBuilder builder = new StringBuilder();
        int index = 0;
        while (index < text.length()) {
            char current = text.charAt(index);
            if (current != '@') {
                builder.append(current);
                index++;
                continue;
            }

            int nameEnd = index + 1;
            while (nameEnd < text.length() && isAnnotationNameChar(text.charAt(nameEnd))) {
                nameEnd++;
            }
            int cursor = skipWhitespace(text, nameEnd);
            if (cursor < text.length() && text.charAt(cursor) == '(') {
                int end = findClosingParenthesis(text, cursor);
                index = end > cursor ? end + 1 : cursor + 1;
            } else {
                index = nameEnd;
            }
        }
        return builder.toString();
    }

    private static int skipWhitespace(String text, int index) {
        int cursor = index;
        while (cursor < text.length() && Character.isWhitespace(text.charAt(cursor))) {
            cursor++;
        }
        return cursor;
    }

    private static int findClosingParenthesis(String text, int openIndex) {
        int depth = 0;
        boolean inString = false;
        for (int i = openIndex; i < text.length(); i++) {
            char current = text.charAt(i);
            if (current == '"' && (i == 0 || text.charAt(i - 1) != '\\')) {
                inString = !inString;
            }
            if (inString) {
                continue;
            }
            if (current == '(') {
                depth++;
            } else if (current == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static boolean isAnnotationNameChar(char ch) {
        return Character.isLetterOrDigit(ch) || ch == '_' || ch == '.' || ch == '$';
    }
}
