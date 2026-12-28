package com.example.easygraph.ui.canvas;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.example.easygraph.R;
import com.example.easygraph.data.local.DashboardRepository;
import com.example.easygraph.data.local.DeviceRepository;
import com.example.easygraph.data.model.NodeConfig;
import com.example.easygraph.data.model.TopicRef;
import com.example.easygraph.data.network.TopicMonitor;

import java.util.ArrayList;
import java.util.List;

/** Content of a dashboard tab: one card per topic and the "+" button to add more. */
public class TopicDashboard {

    private static final int TEXT = Color.parseColor("#202124");
    private static final int GREY = Color.parseColor("#5F6368");

    private final Activity activity;
    private final DashboardRepository dashboards;
    private final DeviceRepository devices;
    private final TopicMonitor monitor;
    private final LinearLayout cards;
    private final View emptyText;

    private String name; // dashboard on screen, null = none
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
        activity.findViewById(R.id.btnAddTopic).setOnClickListener(v -> showPicker());
    }

    /** Connects to the devices. Call again when they change. */
    public void start() {
        List<NodeConfig> withPasswords = new ArrayList<>();
        for (NodeConfig device : devices.loadAll()) {
            withPasswords.add(devices.find(device.getId()));
        }
        monitor.start(withPasswords, this::refresh);
    }

    public void stop() {
        monitor.stop();
    }

    /** Draws the cards of that dashboard. */
    public void show(String dashboardName) {
        name = dashboardName;
        cards.removeAllViews();
        cardUpdates.clear();
        if (name == null) {
            return;
        }
        List<TopicRef> topics = dashboards.loadTopics(name);
        for (TopicRef ref : topics) {
            addCard(ref);
        }
        emptyText.setVisibility(topics.isEmpty() ? View.VISIBLE : View.GONE);
        refresh();
    }

    private void addCard(TopicRef ref) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(4), dp(4), dp(16));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(Color.parseColor("#F1F3F4"));
        shape.setCornerRadius(dp(12));
        card.setBackground(shape);

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(text(ref.getTopic(), 16, TEXT), new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView remove = text("\u00D7", 22, GREY);
        remove.setGravity(Gravity.CENTER);
        remove.setContentDescription(activity.getString(R.string.delete));
        remove.setOnClickListener(v -> removeTopic(ref));
        header.addView(remove, new LinearLayout.LayoutParams(dp(44), dp(44)));
        card.addView(header);

        card.addView(text(deviceName(ref.getDeviceId()), 13, GREY));

        TextView value = text("", 28, TEXT);
        card.addView(value);
        String[] shown = {null}; // last payload drawn, to redraw only when it changes
        cardUpdates.add(() -> {
            String last = monitor.valueOf(ref.getDeviceId(), ref.getTopic());
            if (last == null) {
                value.setText(R.string.waiting_data);
                value.setTextSize(14);
            } else if (!last.equals(shown[0])) {
                String json = JsonFormatter.format(last);
                value.setMaxLines(json == null ? 3 : Integer.MAX_VALUE);
                value.setTextSize(json == null ? 28 : 16);
                value.setText(json == null ? last : json);
            }
            shown[0] = last;
        });

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(12);
        cards.addView(card, params);
    }

    private void removeTopic(TopicRef ref) {
        List<TopicRef> topics = dashboards.loadTopics(name);
        topics.removeIf(other -> other.matches(ref.getDeviceId(), ref.getTopic()));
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
        value.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(value);
        pickerUpdates.add(() -> value.setText(monitor.valueOf(deviceId, topic)));

        if (!isAdded) {
            row.setOnClickListener(v -> {
                List<TopicRef> topics = dashboards.loadTopics(name);
                topics.add(new TopicRef(deviceId, topic));
                dashboards.saveTopics(name, topics);
                show(name); // also refreshes the picker
            });
        }
        pickerList.addView(row);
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
