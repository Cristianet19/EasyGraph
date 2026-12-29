package com.example.easygraph.data.parser;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Turns a JSON payload into its numeric values, so a dashboard widget can use a single
 * field of a message. A field is addressed as "topic::path", for example
 * "meteoroad/esp32/telemetria::t" or "meteoroad/esp32/pronostico::dias.0.tmax".
 * It does not know any device: it works with whatever keys arrive.
 */
public final class JsonFields {

    /** Separates the MQTT topic from the JSON path. It is not valid in a wildcard filter. */
    public static final String SEPARATOR = "::";

    private static final int MAX_FIELDS = 40;  // per message
    private static final int MAX_DEPTH = 4;

    private JsonFields() {}

    /** True if the text starts like a JSON object or array (it may still be malformed). */
    public static boolean looksLikeJson(String text) {
        if (text == null) {
            return false;
        }
        String trimmed = text.trim();
        return trimmed.startsWith("{") || trimmed.startsWith("[");
    }

    /**
     * Numeric leaves of a JSON object or array, in order, by dotted path.
     * Numbers, numeric strings ("22.4") and booleans (1 / 0) count.
     * Returns null when the text is not valid JSON (partial or truncated payloads);
     * an empty map means valid JSON without numbers.
     */
    public static Map<String, Double> numericFields(String text) {
        if (!looksLikeJson(text)) {
            return null;
        }
        try {
            JsonElement root = JsonParser.parseString(text.trim());
            Map<String, Double> fields = new LinkedHashMap<>();
            walk(root, "", 0, fields);
            return fields;
        } catch (JsonParseException | IllegalStateException e) {
            return null;
        }
    }

    private static void walk(JsonElement element, String path, int depth,
                             Map<String, Double> out) {
        if (out.size() >= MAX_FIELDS || depth > MAX_DEPTH) {
            return;
        }
        if (element.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                walk(entry.getValue(), join(path, entry.getKey()), depth + 1, out);
            }
        } else if (element.isJsonArray()) {
            int index = 0;
            for (JsonElement item : element.getAsJsonArray()) {
                walk(item, join(path, String.valueOf(index++)), depth + 1, out);
            }
        } else if (element.isJsonPrimitive() && !path.isEmpty()) {
            Double number = toNumber(element.getAsJsonPrimitive());
            if (number != null) {
                out.put(path, number);
            }
        }
    }

    private static Double toNumber(JsonPrimitive primitive) {
        if (primitive.isNumber()) {
            return finite(primitive.getAsDouble());
        }
        if (primitive.isBoolean()) {
            return primitive.getAsBoolean() ? 1.0 : 0.0;
        }
        if (primitive.isString()) {
            return parseNumber(primitive.getAsString());
        }
        return null;
    }

    /** The number written in the text, or null. Same rule as the old plain-number nodes. */
    public static Double parseNumber(String text) {
        if (text == null) {
            return null;
        }
        try {
            return finite(Double.parseDouble(text.trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Double finite(double value) {
        return Double.isNaN(value) || Double.isInfinite(value) ? null : value;
    }

    private static String join(String path, String key) {
        return path.isEmpty() ? key : path + "." + key;
    }

    // ---- "topic::path" keys ----

    public static String fieldKey(String topic, String path) {
        return topic + SEPARATOR + path;
    }

    public static boolean isFieldKey(String key) {
        return key != null && key.contains(SEPARATOR);
    }

    /** The MQTT topic of a key: "a/b::t" -> "a/b", and "a/b" -> "a/b". */
    public static String baseTopic(String key) {
        int at = key == null ? -1 : key.indexOf(SEPARATOR);
        return at < 0 ? key : key.substring(0, at);
    }

    /** The JSON path of a key, or null if it has none. */
    public static String fieldOf(String key) {
        int at = key == null ? -1 : key.indexOf(SEPARATOR);
        return at < 0 ? null : key.substring(at + SEPARATOR.length());
    }

    /** 22.0 -> "22", 22.456 -> "22.46". */
    public static String formatNumber(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e9) {
            return String.valueOf((long) value);
        }
        String text = String.format(Locale.US, "%.2f", value);
        return text.replaceAll("0+$", "").replaceAll("\\.$", "");
    }
}
