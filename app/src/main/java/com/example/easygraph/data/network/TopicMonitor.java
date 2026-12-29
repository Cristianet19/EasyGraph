package com.example.easygraph.data.network;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.example.easygraph.R;
import com.example.easygraph.data.model.NodeConfig;
import com.example.easygraph.data.local.ReadingStore;
import com.example.easygraph.data.parser.JsonFields;
import com.example.easygraph.data.parser.MeteoRoadParser;
import com.example.easygraph.data.parser.NodeEvent;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;

/**
 * Connects to the MQTT devices and remembers every topic that publishes, with its last
 * value. Sockets and Bluetooth have no topics, so they are skipped.
 *
 * JSON payloads (node 2, MeteoRoad) are split into one key per numeric field:
 * "meteoroad/esp32/telemetria" also appears as "meteoroad/esp32/telemetria::t", "::h"...
 * Those keys have their own value and history, so labels, gauges and charts work on them.
 * The last payload of every topic used by a widget is saved, so a node that sleeps for
 * minutes (power saving mode) does not leave its cards on "Waiting for data".
 */
public class TopicMonitor {

    private static final String TAG = "TopicMonitor";

    private static final int REFRESH_MS = 500;
    private static final int FLUSH_EVERY_TICKS = 10; // saves the last values every 5 s
    private static final int MAX_TOPICS = 300;       // per device, in case the broker is very busy
    private static final int MAX_VALUE_LENGTH = 120; // text shown in the topic picker
    private static final int MAX_RAW_LENGTH = 4096;  // full payload kept for the labels
    private static final int MAX_PARSE_BYTES = 65536;
    private static final int LOG_LENGTH = 160;
    private static final int MAX_HISTORY = 30;       // points kept for the charts
    private static final String CACHE_PREFS = "easygraph_last_values";

    /** Last payload of a topic, as saved on disk. */
    private static class Cached {
        String p; // payload
        long t;   // arrival time, ms
    }

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Gson gson = new Gson();
    private final SharedPreferences cache;
    private final Map<Integer, MqttRepository> clients = new ConcurrentHashMap<>();
    // device id -> (key -> text shown). Keys are topics and "topic::field" of JSON payloads
    private final Map<Integer, Map<String, String>> values = new ConcurrentHashMap<>();
    // device id -> (topic -> full payload), only real topics
    private final Map<Integer, Map<String, String>> raws = new ConcurrentHashMap<>();
    // device id + key -> arrival time of its last value
    private final Map<String, Long> seen = new ConcurrentHashMap<>();
    // device id + key -> last numeric values, oldest first
    private final Map<String, List<Double>> history = new ConcurrentHashMap<>();
    private Runnable ticker;
    // device id -> prefix already subscribed
    private final Map<Integer, String> prefixes = new ConcurrentHashMap<>();
    // topics added outside the prefix that already have their own subscription
    private final Set<String> watched = ConcurrentHashMap.newKeySet();
    // device id -> topics of its widgets. Kept between start() and stop(), so a card drawn
    // before the connection exists is still subscribed once it does
    private final Map<Integer, Set<String>> wanted = new ConcurrentHashMap<>();
    private final Set<Integer> dirty = ConcurrentHashMap.newKeySet(); // devices to save
    // devices with the "Node 2 (JSON)" profile -> parser that fills the ReadingStore
    private final Map<Integer, MeteoRoadParser> parsers = new ConcurrentHashMap<>();
    // The ReadingStore (read by the Forecast, TinyML, Traffic and Status widgets) knows MeteoRoad
    // as node 2, like the main screen does.
    private static final int METEOROAD_NODE = 2;

    public TopicMonitor(Context context) {
        this.context = context.getApplicationContext();
        this.cache = this.context.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE);
    }

    /** Connects to the devices. onRefresh runs on the main thread twice a second. */
    public void start(List<NodeConfig> devices, Runnable onRefresh) {
        stop();
        for (NodeConfig device : devices) {
            if (device == null || device.getProtocol() != NodeConfig.Protocol.WIFI_MQTT) {
                continue;
            }
            int id = device.getId();
            Log.d(TAG, "Start device " + id + " '" + device.getName() + "' "
                    + device.getHost() + ":" + device.getPort()
                    + " parser=" + device.getParserProfile()
                    + " prefix='" + device.getTopicPrefix() + "'"
                    + " user=" + (device.getUsername() == null || device.getUsername().isEmpty()
                    ? "(anonymous)" : device.getUsername()));
            values.put(id, new ConcurrentSkipListMap<>());
            raws.put(id, new ConcurrentHashMap<>());
            String prefix = device.getTopicPrefix() == null ? "" : device.getTopicPrefix();
            if (device.getParserProfile() == NodeConfig.ParserProfile.METEOROAD_JSON) {
                parsers.put(id, new MeteoRoadParser(METEOROAD_NODE, prefix));
            }
            loadCache(id); // last known values, until the first message arrives

            // unique suffix: an old connection still closing must not clash with this one
            MqttRepository client =
                    new MqttRepository(context, "dash-" + id + "-" + System.nanoTime());
            clients.put(id, client);
            client.connect(device);

            prefixes.put(id, prefix);
            listen(id, prefix + "#");
        }
        // widgets drawn before this start() (the screen draws them in onCreate)
        for (Map.Entry<Integer, Set<String>> entry : wanted.entrySet()) {
            for (String topic : entry.getValue()) {
                ensureListening(entry.getKey(), topic);
            }
        }

        ticker = new Runnable() {
            private int ticks;

            @Override
            public void run() {
                onRefresh.run();
                if (++ticks % FLUSH_EVERY_TICKS == 0) {
                    flushCache();
                }
                handler.postDelayed(this, REFRESH_MS);
            }
        };
        handler.post(ticker);
    }

    /**
     * Called for every widget. Also listens to a topic written by hand, if the device
     * prefix does not cover it. topicKey may be "topic::field": only the topic is subscribed.
     */
    public void watch(int deviceId, String topicKey) {
        String topic = JsonFields.baseTopic(topicKey);
        wanted.computeIfAbsent(deviceId, id -> ConcurrentHashMap.newKeySet()).add(topic);
        ensureListening(deviceId, topic);
    }

    private void ensureListening(int deviceId, String topic) {
        String prefix = prefixes.get(deviceId);
        if (prefix != null && !topic.startsWith(prefix) && watched.add(deviceId + " " + topic)) {
            listen(deviceId, topic);
        }
    }

    private void listen(int deviceId, String filter) {
        MqttRepository client = clients.get(deviceId);
        if (client == null) {
            return;
        }
        Log.d(TAG, "Listen device " + deviceId + " filter '" + filter + "'");
        client.subscribe(filter, 0, (topic, payload) ->
                handle(deviceId, topic, payload, System.currentTimeMillis()));
    }

    public void stop() {
        flushCache(); // before the maps are cleared
        if (ticker != null) {
            handler.removeCallbacks(ticker);
            ticker = null;
        }
        for (MqttRepository client : clients.values()) {
            client.disconnect();
        }
        clients.clear();
        values.clear();
        raws.clear();
        seen.clear();
        history.clear();
        prefixes.clear();
        parsers.clear();
        watched.clear();
        dirty.clear();
    }

    // ------------------------------------------------------------------
    // Incoming messages (HiveMQ thread, or the main thread when loading the cache)
    // ------------------------------------------------------------------

    private void handle(int deviceId, String topic, byte[] payload, long timestamp) {
        Map<String, String> shown = values.get(deviceId);
        Map<String, String> rawMap = raws.get(deviceId);
        if (shown == null || rawMap == null) {
            return; // stop() ran meanwhile
        }
        if (payload == null || payload.length == 0) {
            Log.d(TAG, "dev=" + deviceId + " topic=" + topic
                    + " empty payload ignored (retained message cleared?)");
            return;
        }
        if (!rawMap.containsKey(topic) && rawMap.size() >= MAX_TOPICS) {
            Log.w(TAG, "dev=" + deviceId + " topic limit reached, ignoring " + topic);
            return;
        }

        String text = new String(payload, StandardCharsets.UTF_8).trim();
        Log.d(TAG, "dev=" + deviceId + " topic=" + topic + " bytes=" + payload.length
                + " payload=" + preview(text));

        Map<String, Double> fields =
                payload.length <= MAX_PARSE_BYTES ? JsonFields.numericFields(text) : null;
        if (fields != null) {
            for (Map.Entry<String, Double> field : fields.entrySet()) {
                String key = JsonFields.fieldKey(topic, field.getKey());
                addHistory(deviceId, key, field.getValue());
                shown.put(key, JsonFields.formatNumber(field.getValue()));
                seen.put(seenKey(deviceId, key), timestamp);
            }
            Log.d(TAG, "JSON ok on " + topic + ", numeric fields=" + fields.keySet());
            if (fields.isEmpty()) {
                Log.w(TAG, "JSON without numeric fields on " + topic);
            }
        } else if (JsonFields.looksLikeJson(text)) {
            Log.w(TAG, "Invalid or partial JSON on " + topic + " (" + payload.length
                    + " bytes): " + preview(text));
            if (shown.containsKey(topic)) {
                return; // keep the last good value instead of a broken one
            }
        } else {
            Double number = JsonFields.parseNumber(text);
            if (number != null) {
                addHistory(deviceId, topic, number);
            }
        }

        rawMap.put(topic, truncate(text, MAX_RAW_LENGTH));
        shown.put(topic, truncate(text, MAX_VALUE_LENGTH));
        seen.put(seenKey(deviceId, topic), timestamp);
        Set<String> topics = wanted.get(deviceId);
        if (topics != null && topics.contains(topic)) {
            dirty.add(deviceId);
        }
        feedStore(deviceId, topic, payload, timestamp);
    }

    /**
     * Node 2 (JSON profile): the same parser as the main screen turns the message into typed
     * events and the ReadingStore keeps them, so the existing widgets (forecast, TinyML,
     * traffic, status) can draw them. The store is main-thread only: this hops to it.
     */
    private void feedStore(int deviceId, String topic, byte[] payload, long timestamp) {
        MeteoRoadParser parser = parsers.get(deviceId);
        if (parser == null) {
            return;
        }
        handler.post(() -> {
            if (parsers.get(deviceId) != parser) {
                return; // stop() ran meanwhile
            }
            try {
                List<NodeEvent> events = parser.parse(topic, payload);
                Log.d(TAG, "dev=" + deviceId + " topic=" + topic + " parser events=" + events.size());
                if (!events.isEmpty()) {
                    ReadingStore.get().apply(events, timestamp);
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "Parser failed on " + topic, e);
            }
        });
    }

    private void addHistory(int deviceId, String key, double number) {
        List<Double> numbers = history.computeIfAbsent(deviceId + " " + key,
                k -> new ArrayList<>());
        synchronized (numbers) {
            numbers.add(number);
            if (numbers.size() > MAX_HISTORY) {
                numbers.remove(0);
            }
        }
    }

    // ------------------------------------------------------------------
    // Last values on disk
    // ------------------------------------------------------------------

    private void flushCache() {
        for (Integer id : new ArrayList<>(dirty)) {
            dirty.remove(id);
            Map<String, String> rawMap = raws.get(id);
            Set<String> topics = wanted.get(id);
            if (rawMap == null || topics == null) {
                continue;
            }
            Map<String, Cached> out = new HashMap<>();
            for (String topic : topics) {
                String payload = rawMap.get(topic);
                Long time = seen.get(seenKey(id, topic));
                if (payload != null && time != null) {
                    Cached cached = new Cached();
                    cached.p = payload;
                    cached.t = time;
                    out.put(topic, cached);
                }
            }
            cache.edit().putString("d" + id, gson.toJson(out)).apply();
        }
    }

    private void loadCache(int deviceId) {
        String json = cache.getString("d" + deviceId, null);
        if (json == null) {
            return;
        }
        try {
            Map<String, Cached> saved = gson.fromJson(json,
                    new TypeToken<Map<String, Cached>>() { }.getType());
            if (saved == null) {
                return;
            }
            for (Map.Entry<String, Cached> entry : saved.entrySet()) {
                Cached cached = entry.getValue();
                if (cached != null && cached.p != null) {
                    handle(deviceId, entry.getKey(),
                            cached.p.getBytes(StandardCharsets.UTF_8), cached.t);
                }
            }
            Log.d(TAG, "Last values loaded for device " + deviceId + ": " + saved.size());
        } catch (JsonParseException e) {
            Log.w(TAG, "Saved last values are corrupt, discarded", e);
            cache.edit().remove("d" + deviceId).apply();
        }
    }

    // ------------------------------------------------------------------
    // What the widgets read (main thread)
    // ------------------------------------------------------------------

    /** Copy of the last numeric values of the topic or "topic::field". */
    public List<Double> historyOf(int deviceId, String key) {
        List<Double> numbers = history.get(deviceId + " " + key);
        if (numbers == null) {
            return new ArrayList<>();
        }
        synchronized (numbers) {
            return new ArrayList<>(numbers);
        }
    }

    /** Sends a message to a topic. Returns false if the device is not connected. */
    public boolean publish(int deviceId, String topic, String message) {
        return publish(deviceId, topic, message, false);
    }

    /** retain = the broker keeps it: a node in deep sleep reads it when it wakes up. */
    public boolean publish(int deviceId, String topic, String message, boolean retain) {
        if (!isConnected(deviceId)) {
            return false;
        }
        Log.d(TAG, "dev=" + deviceId + " publish topic=" + topic + " message=" + message
                + " retain=" + retain);
        clients.get(deviceId).publish(topic, message, retain);
        return true;
    }

    /**
     * Topics received so far from that device, in alphabetical order. The "topic::field"
     * keys of JSON payloads are NOT listed: they are internal data of the charts.
     */
    public List<String> topicsOf(int deviceId) {
        Map<String, String> topics = raws.get(deviceId);
        List<String> list = topics == null ? new ArrayList<>() : new ArrayList<>(topics.keySet());
        Collections.sort(list);
        return list;
    }

    /** Last value of the key (short text), or null if nothing has arrived yet. */
    public String valueOf(int deviceId, String key) {
        Map<String, String> topics = values.get(deviceId);
        return topics == null ? null : topics.get(key);
    }

    /** Full last payload of a real topic (for JSON formatting), or null. */
    public String rawOf(int deviceId, String topic) {
        Map<String, String> topics = raws.get(deviceId);
        return topics == null ? null : topics.get(JsonFields.baseTopic(topic));
    }

    /** Milliseconds since the last value of the key, or -1 if there is none. */
    public long ageMsOf(int deviceId, String key) {
        Long time = seen.get(seenKey(deviceId, key));
        return time == null ? -1 : System.currentTimeMillis() - time;
    }

    /** Why a card has no value yet: not MQTT, connecting, failed, or just waiting. */
    public String statusOf(int deviceId) {
        MqttRepository client = clients.get(deviceId);
        if (client == null) {
            return context.getString(R.string.status_not_mqtt);
        }
        MqttRepository.ConnectionState state = client.getConnectionState().getValue();
        if (state == MqttRepository.ConnectionState.CONNECTED) {
            return context.getString(R.string.waiting_data);
        }
        if (state == MqttRepository.ConnectionState.ERROR) {
            String error = client.getLastError().getValue();
            return context.getString(R.string.status_error, error == null ? "" : error);
        }
        return context.getString(R.string.connecting);
    }

    public boolean isConnected(int deviceId) {
        MqttRepository client = clients.get(deviceId);
        return client != null && client.getConnectionState().getValue()
                == MqttRepository.ConnectionState.CONNECTED;
    }

    // ------------------------------------------------------------------

    private static String seenKey(int deviceId, String key) {
        return deviceId + " " + key;
    }

    private static String truncate(String text, int max) {
        return text.length() > max ? text.substring(0, max) + "\u2026" : text;
    }

    /** One line, short: for the logs. */
    private static String preview(String text) {
        return truncate(text.replace('\n', ' ').replace('\r', ' '), LOG_LENGTH);
    }
}
