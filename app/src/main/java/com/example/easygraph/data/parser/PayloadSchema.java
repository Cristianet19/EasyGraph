package com.example.easygraph.data.parser;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What a topic carries, detected from its last payload. The chart catalog uses it to
 * offer only the charts that can read that payload.
 *
 *   NUMBER       "7.2"
 *   METRICS      {"up":420,"heap":167428,"rssi":-76,"cic":0}      flat or nested numbers
 *   PROBABILITY  {"clase":"lluvia_proxima","prob":0.42}           a label and a probability
 *   FORECAST     {"days":[{"d":"2026-12-29","tx":17.3,"tn":8.1,"pop":0}, ...]}
 *   TEXT         online, or JSON without numbers, or a broken / partial JSON
 *   UNKNOWN      nothing received yet (a topic written by hand)
 */
public final class PayloadSchema {

    public enum Kind { UNKNOWN, NUMBER, METRICS, PROBABILITY, FORECAST, TEXT }

    private static final String[] PROBABILITY_KEYS = {"prob", "probabilidad", "probability"};

    public final Kind kind;
    /** Numeric JSON paths in payload order ("up", "heap"...). Empty unless METRICS or PROBABILITY. */
    public final List<String> fields;
    /** The probability path, or null. */
    public final String probabilityField;
    /** Current numeric values by path (and "" for a plain number). Used for default ranges. */
    public final Map<String, Double> sample;

    private PayloadSchema(Kind kind, List<String> fields, String probabilityField,
                          Map<String, Double> sample) {
        this.kind = kind;
        this.fields = Collections.unmodifiableList(fields);
        this.probabilityField = probabilityField;
        this.sample = Collections.unmodifiableMap(sample);
    }

    private static PayloadSchema of(Kind kind) {
        return new PayloadSchema(kind, new ArrayList<>(), null, new LinkedHashMap<>());
    }

    /** raw = full last payload of the topic (TopicMonitor.rawOf), or null. */
    public static PayloadSchema detect(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return of(Kind.UNKNOWN);
        }
        String text = raw.trim();
        if (!JsonFields.looksLikeJson(text)) {
            Double number = JsonFields.parseNumber(text);
            if (number == null) {
                return of(Kind.TEXT);
            }
            Map<String, Double> sample = new LinkedHashMap<>();
            sample.put("", number);
            return new PayloadSchema(Kind.NUMBER, new ArrayList<>(), null, sample);
        }
        if (ForecastSeries.parse(text) != null) {
            return of(Kind.FORECAST);
        }
        Map<String, Double> numbers = JsonFields.numericFields(text);
        if (numbers == null || numbers.isEmpty()) {
            return of(Kind.TEXT); // invalid, partial, or JSON without numbers
        }
        List<String> fields = new ArrayList<>(numbers.keySet());
        String probability = probabilityField(text, numbers);
        return new PayloadSchema(probability != null ? Kind.PROBABILITY : Kind.METRICS,
                fields, probability, numbers);
    }

    /** A top-level numeric "prob" next to a text field (the class label). */
    private static String probabilityField(String text, Map<String, Double> numbers) {
        try {
            JsonElement root = JsonParser.parseString(text);
            if (!root.isJsonObject()) {
                return null;
            }
            boolean hasLabel = false;
            for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject().entrySet()) {
                JsonElement value = entry.getValue();
                if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                        && JsonFields.parseNumber(value.getAsString()) == null) {
                    hasLabel = true;
                }
            }
            if (!hasLabel) {
                return null;
            }
            for (String key : numbers.keySet()) {
                for (String name : PROBABILITY_KEYS) {
                    if (key.toLowerCase(Locale.ROOT).equals(name)) {
                        return key;
                    }
                }
            }
        } catch (JsonParseException | IllegalStateException e) {
            // cannot happen: numericFields already parsed it
        }
        return null;
    }
}