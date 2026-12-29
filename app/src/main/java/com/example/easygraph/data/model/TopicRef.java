package com.example.easygraph.data.model;

import com.example.easygraph.data.parser.JsonFields;

/** One widget of a dashboard: which topic of which device, and how it is shown. */
public class TopicRef {

    public enum Kind { BUTTON, LABEL, CHART }

    /**
     * FORECAST_* are drawn from the days of a forecast payload. VIEW is the ready-made card of
     * the topic (forecast table, TinyML card, traffic list, node status, table of fields).
     * Keep new ones at the end: Gson saves them by name.
     */
    public enum ChartType { LINE, BAR, GAUGE, FORECAST_TEMP, FORECAST_RAIN, VIEW }

    private static final int WHITE = 0xFFFFFFFF;
    private static final int DARK = 0xFF202124;
    private static final int LIGHT_GREY = 0xFFF1F3F4;
    private static final int KHAKI = 0xFF78866B;

    private int deviceId;
    private String topic;

    private Kind kind;              // null in widgets saved by the previous version
    private int backgroundColor;    // button and label
    private int textColor;          // button and label
    private ChartType chartType;    // chart
    private String field;           // chart of a JSON topic: the numeric field it reads, or null
    private double min;             // chart
    private double max = 100;       // chart
    private String buttonText;      // button
    private String message;         // button: what is published when pressed
    private boolean retain;         // button: the broker keeps the message (a sleeping node reads it)

    private float x;                // position and size in dp
    private float y;
    private float width;            // 0 = not placed yet
    private float height;

    public TopicRef(int deviceId, String topic, Kind kind) {
        this.deviceId = deviceId;
        this.topic = topic;
        this.kind = kind;
        boolean button = kind == Kind.BUTTON;
        this.backgroundColor = button ? KHAKI : LIGHT_GREY;
        this.textColor = button ? WHITE : DARK;
        this.chartType = ChartType.LINE;
    }

    public int getDeviceId() { return deviceId; }
    public String getTopic() { return topic; }
    public Kind getKind() { return kind == null ? Kind.LABEL : kind; }
    public int getBackgroundColor() { return backgroundColor == 0 ? LIGHT_GREY : backgroundColor; }
    public int getTextColor() { return textColor == 0 ? DARK : textColor; }
    /** Numeric JSON field the chart reads, or null (plain number, or a whole-payload chart). */
    public String getField() { return field == null || field.isEmpty() ? null : field; }

    /**
     * Key of the data this widget reads in the TopicMonitor: the topic, or "topic::field".
     * Widgets saved by the first JSON fix already have "::" inside the topic: kept as is.
     */
    public String dataKey() {
        String f = getField();
        return f == null || topic.contains(JsonFields.SEPARATOR)
                ? topic : JsonFields.fieldKey(topic, f);
    }

    public ChartType getChartType() { return chartType == null ? ChartType.LINE : chartType; }
    public double getMin() { return min; }
    public double getMax() { return max; }
    public String getButtonText() { return buttonText == null ? "" : buttonText; }
    public String getMessage() { return message == null ? "" : message; }
    public boolean isRetain() { return retain; }

    public float getX() { return x; }
    public float getY() { return y; }
    public float getWidth() { return width; }
    public float getHeight() { return height; }
    public boolean isPlaced() { return width > 0 && height > 0; }

    public void setBounds(float x, float y, float width, float height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public void setTopic(String topic) { this.topic = topic; }
    public void setField(String field) { this.field = field; }
    public void setBackgroundColor(int color) { this.backgroundColor = color; }
    public void setTextColor(int color) { this.textColor = color; }
    public void setChartType(ChartType chartType) { this.chartType = chartType; }
    public void setRange(double min, double max) {
        this.min = min;
        this.max = max;
    }
    public void setButtonText(String buttonText) { this.buttonText = buttonText; }
    public void setMessage(String message) { this.message = message; }
    public void setRetain(boolean retain) { this.retain = retain; }

    public boolean matches(int otherDeviceId, String otherTopic) {
        return deviceId == otherDeviceId
                && JsonFields.baseTopic(topic).equals(JsonFields.baseTopic(otherTopic));
    }
}
