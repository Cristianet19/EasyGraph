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
                options.add(option(TopicRef.ChartType.LINE, true));
                options.add(option(TopicRef.ChartType.BAR, true));
                options.add(option(TopicRef.ChartType.GAUGE, true));
                break;
            case PROBABILITY:
                options.add(new Option("Gauge (probability)", TopicRef.ChartType.GAUGE, true, true));
                options.add(new Option("Line (history)", TopicRef.ChartType.LINE, true, true));
                break;
            case FORECAST:
                options.add(optionOf(TopicRef.ChartType.FORECAST_TEMP));
                options.add(optionOf(TopicRef.ChartType.FORECAST_RAIN));
                break;
            default: // TEXT: online / offline, broken JSON, JSON without numbers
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
            default:
                return option(type, false);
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
        if (value == null) {
            return new double[]{0, 100};
        }
        if (field != null && field.equals(schema.probabilityField)) {
            return new double[]{0, value <= 1 ? 1 : 100};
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
