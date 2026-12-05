package io.pitwall.fmtelemetry;

import java.lang.reflect.Array;
import java.util.Map;

final class Wire {
    static String json(Object value) {
        StringBuilder result = new StringBuilder();
        append(result, value);
        return result.toString();
    }

    private static void append(StringBuilder out, Object value) {
        if (value == null) {
            out.append("null");
        } else if (value instanceof String string) {
            out.append('"');
            for (int i = 0; i < string.length(); i++) {
                char c = string.charAt(i);
                if (c == '"' || c == '\\') out.append('\\').append(c);
                else if (c < 32) out.append(String.format("\\u%04x", (int) c));
                else out.append(c);
            }
            out.append('"');
        } else if (value instanceof Number number) {
            out.append(Double.isFinite(number.doubleValue()) ? number.toString() : "null");
        } else if (value instanceof Boolean) {
            out.append(value);
        } else if (value instanceof Map<?, ?> map) {
            out.append('{');
            boolean comma = false;
            for (var item : map.entrySet()) {
                if (comma) out.append(',');
                append(out, item.getKey());
                out.append(':');
                append(out, item.getValue());
                comma = true;
            }
            out.append('}');
        } else if (value instanceof Iterable<?> sequence) {
            out.append('[');
            boolean comma = false;
            for (Object item : sequence) {
                if (comma) out.append(',');
                append(out, item);
                comma = true;
            }
            out.append(']');
        } else if (value.getClass().isArray()) {
            out.append('[');
            for (int i = 0; i < Array.getLength(value); i++) {
                if (i > 0) out.append(',');
                append(out, Array.get(value, i));
            }
            out.append(']');
        } else {
            throw new IllegalArgumentException(value.getClass().getName());
        }
    }
}
