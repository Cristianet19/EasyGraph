package com.example.easygraph.data.network;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.example.easygraph.data.model.NodeConfig;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;

/**
 * Connects to the MQTT devices and remembers every topic that publishes,
 * with its last value. Sockets and Bluetooth have no topics, so they are skipped.
 */
public class TopicMonitor {

    private static final int REFRESH_MS = 500;
    private static final int MAX_TOPICS = 300; // per device, in case the broker is very busy
    private static final int MAX_VALUE_LENGTH = 120;
    private static final int MAX_HISTORY = 30; // points kept for the charts

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<Integer, MqttRepository> clients = new ConcurrentHashMap<>();
    // device id -> (topic -> last value), topics in alphabetical order
    private final Map<Integer, Map<String, String>> values = new ConcurrentHashMap<>();
    // device id + topic -> last numeric values, oldest first
    private final Map<String, List<Double>> history = new ConcurrentHashMap<>();
    private Runnable ticker;

    public TopicMonitor(Context context) {
        this.context = context.getApplicationContext();
    }

    /** Connects to the devices. onRefresh runs on the main thread twice a second. */
    public void start(List<NodeConfig> devices, Runnable onRefresh) {
        stop();
        for (NodeConfig device : devices) {
            if (device.getProtocol() != NodeConfig.Protocol.WIFI_MQTT) {
                continue;
            }
            Map<String, String> topics = new ConcurrentSkipListMap<>();
            values.put(device.getId(), topics);

            // unique suffix: an old connection still closing must not clash with this one
            MqttRepository client =
                    new MqttRepository(context, "dash-" + device.getId() + "-" + System.nanoTime());
            clients.put(device.getId(), client);
            client.connect(device);

            String prefix = device.getTopicPrefix() == null ? "" : device.getTopicPrefix();
            client.subscribe(prefix + "#", 0, (topic, payload) -> {
                if (topics.size() < MAX_TOPICS || topics.containsKey(topic)) {
                    remember(device.getId(), topic, payload);
                    String text = new String(payload, StandardCharsets.UTF_8);
                    if (text.length() > MAX_VALUE_LENGTH) {
                        text = text.substring(0, MAX_VALUE_LENGTH) + "\u2026";
                    }
                    topics.put(topic, text);
                }
            });
        }

        ticker = new Runnable() {
            @Override
            public void run() {
                onRefresh.run();
                handler.postDelayed(this, REFRESH_MS);
            }
        };
        handler.post(ticker);
    }

    public void stop() {
        if (ticker != null) {
            handler.removeCallbacks(ticker);
            ticker = null;
        }
        for (MqttRepository client : clients.values()) {
            client.disconnect();
        }
        clients.clear();
        values.clear();
        history.clear();
    }

    /** Adds the value to the history, if it is a number. */
    private void remember(int deviceId, String topic, byte[] payload) {
        double number;
        try {
            number = Double.parseDouble(new String(payload, StandardCharsets.UTF_8).trim());
        } catch (NumberFormatException e) {
            return;
        }
        if (Double.isNaN(number) || Double.isInfinite(number)) {
            return;
        }
        List<Double> numbers = history.computeIfAbsent(deviceId + " " + topic,
                key -> new ArrayList<>());
        synchronized (numbers) {
            numbers.add(number);
            if (numbers.size() > MAX_HISTORY) {
                numbers.remove(0);
            }
        }
    }

    /** Copy of the last numeric values of the topic. */
    public List<Double> historyOf(int deviceId, String topic) {
        List<Double> numbers = history.get(deviceId + " " + topic);
        if (numbers == null) {
            return new ArrayList<>();
        }
        synchronized (numbers) {
            return new ArrayList<>(numbers);
        }
    }

    /** Sends a message to a topic. Returns false if the device is not connected. */
    public boolean publish(int deviceId, String topic, String message) {
        if (!isConnected(deviceId)) {
            return false;
        }
        clients.get(deviceId).publish(topic, message);
        return true;
    }

    /** Topics received so far from that device. */
    public List<String> topicsOf(int deviceId) {
        Map<String, String> topics = values.get(deviceId);
        return topics == null ? new ArrayList<>() : new ArrayList<>(topics.keySet());
    }

    /** Last value of the topic, or null if nothing has arrived yet. */
    public String valueOf(int deviceId, String topic) {
        Map<String, String> topics = values.get(deviceId);
        return topics == null ? null : topics.get(topic);
    }

    public boolean isConnected(int deviceId) {
        MqttRepository client = clients.get(deviceId);
        return client != null && client.getConnectionState().getValue()
                == MqttRepository.ConnectionState.CONNECTED;
    }
}
