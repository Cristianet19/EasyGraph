package com.example.easygraph.ui.canvas;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.Map;

/**
 * Turns a JSON payload into readable "key: value" lines.
 * It does not know any device: it works with whatever keys arrive.
 */
final class JsonFormatter {

    private static final int MAX_ITEMS = 5; // per list, so a card does not grow forever
    private static final String INDENT = "    ";

    private JsonFormatter() {}

    /** Returns null if the text is not a JSON object or array. */
    static String format(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) {
            return null;
        }
        try {
            StringBuilder out = new StringBuilder();
            write(out, JsonParser.parseString(trimmed), "");
            return out.toString().trim();
        } catch (JsonParseException e) {
            return null; // malformed: the caller shows the raw text
        }
    }

    private static void write(StringBuilder out, JsonElement element, String indent) {
        if (element.isJsonObject()) {
            if (element.getAsJsonObject().size() == 0) {
                out.append(indent).append("(empty)\n");
            }
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                JsonElement value = entry.getValue();
                out.append(indent).append(entry.getKey()).append(':');
                if (value.isJsonObject() || value.isJsonArray()) {
                    out.append('\n');
                    write(out, value, indent + INDENT);
                } else {
                    out.append(' ').append(plain(value)).append('\n');
                }
            }
        } else if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            if (array.size() == 0) {
                out.append(indent).append("(empty)\n");
            }
            int shown = Math.min(array.size(), MAX_ITEMS);
            for (int i = 0; i < shown; i++) {
                JsonElement item = array.get(i);
                if (item.isJsonObject() || item.isJsonArray()) {
                    out.append(indent).append('#').append(i + 1).append('\n');
                    write(out, item, indent + INDENT);
                } else {
                    out.append(indent).append(plain(item)).append('\n');
                }
            }
            if (array.size() > shown) {
                out.append(indent).append("+ ").append(array.size() - shown).append(" more\n");
            }
        } else {
            out.append(indent).append(plain(element)).append('\n');
        }
    }

    private static String plain(JsonElement value) {
        return value.isJsonNull() ? "-" : value.getAsString();
    }
}
