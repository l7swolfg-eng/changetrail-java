package dev.changetrail.resolve;

class JavaSourceSanitizer {

    static String stripNonCode(String source) {
        StringBuilder result = new StringBuilder(source.length());

        // Each helper writes one character per input character to preserve offsets.
        while (result.length() < source.length()) {
            int start = result.length();
            char current = source.charAt(start);

            if (source.startsWith("//", start)) {
                maskLineComment(source, result);
            } else if (source.startsWith("/*", start)) {
                maskBlockComment(source, result);
            } else if (source.startsWith("\"\"\"", start)) {
                maskLiteral(source, result, "\"\"\"");
            } else if (current == '"' || current == '\'') {
                maskLiteral(source, result, String.valueOf(current));
            } else {
                result.append(current);
            }
        }

        return result.toString();
    }

    private static void maskLineComment(String source, StringBuilder result) {
        while (result.length() < source.length()) {
            char current = source.charAt(result.length());
            if (current == '\n' || current == '\r') {
                break;
            }
            result.append(' ');
        }
    }

    private static void maskBlockComment(String source, StringBuilder result) {
        int closing = source.indexOf("*/", result.length() + 2);
        int end = closing < 0 ? source.length() : closing + 2;

        while (result.length() < end) {
            result.append(mask(source.charAt(result.length())));
        }
    }

    private static void maskLiteral(String source, StringBuilder result, String delimiter) {
        String spaces = " ".repeat(delimiter.length());
        result.append(spaces);

        while (result.length() < source.length()) {
            int i = result.length();
            char current = source.charAt(i);

            if (current == '\\' && i + 1 < source.length()) {
                // An escaped quote is part of the literal, not its closing delimiter.
                result.append("  ");
            } else if (source.startsWith(delimiter, i)) {
                result.append(spaces);
                return;
            } else {
                result.append(mask(current));
            }
        }
    }

    private static char mask(char c) {
        return c == '\n' || c == '\r' ? c : ' ';
    }
}
