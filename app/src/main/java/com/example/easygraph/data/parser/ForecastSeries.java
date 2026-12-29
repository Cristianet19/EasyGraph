package com.example.easygraph.data.parser;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Per-day series of a forecast payload such as
 * {"days":[{"d":"2026-12-29","tx":17.3,"tn":8.1,"pop":0,"wc":2}, ...]}.
 * Also accepts the keys of the spec ("dias", "f", "tmax", "tmin", "pp") and a bare array.
 * Values missing in a day are NaN.
 */
public final class ForecastSeries {

    private static final String[] ARRAY_KEYS = {"days", "dias"};
    private static final Pattern DATE = Pattern.compile("^\\d{4}-(\\d{2})-(\\d{2}).*");

    public final List<String> labels = new ArrayList<>();
    public final List<Double> max = new ArrayList<>();  // tx / tmax
    public final List<Double> min = new ArrayList<>();  // tn / tmin
    public final List<Double> rain = new ArrayList<>(); // pop / pp, in %

    private ForecastSeries() {}

    /** Null if the text is not a forecast (not JSON, no day array, or days without data). */
    public static ForecastSeries parse(String raw) {
        if (!JsonFields.looksLikeJson(raw)) {
            return null;
        }
        try {
            JsonElement root = JsonParser.parseString(raw.trim());
            JsonArray array = null;
            if (root.isJsonArray()) {
                array = root.getAsJsonArray();
            } else if (root.isJsonObject()) {
                for (String key : ARRAY_KEYS) {
                    JsonElement candidate = root.getAsJsonObject().get(key);
                    if (candidate != null && candidate.isJsonArray()) {
                        array = candidate.getAsJsonArray();
                        break;
                    }
                }
            }
            if (array == null) {
                return null;
            }
            ForecastSeries series = new ForecastSeries();
            int index = 0;
            for (JsonElement item : array) {
                index++;
                if (!item.isJsonObject()) {
                    continue;
                }
                JsonObject day = item.getAsJsonObject();
                Double tx = number(day, "tx", "tmax");
                Double tn = number(day, "tn", "tmin");
                Double pop = number(day, "pop", "pp");
                if (tx == null && tn == null && pop == null) {
                    continue; // not a forecast day
                }
                series.labels.add(label(day, index));
                series.max.add(tx == null ? Double.NaN : tx);
                series.min.add(tn == null ? Double.NaN : tn);
                series.rain.add(pop == null ? Double.NaN : pop);
            }
            return series.labels.isEmpty() ? null : series;
        } catch (JsonParseException | IllegalStateException e) {
            return null;
        }
    }

    private static Double number(JsonObject day, String... keys) {
        for (String key : keys) {
            JsonElement value = day.get(key);
            if (value != null && value.isJsonPrimitive()) {
                Double number = JsonFields.parseNumber(value.getAsString());
                if (number != null) {
                    return number;
                }
            }
        }
        return null;
    }

    /** "2026-12-29" -> "29/12"; other texts are kept; no date -> the day number. */
    private static String label(JsonObject day, int index) {
        for (String key : new String[]{"d", "f"}) {
            JsonElement value = day.get(key);
            if (value != null && value.isJsonPrimitive()) {
                String text = value.getAsString();
                Matcher date = DATE.matcher(text);
                return date.matches() ? date.group(2) + "/" + date.group(1) : text;
            }
        }
        return String.valueOf(index);
    }
}
