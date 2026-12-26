package dev.changetrail.output;

import java.util.List;
import java.util.stream.Collectors;

final class JsonWriter {

    private JsonWriter() {
    }

    static String array(List<String> values) {
        return values.stream()
                .map(JsonWriter::quote)
                .collect(Collectors.joining(", ", "[", "]"));
    }

    static String quote(String value) {
        StringBuilder json = new StringBuilder("\"");

        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);

            switch (c) {
                case '"' -> json.append("\\\"");
                case '\\' -> json.append("\\\\");
                case '\b' -> json.append("\\b");
                case '\f' -> json.append("\\f");
                case '\n' -> json.append("\\n");
                case '\r' -> json.append("\\r");
                case '\t' -> json.append("\\t");
                default -> {
                    // JSON requires all other characters below U+0020 to be escaped.
                    if (c < 0x20) {
                        json.append(String.format("\\u%04x", (int) c));
                    } else {
                        json.append(c);
                    }
                }
            }
        }

        return json.append('"').toString();
    }
}
