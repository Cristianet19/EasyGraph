package com.example.easygraph.data.model;

import com.example.easygraph.data.parser.PayloadSchema;

import java.util.ArrayList;
import java.util.List;

/**
 * Which charts can draw which payloads. A chart appears in the "Chart type" list only if
 * the payload of the topic has what it reads: a number, a numeric field, a probability or
 * the days of a forecast. Add a row here to support a new payload / chart pair.
 */
public final class ChartCatalog {

    /** One entry of the "Chart type" list. */
    public static final class Option {
        public final String label;
        public final TopicRef.ChartType type;
        public final boolean needsField; // reads one numeric field of the JSON
        public final boolean usesRange;  // needs the range start / end

        Option(String label, TopicRef.ChartType type, boolean needsField, boolean usesRange) {
            this.label = label;
            this.type = type;
            this.needsField = needsField;
            this.usesRange = usesRange;
        }
    }

    private ChartCatalog() {}

    /** The compatible charts, best first. Empty: no chart can read this topic. */
    public static List<Option> optionsFor(PayloadSchema schema) {
        List<Option> options = new ArrayList<>();
        switch (schema.kind) {
            case NUMBER:
            case UNKNOWN: // nothing received yet: assume the plain numbers of node 1
                options.add(option(TopicRef.ChartType.LINE, false));
                options.add(option(TopicRef.ChartType.BAR, false));
                options.add(option(TopicRef.ChartType.GAUGE, false));
                break;
            case METRICS:
                options.add(view("Table: all fields"));
                if (!schema.fields.isEmpty()) { // fields are known after the first message
                    options.add(option(TopicRef.ChartType.LINE, true));
                    options.add(option(TopicRef.ChartType.BAR, true));
                    options.add(option(TopicRef.ChartType.GAUGE, true));
                }
                break;
            case PROBABILITY:
                options.add(view("TinyML card"));
                options.add(new Option("Gauge (probability)", TopicRef.ChartType.GAUGE, true, true));
                options.add(new Option("Line (history)", TopicRef.ChartType.LINE, true, true));
                break;
            case FORECAST:
                options.add(view("Forecast table"));
                options.add(optionOf(TopicRef.ChartType.FORECAST_TEMP));
                options.add(optionOf(TopicRef.ChartType.FORECAST_RAIN));
                break;
            case STATUS:
                options.add(view("Node status"));
                break;
            case MODE:
                options.add(view("Power mode"));
                break;
            case TRAFFIC:
                options.add(view("Traffic incidents"));
                break;
            default: // TEXT: broken JSON, JSON without numbers, text of another topic
                break;
        }
        return options;
    }

    /** The entry of a chart type, also for widgets saved before the schema was detected. */
    public static Option optionOf(TopicRef.ChartType type) {
        switch (type) {
            case FORECAST_TEMP:
                return new Option("Forecast: max / min", type, false, false);
            case FORECAST_RAIN:
                return new Option("Forecast: rain probability", type, false, false);
            case VIEW:
                return view("View");
            default:
                return option(type, false);
        }
    }

    /** The ready-made card of the topic: no field, no range. */
    private static Option view(String label) {
        return new Option(label, TopicRef.ChartType.VIEW, false, false);
    }

    /**
     * True when the topic has a ready-made card and nothing else makes sense for it, so the
     * widget is created directly. The mode is left out: cmd/modo is also a command, and the
     * user may want a button on it, so it keeps the question "button, label or chart".
     */
    public static boolean hasDirectView(PayloadSchema schema) {
        List<Option> options = optionsFor(schema);
        return schema.kind != PayloadSchema.Kind.MODE
                && !options.isEmpty() && options.get(0).type == TopicRef.ChartType.VIEW;
    }

    /** Name and unit of a field of node 2 for the table; unknown fields keep their own name. */
    public static String describe(String field) {
        switch (field) {
            case "t":    return "Temperature (\u00B0C)";
            case "h":    return "Humidity (%)";
            case "p":    return "Pressure (hPa)";
            case "up":   return "Uptime (s)";
            case "heap": return "Free heap (bytes)";
            case "rssi": return "WiFi signal (dBm)";
            case "prob": return "Probability";
            default:     return field;
        }
    }

    private static Option option(TopicRef.ChartType type, boolean needsField) {
        switch (type) {
            case BAR:
                return new Option("Bars (history)", type, needsField, true);
            case GAUGE:
                return new Option("Gauge (last value)", type, needsField, true);
            default:
                return new Option("Line (history)", type, needsField, true);
        }
    }

    /** Fields the user can pick for a chart that reads one field. Empty when it is not needed. */
    public static List<String> fieldChoices(PayloadSchema schema) {
        List<String> choices = new ArrayList<>();
        if (schema.kind == PayloadSchema.Kind.PROBABILITY) {
            choices.add(schema.probabilityField);
        } else if (schema.kind == PayloadSchema.Kind.METRICS) {
            choices.addAll(schema.fields);
        }
        return choices;
    }

    /** Range that fits the current value: 0.42 -> 0..1, 76 -> 0..100, -76 -> -200..0. */
    public static double[] defaultRange(PayloadSchema schema, String field) {
        Double value = schema.sample.get(field == null ? "" : field);
        if (field != null && field.equals(schema.probabilityField)) {
            return new double[]{0, value != null && value > 1 ? 100 : 1};
        }
        if (value == null) {
            return new double[]{0, 100};
        }
        if (value >= 0 && value <= 1) {
            return new double[]{0, 1};
        }
        if (value >= 0 && value <= 100) {
            return new double[]{0, 100};
        }
        double nice = niceMax(Math.abs(value));
        return value < 0 ? new double[]{-nice, 0} : new double[]{0, nice};
    }

    /** Smallest 1, 2, 5 or 10 times a power of ten that is at least 1.5 x the value. */
    static double niceMax(double value) {
        double target = value * 1.5;
        double magnitude = Math.pow(10, Math.floor(Math.log10(target)));
        for (double step : new double[]{1, 2, 5, 10}) {
            if (step * magnitude >= target) {
                return step * magnitude;
            }
        }
        return 10 * magnitude;
    }
}
