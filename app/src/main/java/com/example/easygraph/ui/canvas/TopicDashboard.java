package com.example.easygraph.ui.canvas;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.widget.TextViewCompat;

import com.example.easygraph.R;
import com.example.easygraph.data.local.DashboardRepository;
import com.example.easygraph.data.local.DeviceRepository;
import com.example.easygraph.data.local.ReadingStore;
import com.example.easygraph.data.model.ChartCatalog;
import com.example.easygraph.data.model.NodeConfig;
import com.example.easygraph.data.parser.ForecastSeries;
import com.example.easygraph.data.parser.MeteoRoadParser;
import com.example.easygraph.ui.widgets.DashboardWidget;
import com.example.easygraph.ui.widgets.ForecastWidget;
import com.example.easygraph.ui.widgets.MlPredictionWidget;
import com.example.easygraph.ui.widgets.StatusWidget;
import com.example.easygraph.ui.widgets.TrafficAlertsWidget;
import com.example.easygraph.data.parser.PayloadSchema;
import com.example.easygraph.data.model.TopicRef;
import com.example.easygraph.data.network.TopicMonitor;
import com.example.easygraph.data.parser.JsonFields;
import com.github.mikephil.charting.charts.BarChart;
import com.github.mikephil.charting.charts.BarLineChartBase;
import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.components.YAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Content of a dashboard tab, with two modes:
 * edit mode shows the buttons to add and remove widgets, view mode only the widgets.
 */
public class TopicDashboard {

    private static final int TEXT = Color.parseColor("#202124");
    private static final int GREY = Color.parseColor("#5F6368");
    private static final int EDIT_COLOR = Color.parseColor("#78866B"); // khaki green
    private static final int VIEW_COLOR = Color.parseColor("#E8710A"); // orange
    private static final long STALE_AFTER_MS = 90_000; // older values show their age

    private final Activity activity;
    private final DashboardRepository dashboards;
    private final DeviceRepository devices;
    private final TopicMonitor monitor;
    private final FrameLayout cards;
    private final TextView emptyText;
    private final TextView modeButton;
    private final View addButton;

    private String name; // dashboard on screen, null = none
    private boolean editing;
    private final List<Runnable> cardUpdates = new ArrayList<>();

    // topic picker, only while it is open
    private AlertDialog picker;
    private LinearLayout pickerList;
    private String pickerContent = "";
    private final List<Runnable> pickerUpdates = new ArrayList<>();

    public TopicDashboard(Activity activity, DashboardRepository dashboards,
                          DeviceRepository devices) {
        this.activity = activity;
        this.dashboards = dashboards;
        this.devices = devices;
        monitor = new TopicMonitor(activity);
        cards = activity.findViewById(R.id.listCards);
        emptyText = activity.findViewById(R.id.tvEmpty);
        addButton = activity.findViewById(R.id.btnAddTopic);
        addButton.setOnClickListener(v -> showPicker());
        modeButton = activity.findViewById(R.id.btnMode);
        modeButton.setOnClickListener(v -> {
            editing = !editing;
            show(name);
        });
    }

    /** Connects to the devices. Call again when they change. */
    public void start() {
        List<NodeConfig> withPasswords = new ArrayList<>();
        for (NodeConfig device : devices.loadAll()) {
            NodeConfig complete = devices.find(device.getId());
            if (complete != null) { // null if the device was deleted meanwhile
                withPasswords.add(complete);
            }
        }
        monitor.start(withPasswords, this::refresh);
    }

    public void stop() {
        monitor.stop();
    }

    /** Draws the cards of that dashboard. */
    public void show(String dashboardName) {
        // another dashboard: view mode, except an empty one, which is there to be filled
        if (dashboardName != null && !dashboardName.equals(name)) {
            editing = dashboards.loadTopics(dashboardName).isEmpty();
        }
        name = dashboardName;
        cards.removeAllViews();
        cardUpdates.clear();
        if (name == null) {
            return;
        }
        List<TopicRef> topics = dashboards.loadTopics(name);
        placeNewWidgets(topics);
        for (int i = 0; i < topics.size(); i++) {
            addCard(topics, i);
        }
        emptyText.setText(editing ? R.string.empty_dashboard_edit : R.string.empty_dashboard);
        emptyText.setVisibility(topics.isEmpty() ? View.VISIBLE : View.GONE);
        showMode();
        refresh();
    }

    private void showMode() {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(editing ? EDIT_COLOR : VIEW_COLOR);
        shape.setCornerRadius(dp(20));
        modeButton.setBackground(shape);
        modeButton.setText(editing ? R.string.mode_edit : R.string.mode_view);
        addButton.setVisibility(editing ? View.VISIBLE : View.GONE);
    }

    /** Widgets without position (new or saved before) go below the others. */
    private void placeNewWidgets(List<TopicRef> topics) {
        float bottom = 0;
        for (TopicRef ref : topics) {
            if (ref.isPlaced()) {
                bottom = Math.max(bottom, ref.getY() + ref.getHeight() + 12);
            }
        }
        // screen width minus the side paddings of the canvas
        float width = activity.getResources().getConfiguration().screenWidthDp - 32;
        boolean changed = false;
        for (TopicRef ref : topics) {
            if (ref.isPlaced()) {
                continue;
            }
            float height = ref.getKind() == TopicRef.Kind.CHART ? 270
                    : ref.getKind() == TopicRef.Kind.BUTTON ? 150 : 140;
            ref.setBounds(0, bottom, width, height);
            bottom += height + 12;
            changed = true;
        }
        if (changed) {
            dashboards.saveTopics(name, topics);
        }
    }

    private void addCard(List<TopicRef> topics, int index) {
        TopicRef ref = topics.get(index);
        String dashboard = name;
        monitor.watch(ref.getDeviceId(), ref.getTopic());
        boolean isLabel = ref.getKind() == TopicRef.Kind.LABEL;
        int background = isLabel ? ref.getBackgroundColor() : Color.WHITE;
        int titleColor = isLabel ? ref.getTextColor() : TEXT;
        int detailColor = isLabel ? ref.getTextColor() : GREY;

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(4), dp(4), dp(16));
        WidgetFrame frame = new WidgetFrame(activity, card, ref, editing,
                () -> dashboards.saveTopics(dashboard, topics));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(background);
        shape.setCornerRadius(dp(12));
        shape.setStroke(dp(1), Color.parseColor("#DADCE0"));
        card.setBackground(shape);

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(44)); // same card height in both modes
        TextView title = text(ref.getField() == null ? ref.getTopic()
                : ref.getTopic() + " \u00B7 " + ref.getField(), 16, titleColor);
        title.setSingleLine(true); // a narrow card must not lose its content to the title
        title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        header.addView(title, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        if (editing) {
            TextView settings = text("\u2699", 20, detailColor);
            settings.setGravity(Gravity.CENTER);
            settings.setContentDescription(activity.getString(R.string.edit));
            settings.setOnClickListener(v -> editWidget(index));
            header.addView(settings, new LinearLayout.LayoutParams(dp(36), dp(44)));
            frame.keepTappable(settings);
            TextView remove = text("\u00D7", 22, detailColor);
            remove.setGravity(Gravity.CENTER);
            remove.setContentDescription(activity.getString(R.string.delete));
            remove.setOnClickListener(v -> removeWidget(index));
            header.addView(remove, new LinearLayout.LayoutParams(dp(36), dp(44)));
            frame.keepTappable(remove);
        }
        card.addView(header);
        card.addView(text(deviceName(ref.getDeviceId()), 13, detailColor));

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(8), dp(12), 0);
        // the content takes all the height left, so it grows with the card
        card.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        switch (ref.getKind()) {
            case BUTTON:
                addButtonContent(content, ref);
                break;
            case CHART:
                addChartContent(content, ref);
                break;
            default:
                addLabelContent(content, ref);
                break;
        }

        // never wider than this screen (the saved size is not changed)
        int available = dp(activity.getResources().getConfiguration().screenWidthDp - 32);
        int width = Math.min(dp(Math.round(ref.getWidth())), available);
        FrameLayout.LayoutParams params =
                new FrameLayout.LayoutParams(width, dp(Math.round(ref.getHeight())));
        params.leftMargin = Math.max(0, Math.min(dp(Math.round(ref.getX())), available - width));
        params.topMargin = dp(Math.round(ref.getY()));
        cards.addView(frame, params);
    }

    private void addLabelContent(LinearLayout content, TopicRef ref) {
        TextView value = text("", 28, ref.getTextColor());
        // the text grows and shrinks with the card
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                value, 10, 72, 1, TypedValue.COMPLEX_UNIT_SP);
        content.addView(value, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        cardUpdates.add(() -> value.setText(labelText(ref)));
    }

    /**
     * What a label shows: the last value (JSON topics in readable lines), the age of the
     * value when it is old, or why there is nothing yet (connecting, error, waiting).
     */
    private String labelText(TopicRef ref) {
        int deviceId = ref.getDeviceId();
        String topic = ref.getTopic();
        String shown = monitor.valueOf(deviceId, topic);
        if (shown == null) {
            return monitor.statusOf(deviceId);
        }
        if (!JsonFields.isFieldKey(topic)) {
            String pretty = JsonFormatter.format(monitor.rawOf(deviceId, topic));
            if (pretty != null && !pretty.isEmpty()) {
                shown = pretty; // the whole JSON of the topic, one "key: value" per line
            }
        }
        long age = monitor.ageMsOf(deviceId, topic);
        if (age > STALE_AFTER_MS) {
            shown += "\n(" + (age / 60000) + " min)";
        }
        return shown;
    }

    private void addButtonContent(LinearLayout content, TopicRef ref) {
        TextView button = text(ref.getButtonText(), 18, ref.getTextColor());
        button.setGravity(Gravity.CENTER);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(ref.getBackgroundColor());
        shape.setCornerRadius(dp(28));
        shape.setStroke(dp(1), Color.parseColor("#DADCE0"));
        button.setBackground(shape);
        button.setOnClickListener(v -> {
            // in edit mode nothing is sent, to avoid commands by accident
            int result;
            if (editing) {
                result = R.string.only_view_mode;
            } else if (monitor.publish(ref.getDeviceId(), ref.getTopic(), ref.getMessage())) {
                result = R.string.sent;
            } else {
                result = R.string.not_connected;
            }
            Toast.makeText(activity, result, Toast.LENGTH_SHORT).show();
        });
        content.addView(button, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
    }

    private void addChartContent(LinearLayout content, TopicRef ref) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT);
        TopicRef.ChartType type = ref.getChartType();
        if (type == TopicRef.ChartType.VIEW) {
            addViewContent(content, ref, size);
            return;
        }
        if (type == TopicRef.ChartType.FORECAST_TEMP || type == TopicRef.ChartType.FORECAST_RAIN) {
            addForecastContent(content, ref, size);
            return;
        }

        String key = ref.dataKey(); // the topic, or "topic::field" of a JSON payload
        if (type == TopicRef.ChartType.GAUGE) {
            GaugeView gauge = new GaugeView(activity, ref.getMin(), ref.getMax());
            content.addView(gauge, size);
            cardUpdates.add(() -> {
                List<Double> history = monitor.historyOf(ref.getDeviceId(), key);
                gauge.setValue(history.isEmpty() ? null : history.get(history.size() - 1));
            });
            return;
        }

        boolean bars = type == TopicRef.ChartType.BAR;
        BarLineChartBase<?> chart = bars ? new BarChart(activity) : new LineChart(activity);
        chart.setNoDataText(noDataText(ref));
        chart.getDescription().setEnabled(false);
        chart.getLegend().setEnabled(false);
        chart.getXAxis().setEnabled(false);
        chart.getAxisRight().setEnabled(false);
        chart.setTouchEnabled(false); // so that the dashboard can still be scrolled
        YAxis axis = chart.getAxisLeft();
        axis.setAxisMinimum((float) ref.getMin());
        axis.setAxisMaximum((float) ref.getMax());
        content.addView(chart, size);

        List<Double> drawn = new ArrayList<>();
        String[] shownText = {null};
        cardUpdates.add(() -> {
            updateNoDataText(chart, ref, shownText);
            List<Double> history = monitor.historyOf(ref.getDeviceId(), key);
            if (history.equals(drawn)) {
                return; // nothing new
            }
            drawn.clear();
            drawn.addAll(history);
            if (chart instanceof BarChart) {
                drawBars((BarChart) chart, history);
            } else {
                drawLine((LineChart) chart, history);
            }
        });
    }

    /** Max / min lines or rain bars, one point per day of the forecast payload. */
    /**
     * The ready-made card of a topic of node 2. Forecast, TinyML, traffic and status reuse the
     * widgets of the main dashboard (they read the ReadingStore, which TopicMonitor fills);
     * the JSON of numbers (telemetry, heartbeat) is a table of its fields.
     */
    private void addViewContent(LinearLayout content, TopicRef ref,
                                LinearLayout.LayoutParams size) {
        int deviceId = ref.getDeviceId();
        String topic = ref.getTopic();
        String variable = MeteoRoadParser.variableOf(topic);
        // topics of the same card: the prefix is what precedes the known name
        String prefix = variable == null ? "" : topic.substring(0, topic.length() - variable.length());
        DashboardWidget widget;
        List<String> topics = new ArrayList<>(); // payloads that feed this card
        topics.add(topic);
        if (variable == null) {
            addMetricsContent(content, ref, size);
            return;
        }
        switch (variable) {
            case MeteoRoadParser.VAR_FORECAST:
                widget = new ForecastWidget(activity);
                break;
            case MeteoRoadParser.VAR_ML:
                widget = new MlPredictionWidget(activity);
                break;
            case MeteoRoadParser.VAR_ALERTS:
            case MeteoRoadParser.VAR_SUMMARY:
            case MeteoRoadParser.VAR_LIST:
                // one card: the incidents and the count by type
                for (String traffic : new String[]{MeteoRoadParser.VAR_ALERTS,
                        MeteoRoadParser.VAR_SUMMARY, MeteoRoadParser.VAR_LIST}) {
                    monitor.watch(deviceId, prefix + traffic);
                    topics.add(prefix + traffic);
                }
                widget = new TrafficAlertsWidget(activity);
                break;
            case MeteoRoadParser.VAR_STATUS:
            case MeteoRoadParser.VAR_MODE:
                // one light: online / offline and power mode
                monitor.watch(deviceId, prefix + MeteoRoadParser.VAR_STATUS);
                monitor.watch(deviceId, prefix + MeteoRoadParser.VAR_MODE);
                topics.add(prefix + MeteoRoadParser.VAR_STATUS);
                topics.add(prefix + MeteoRoadParser.VAR_MODE);
                widget = new StatusWidget(activity, 2);
                break;
            default: // telemetry, heartbeat
                addMetricsContent(content, ref, size);
                return;
        }
        // the widget, and over it the reason while nothing has arrived (connecting, error,
        // waiting), like the charts do
        FrameLayout holder = new FrameLayout(activity);
        holder.addView((View) widget, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        TextView why = text("", 14, GREY);
        why.setGravity(Gravity.CENTER);
        why.setBackgroundColor(Color.WHITE);
        holder.addView(why, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        content.addView(holder, size);
        long[] drawnVersion = {-1};
        cardUpdates.add(() -> {
            boolean waiting = true;
            for (String t : topics) {
                waiting &= monitor.rawOf(deviceId, t) == null;
            }
            why.setVisibility(waiting ? View.VISIBLE : View.GONE);
            if (waiting) {
                why.setText(monitor.statusOf(deviceId));
            }
            // the widgets rebuild their rows: only when data arrived, or a list being scrolled
            // would jump back to the top twice a second
            long version = ReadingStore.get().getVersion();
            if (version != drawnVersion[0]) {
                drawnVersion[0] = version;
                widget.refresh();
            }
        });
    }

    /** Table "name  value" of the numeric fields of a JSON topic (telemetry, heartbeat). */
    private void addMetricsContent(LinearLayout content, TopicRef ref,
                                   LinearLayout.LayoutParams size) {
        LinearLayout rows = new LinearLayout(activity); // no scroll: it would fight the drag
        rows.setOrientation(LinearLayout.VERTICAL);
        content.addView(rows, size);

        int deviceId = ref.getDeviceId();
        String topic = ref.getTopic();
        String[] drawn = {null};
        cardUpdates.add(() -> {
            String raw = monitor.rawOf(deviceId, topic);
            Map<String, Double> fields = raw == null ? null : JsonFields.numericFields(raw);
            if (fields == null || fields.isEmpty()) {
                if (drawn[0] == null) { // never drawn: say why, a partial payload keeps the table
                    rows.removeAllViews();
                    rows.addView(text(raw == null ? monitor.statusOf(deviceId)
                            : activity.getString(R.string.chart_incompatible), 14, GREY));
                }
                return;
            }
            String signature = fields.toString() + monitor.ageMsOf(deviceId, topic) / 60000;
            if (signature.equals(drawn[0])) {
                return;
            }
            drawn[0] = signature;
            rows.removeAllViews();
            for (Map.Entry<String, Double> field : fields.entrySet()) {
                LinearLayout row = new LinearLayout(activity);
                row.setPadding(0, dp(4), 0, dp(4));
                String key = field.getKey();
                TextView name = text(ChartCatalog.describe(key), 14, GREY);
                TextView value = text(JsonFields.formatNumber(field.getValue()), 16, TEXT);
                value.setTypeface(Typeface.DEFAULT_BOLD);
                value.setGravity(Gravity.END);
                row.addView(name, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                row.addView(value);
                rows.addView(row);
            }
            long age = monitor.ageMsOf(deviceId, topic);
            if (age > STALE_AFTER_MS) {
                rows.addView(text("(" + (age / 60000) + " min)", 12, GREY));
            }
        });
    }

    private void addForecastContent(LinearLayout content, TopicRef ref,
                                    LinearLayout.LayoutParams size) {
        boolean rain = ref.getChartType() == TopicRef.ChartType.FORECAST_RAIN;
        BarLineChartBase<?> chart = rain ? new BarChart(activity) : new LineChart(activity);
        chart.setNoDataText(noDataText(ref));
        chart.getDescription().setEnabled(false);
        chart.getLegend().setEnabled(!rain);
        chart.getAxisRight().setEnabled(false);
        chart.setTouchEnabled(false);
        XAxis x = chart.getXAxis();
        x.setEnabled(true);
        x.setPosition(XAxis.XAxisPosition.BOTTOM);
        x.setGranularity(1f);
        x.setDrawGridLines(false);
        if (rain) {
            chart.getAxisLeft().setAxisMinimum(0f);
            chart.getAxisLeft().setAxisMaximum(100f);
        }
        content.addView(chart, size);

        String[] shownRaw = {null};
        String[] shownText = {null};
        cardUpdates.add(() -> {
            updateNoDataText(chart, ref, shownText);
            String raw = monitor.rawOf(ref.getDeviceId(), ref.getTopic());
            if (raw == null || raw.equals(shownRaw[0])) {
                return;
            }
            ForecastSeries series = ForecastSeries.parse(raw);
            if (series == null) {
                return; // partial payload: the last drawing stays
            }
            shownRaw[0] = raw;
            x.setValueFormatter(new IndexAxisValueFormatter(series.labels));
            if (rain) {
                drawForecastRain((BarChart) chart, series);
            } else {
                drawForecastTemp((LineChart) chart, series);
            }
        });
    }

    /** Why a chart is empty: connecting, error, waiting, or data that does not fit it. */
    private String noDataText(TopicRef ref) {
        int deviceId = ref.getDeviceId();
        if (monitor.valueOf(deviceId, JsonFields.baseTopic(ref.getTopic())) == null) {
            return monitor.statusOf(deviceId);
        }
        return activity.getString(R.string.chart_incompatible);
    }

    private void updateNoDataText(BarLineChartBase<?> chart, TopicRef ref, String[] shown) {
        String text = noDataText(ref);
        if (!text.equals(shown[0])) {
            shown[0] = text;
            chart.setNoDataText(text);
            chart.invalidate();
        }
    }

    private void drawForecastTemp(LineChart chart, ForecastSeries series) {
        LineDataSet max = daySet(series.max, "Max", Color.parseColor("#D93025"));
        LineDataSet min = daySet(series.min, "Min", Color.parseColor("#1A73E8"));
        chart.setData(new LineData(max, min));
        chart.invalidate();
    }

    private LineDataSet daySet(List<Double> values, String label, int color) {
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            if (!Double.isNaN(values.get(i))) {
                entries.add(new Entry(i, values.get(i).floatValue()));
            }
        }
        LineDataSet set = new LineDataSet(entries, label);
        set.setColor(color);
        set.setCircleColor(color);
        set.setLineWidth(2f);
        set.setDrawValues(false);
        return set;
    }

    private void drawForecastRain(BarChart chart, ForecastSeries series) {
        List<BarEntry> entries = new ArrayList<>();
        for (int i = 0; i < series.rain.size(); i++) {
            if (!Double.isNaN(series.rain.get(i))) {
                entries.add(new BarEntry(i, series.rain.get(i).floatValue()));
            }
        }
        BarDataSet data = new BarDataSet(entries, "");
        data.setColor(Color.parseColor("#1A73E8"));
        data.setDrawValues(false);
        chart.setData(new BarData(data));
        chart.invalidate();
    }

    private void drawBars(BarChart chart, List<Double> history) {
        List<BarEntry> entries = new ArrayList<>();
        for (Double number : history) {
            entries.add(new BarEntry(entries.size(), number.floatValue()));
        }
        BarDataSet data = new BarDataSet(entries, "");
        data.setColor(EDIT_COLOR);
        data.setDrawValues(false);
        chart.setData(new BarData(data));
        chart.invalidate();
    }

    private void drawLine(LineChart chart, List<Double> history) {
        List<Entry> entries = new ArrayList<>();
        for (Double number : history) {
            entries.add(new Entry(entries.size(), number.floatValue()));
        }
        LineDataSet data = new LineDataSet(entries, "");
        data.setColor(EDIT_COLOR);
        data.setCircleColor(EDIT_COLOR);
        data.setLineWidth(2f);
        data.setDrawValues(false);
        chart.setData(new LineData(data));
        chart.invalidate();
    }

    /** Same window as when it was created. Position and size are kept. */
    private void editWidget(int index) {
        String dashboard = name;
        // a fresh copy: cancelling leaves the widget on screen untouched
        List<TopicRef> topics = dashboards.loadTopics(dashboard);
        TopicRef current = topics.get(index);
        new WidgetDialogs(activity, current.getDeviceId(), current.getTopic(),
                schemaOf(current.getDeviceId(), current.getTopic()), ref -> {
            dashboards.saveTopics(dashboard, topics);
            show(name);
        }).edit(current);
    }

    private void removeWidget(int index) {
        List<TopicRef> topics = dashboards.loadTopics(name);
        topics.remove(index);
        dashboards.saveTopics(name, topics);
        show(name);
    }

    private void showPicker() {
        if (name == null) {
            return;
        }
        pickerList = new LinearLayout(activity);
        pickerList.setOrientation(LinearLayout.VERTICAL);
        pickerList.setPadding(dp(24), dp(8), dp(24), dp(8));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(pickerList);

        picker = new AlertDialog.Builder(activity)
                .setTitle(R.string.add_topic)
                .setView(scroll)
                .setPositiveButton(R.string.done, null)
                .create();
        picker.setOnDismissListener(d -> {
            picker = null;
            pickerUpdates.clear();
        });
        pickerContent = null; // forces the first drawing
        refresh();
        picker.show();

        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.WHITE);
        background.setCornerRadius(dp(16));
        picker.getWindow().setBackgroundDrawable(background);
    }

    /** Updates the values on screen. */
    private void refresh() {
        for (Runnable update : cardUpdates) {
            update.run();
        }
        if (picker == null) {
            return;
        }
        // rebuild the list only when it changes, so that taps are not lost
        String content = pickerSignature();
        if (!content.equals(pickerContent)) {
            pickerContent = content;
            drawPicker();
        }
        for (Runnable update : pickerUpdates) {
            update.run();
        }
    }

    private String pickerSignature() {
        StringBuilder signature = new StringBuilder();
        for (NodeConfig device : mqttDevices()) {
            signature.append(device.getId()).append(monitor.isConnected(device.getId()))
                    .append(monitor.topicsOf(device.getId())).append(';');
        }
        for (TopicRef ref : dashboards.loadTopics(name)) {
            signature.append(ref.getDeviceId()).append(ref.getTopic()).append(';');
        }
        return signature.toString();
    }

    private void drawPicker() {
        pickerList.removeAllViews();
        pickerUpdates.clear();
        List<NodeConfig> mqtt = mqttDevices();
        if (mqtt.isEmpty()) {
            pickerList.addView(text(activity.getString(R.string.no_mqtt_devices), 14, GREY));
            return;
        }
        List<TopicRef> added = dashboards.loadTopics(name);
        for (NodeConfig device : mqtt) {
            TextView header = text(device.getName(), 16, TEXT);
            header.setTypeface(null, Typeface.BOLD);
            header.setPadding(0, dp(12), 0, dp(4));
            pickerList.addView(header);

            List<String> topics = monitor.topicsOf(device.getId());
            if (topics.isEmpty()) {
                int message = monitor.isConnected(device.getId())
                        ? R.string.waiting_topics : R.string.connecting;
                pickerList.addView(text(activity.getString(message), 14, GREY));
            }
            for (String topic : topics) {
                addPickerRow(device.getId(), topic, added);
            }
            TextView manual = text(activity.getString(R.string.write_topic), 16, EDIT_COLOR);
            manual.setPadding(0, dp(10), 0, dp(10));
            manual.setOnClickListener(v -> askTopic(device));
            pickerList.addView(manual);
        }
    }

    private void addPickerRow(int deviceId, String topic, List<TopicRef> added) {
        boolean isAdded = false;
        for (TopicRef ref : added) {
            isAdded |= ref.matches(deviceId, topic);
        }

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));
        row.addView(text(isAdded ? "\u2713 " + topic : topic, 16, isAdded ? GREY : TEXT));
        TextView value = text("", 13, GREY);
        value.setSingleLine(true);
        row.addView(value);
        pickerUpdates.add(() -> value.setText(monitor.valueOf(deviceId, topic)));

        row.setOnClickListener(v -> addWidget(deviceId, topic));
        pickerList.addView(row);
    }

    private void addWidget(int deviceId, String topic) {
        PayloadSchema schema = schemaOf(deviceId, topic);
        if (ChartCatalog.hasDirectView(schema)) {
            // a topic whose payload has its own card: no questions, it is drawn right away
            TopicRef ref = new TopicRef(deviceId, topic, TopicRef.Kind.CHART);
            ref.setChartType(TopicRef.ChartType.VIEW);
            List<TopicRef> topics = dashboards.loadTopics(name);
            topics.add(ref);
            dashboards.saveTopics(name, topics);
            show(name);
            return;
        }
        new WidgetDialogs(activity, deviceId, topic, schema, ref -> {
            List<TopicRef> topics = dashboards.loadTopics(name);
            topics.add(ref);
            dashboards.saveTopics(name, topics);
            show(name); // also refreshes the picker
        }).chooseKind();
    }

    /** What the last payload of the topic carries, to offer only the charts that fit. */
    private PayloadSchema schemaOf(int deviceId, String topic) {
        String raw = monitor.rawOf(deviceId, topic);
        for (NodeConfig device : devices.loadAll()) {
            if (device.getId() == deviceId
                    && device.getParserProfile() == NodeConfig.ParserProfile.METEOROAD_JSON) {
                return PayloadSchema.detect(topic, raw); // Node 2 (JSON): its topics are known
            }
        }
        return PayloadSchema.detect(raw);
    }

    /** Lets the user type a topic that has not published anything yet. */
    private void askTopic(NodeConfig device) {
        EditText field = new EditText(activity);
        field.setSingleLine(true);
        field.setText(device.getTopicPrefix());
        field.setSelection(field.getText().length());
        FrameLayout box = new FrameLayout(activity);
        box.setPadding(dp(24), dp(8), dp(24), 0);
        box.addView(field);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.write_topic)
                .setView(box)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.add, null) // set below, so it can stay open
                .create();
        dialog.show();
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.WHITE);
        background.setCornerRadius(dp(16));
        dialog.getWindow().setBackgroundDrawable(background);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String topic = field.getText().toString().trim();
            if (topic.isEmpty() || topic.endsWith("/")) {
                field.setError("Required");
            } else if (topic.contains("#") || topic.contains("+")) {
                field.setError("No wildcards");
            } else {
                dialog.dismiss();
                addWidget(device.getId(), topic);
            }
        });
    }

    private List<NodeConfig> mqttDevices() {
        List<NodeConfig> mqtt = devices.loadAll();
        mqtt.removeIf(device -> device.getProtocol() != NodeConfig.Protocol.WIFI_MQTT);
        return mqtt;
    }

    private String deviceName(int id) {
        for (NodeConfig device : devices.loadAll()) {
            if (device.getId() == id) {
                return device.getName();
            }
        }
        return "";
    }

    private TextView text(String content, int size, int color) {
        TextView view = new TextView(activity);
        view.setText(content);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
