package com.example.easygraph.data.parser;


import com.example.easygraph.data.model.DeviceStatus;
import com.example.easygraph.data.model.ForecastDay;
import com.example.easygraph.data.model.MlPrediction;
import com.example.easygraph.data.model.SensorReading;
import com.example.easygraph.data.model.TrafficAlert;
import com.example.easygraph.data.model.TrafficSummary;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parser for the MeteoRoad node (node 2).
 *
 * Every JSON key name is assumed here and ONLY here (spec section 3.3).
 * If the real payloads differ, change the keys in this file and nowhere else.
 *
 * Topics (relative to the prefix "meteoroad/"):
 *   esp32/telemetria     {"t":22.4,"h":55.1,"p":1013.2,"ts":1731800000}  (ts in seconds)
 *   esp32/estado         online | offline
 *   esp32/pronostico     {"dias":[{"f":"2026-11-17","tmax":18,"tmin":9,"pp":70,"cod":61}]}
 *   esp32/ml/prediccion  {"clase":"lluvia_proxima","prob":0.82}
 *   trafico/alertas      {"nivel":2,"tipo":"accidente","via":"...","texto":"..."}
 *   trafico/resumen      {"accidente":2,"obras":1}   (or wrapped in "por_tipo")
 *   cmd/modo             normal | ahorro   (our own retained command, read back to know the mode)
 */
public class MeteoRoadParser implements MessageParser {

    public static final String PREFIX = "meteoroad/";

    // Name of every topic relative to the device prefix. Dashboard views and this parser
    // share them, so a topic is renamed in one place only.
    public static final String VAR_TELEMETRY = "esp32/telemetria";
    public static final String VAR_STATUS = "esp32/estado";
    public static final String VAR_HEARTBEAT = "esp32/heartbeat";
    public static final String VAR_FORECAST = "esp32/pronostico";
    public static final String VAR_ML = "esp32/ml/prediccion";
    public static final String VAR_ALERTS = "trafico/alertas";
    public static final String VAR_SUMMARY = "trafico/resumen";
    public static final String VAR_MODE = "cmd/modo";

    private static final String[] KNOWN = {VAR_TELEMETRY, VAR_STATUS, VAR_HEARTBEAT,
            VAR_FORECAST, VAR_ML, VAR_ALERTS, VAR_SUMMARY, VAR_MODE};

    public static final String TOPIC_TELEMETRY = PREFIX + VAR_TELEMETRY;
    public static final String TOPIC_STATUS = PREFIX + VAR_STATUS;
    public static final String TOPIC_FORECAST = PREFIX + VAR_FORECAST;
    public static final String TOPIC_ML = PREFIX + VAR_ML;
    public static final String TOPIC_ALERTS = PREFIX + VAR_ALERTS;
    public static final String TOPIC_SUMMARY = PREFIX + VAR_SUMMARY;
    public static final String TOPIC_CMD_MODE = PREFIX + VAR_MODE;

    /**
     * Which known topic this is, whatever the prefix of the device ("meteoroad/esp32/estado"
     * -> VAR_STATUS), or null for any other topic.
     */
    public static String variableOf(String topic) {
        if (topic == null) {
            return null;
        }
        for (String variable : KNOWN) {
            if (topic.equals(variable) || topic.endsWith("/" + variable)) {
                return variable;
            }
        }
        return null;
    }

    private final int nodeId;
    private final String topicPrefix;

    public MeteoRoadParser(int nodeId, String topicPrefix) {
        this.nodeId = nodeId;
        this.topicPrefix = topicPrefix;
    }

    @Override
    public List<NodeEvent> parse(String topic, byte[] payload) {
        List<NodeEvent> events = new ArrayList<>();
        if (topic == null || !topic.startsWith(topicPrefix)) {
            return events;
        }

        String variable = topic.substring(topicPrefix.length());
        String text = new String(payload, StandardCharsets.UTF_8).trim();
        long now = System.currentTimeMillis();

        try {
            switch (variable) {
                case VAR_TELEMETRY:
                    parseTelemetry(events, text, now);
                    break;
                case VAR_STATUS:
                    events.add(new NodeEvent.Status(
                            new DeviceStatus(text.equalsIgnoreCase("online"), now)));
                    break;
                case VAR_FORECAST:
                    parseForecast(events, text);
                    break;
                case VAR_ML:
                    parseMl(events, text);
                    break;
                case VAR_ALERTS:
                    parseAlert(events, text);
                    break;
                case VAR_SUMMARY:
                    parseSummary(events, text);
                    break;
                case VAR_MODE:
                    events.add(new NodeEvent.PowerMode(text.equalsIgnoreCase("ahorro")));
                    break;
                default:
                    // other cmd/* topics and unknown topics are ignored
                    break;
            }
        } catch (JSONException e) {
            // Malformed payload: ignore it instead of crashing the app
        }
        return events;
    }

    // ---- telemetry: one JSON -> up to three readings ----

    private void parseTelemetry(List<NodeEvent> events, String text, long now)
            throws JSONException {
        JSONObject j = new JSONObject(text);
        long ts = j.has("ts") ? j.getLong("ts") * 1000L : now;
        addReading(events, j, "t", "temperatura", "°C", ts);
        addReading(events, j, "h", "humedad", "%", ts);
        addReading(events, j, "p", "presion", "hPa", ts);
    }

    /** Missing or non numeric keys are skipped, the other ones still go through. */
    private void addReading(List<NodeEvent> events, JSONObject j, String key,
                            String variable, String unit, long ts) {
        double value = j.optDouble(key, Double.NaN);
        if (!Double.isNaN(value)) {
            events.add(new NodeEvent.Reading(
                    new SensorReading(nodeId, variable, value, unit, ts)));
        }
    }

    // ---- forecast: 7 days ----

    private void parseForecast(List<NodeEvent> events, String text) throws JSONException {
        JSONArray array;
        if (text.startsWith("[")) {
            array = new JSONArray(text);            // tolerate a bare array
        } else {
            JSONObject root = new JSONObject(text);
            array = root.optJSONArray("days");      // real key of the node
            if (array == null) {
                array = root.optJSONArray("dias");  // key assumed in the spec
            }
        }
        if (array == null) {
            return;
        }
        List<ForecastDay> days = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject o = array.optJSONObject(i);
            if (o == null) {
                continue;
            }
            days.add(new ForecastDay(
                    o.optString("d", o.optString("f", "")),
                    o.has("tx") ? o.optDouble("tx", Double.NaN) : o.optDouble("tmax", Double.NaN),
                    o.has("tn") ? o.optDouble("tn", Double.NaN) : o.optDouble("tmin", Double.NaN),
                    o.has("pop") ? o.optInt("pop", 0) : o.optInt("pp", 0),
                    o.has("wc") ? o.optInt("wc", -1) : o.optInt("cod", -1)));
        }
        if (!days.isEmpty()) {
            events.add(new NodeEvent.Forecast(days));
        }
    }

    // ---- ML prediction ----

    private void parseMl(List<NodeEvent> events, String text) throws JSONException {
        JSONObject j = new JSONObject(text);
        String label = j.optString("clase", "");
        if (label.isEmpty()) {
            return;
        }
        events.add(new NodeEvent.Ml(new MlPrediction(label, j.optDouble("prob", 0.0))));
    }

    // ---- traffic ----

    private void parseAlert(List<NodeEvent> events, String text) throws JSONException {
        JSONObject j = new JSONObject(text);
        events.add(new NodeEvent.Alert(new TrafficAlert(
                j.optInt("nivel", 0),
                j.optString("tipo", ""),
                j.optString("via", ""),
                j.optString("texto", ""))));
    }

    private void parseSummary(List<NodeEvent> events, String text) throws JSONException {
        JSONObject root = new JSONObject(text);
        JSONObject source = root.optJSONObject("por_tipo");
        if (source == null) {
            source = root;
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        Iterator<String> keys = source.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (key.equals("total") || key.equals("radio_km") || key.equals("n")) {
                continue; // metadata, not an incident type
            }
            Object value = source.opt(key);
            if (value instanceof Number) {
                counts.put(key, ((Number) value).intValue());
            }
        }
        events.add(new NodeEvent.Summary(new TrafficSummary(counts)));
    }
}