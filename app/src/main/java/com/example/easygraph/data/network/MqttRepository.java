package com.example.easygraph.data.network;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.easygraph.data.model.NodeConfig;
import com.hivemq.client.mqtt.MqttClient;
import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages the connection to one MQTT broker.
 * One instance per broker. All network work runs on HiveMQ's own threads,
 * never on the main thread.
 */
public class MqttRepository {

    private static final String TAG = "MqttRepository";

    public enum ConnectionState { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

    /** Called from a background thread each time a subscribed message arrives. */
    public interface MessageListener {       //Poner interfaz fuera de la clase
        void onMessage(String topic, byte[] payload);
    }

    /** NEW: listener + QoS of one subscription, kept to resubscribe after a reconnection. */
    private static class Subscription {
        final MessageListener listener;
        final MqttQos qos;

        Subscription(MessageListener listener, MqttQos qos) {
            this.listener = listener;
            this.qos = qos;
        }
    }

    private final String clientId;
    private final MutableLiveData<ConnectionState> connectionState =
            new MutableLiveData<>(ConnectionState.DISCONNECTED);
    private final MutableLiveData<String> lastError = new MutableLiveData<>();

    // Active subscriptions, kept to resubscribe after an automatic reconnection
    private final Map<String, Subscription> subscriptions = new ConcurrentHashMap<>();

    private Mqtt3AsyncClient client;


    //Se podria hacer asi?
    public MqttRepository(Context context) {
        this(context, null);
    }

    /**
     * NEW: repository with its own client ID (base + "-" + suffix).
     * Two repositories must never share a client ID: if both connect to the
     * same broker, the broker would kick one of them out.
     */
    public MqttRepository(Context context, String clientIdSuffix) {
        String base = getOrCreateClientId(context.getApplicationContext());
        this.clientId = (clientIdSuffix == null || clientIdSuffix.isEmpty())
                ? base
                : base + "-" + clientIdSuffix;
    }

    public LiveData<ConnectionState> getConnectionState() { return connectionState; }
    public LiveData<String> getLastError() { return lastError; }

    /** Connects to the broker described by the given node config. */
    public void connect(NodeConfig config) {
        if (client != null) {
            disconnect();
        }
        connectionState.postValue(ConnectionState.CONNECTING);

        client = MqttClient.builder()
                .useMqttVersion3()
                .identifier(clientId)
                .serverHost(config.getHost())
                .serverPort(config.getPort())
                .automaticReconnectWithDefaultConfig() // exponential backoff
                .addConnectedListener(ctx -> {
                    Log.d(TAG, "Connected to " + config.getHost() + ":" + config.getPort()
                            + " as " + clientId + ", subscriptions to send: " + subscriptions.size());
                    connectionState.postValue(ConnectionState.CONNECTED);
                    resubscribeAll();
                })
                .addDisconnectedListener(ctx -> {
                    Log.d(TAG, "Disconnected: " + ctx.getCause());
                    connectionState.postValue(ConnectionState.DISCONNECTED);
                })
                .buildAsync();

        String user = config.getUsername();
        if (user != null && !user.isEmpty()) {
            String password = config.getPassword() != null ? config.getPassword() : "";
            client.connectWith()
                    .simpleAuth()
                    .username(user)
                    .password(password.getBytes(StandardCharsets.UTF_8))
                    .applySimpleAuth()
                    .send()
                    .whenComplete((ack, error) -> onConnectResult(error));
        } else {
            client.connectWith()
                    .send()
                    .whenComplete((ack, error) -> onConnectResult(error));
        }
    }

    private void onConnectResult(Throwable error) {
        if (error != null) {
            Log.e(TAG, "Connection failed", error);
            lastError.postValue(error.getMessage());
            connectionState.postValue(ConnectionState.ERROR);
        }
    }

    /**
     * Subscribes to a topic filter (e.g. "water/node1/#").
     * Can be called before the connection is ready: the subscription is
     * stored and sent as soon as the client connects.
     */
    public void subscribe(String topicFilter, MessageListener listener) {
        subscribe(topicFilter, 1, listener);
    }

    public void subscribe(String topicFilter, int qos, MessageListener listener) {
        Subscription subscription = new Subscription(listener,
                qos == 0 ? MqttQos.AT_MOST_ONCE : MqttQos.AT_LEAST_ONCE);
        subscriptions.put(topicFilter, subscription);
        if (client != null && client.getState().isConnected()) {
            doSubscribe(topicFilter, subscription);
        }
    }

    private void resubscribeAll() {
        for (Map.Entry<String, Subscription> entry : subscriptions.entrySet()) {
            doSubscribe(entry.getKey(), entry.getValue());
        }
    }

    private void doSubscribe(String topicFilter, Subscription subscription) {
        client.subscribeWith()
                .topicFilter(topicFilter)
                .qos(subscription.qos)
                .callback(publish -> {
                    String topic = publish.getTopic().toString();
                    try {
                        subscription.listener.onMessage(topic, publish.getPayloadAsBytes());
                    } catch (RuntimeException e) {
                        // an error in a listener must not be lost inside the MQTT thread
                        Log.e(TAG, "Listener failed for topic " + topic, e);
                    }
                })
                .send()
                .whenComplete((ack, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Subscribe failed: " + topicFilter, error);
                        lastError.postValue("Subscribe failed: " + error.getMessage());
                    } else {
                        Log.d(TAG, "Subscribed to '" + topicFilter + "' qos=" + subscription.qos);
                    }
                });
    }

    public void disconnect() {
        subscriptions.clear();
        if (client != null) {
            client.disconnect();
            client = null;
        }
        connectionState.postValue(ConnectionState.DISCONNECTED);
    }

    /** Unique client ID per app installation, to avoid collisions in the broker. */
    private static String getOrCreateClientId(Context context) {
        SharedPreferences prefs =
                context.getSharedPreferences("easygraph_prefs", Context.MODE_PRIVATE);
        String id = prefs.getString("client_id", null);
        if (id == null) {
            id = "easygraph-android-" + UUID.randomUUID();
            prefs.edit().putString("client_id", id).apply();
        }
        return id;
    }
    /**
     * Publishes a text message (used for commands to the ESP32).
     * QoS 1, not retained: a retained command would be executed again
     * every time the node reconnects.
     */

    /** QoS 1, not retained (Node 1 commands and OLED page). */
    public void publish(String topic, String message) {
        publish(topic, message, false);
    }

    /** QoS 1. A retained command is delivered again when the node reconnects. */
    public void publish(String topic, String message, boolean retain) {
        if (client == null || !client.getState().isConnected()) {
            lastError.postValue("Not connected: cannot publish " + topic);
            return;
        }
        client.publishWith()
                .topic(topic)
                .payload(message.getBytes(StandardCharsets.UTF_8))
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(retain)
                .send()
                .whenComplete((publish, error) -> {
                    if (error != null) {
                        Log.e(TAG, "Publish failed: " + topic, error);
                        lastError.postValue("Publish failed: " + error.getMessage());
                    } else {
                        Log.d(TAG, "Published to " + topic + ": " + message);
                    }
                });
    }
    public interface TestCallback {
        void onResult(String error); // null = success
    }

    /** One-shot connection attempt, without automatic reconnection. */
    public static void testConnection(NodeConfig config, TestCallback callback) {
        try {
            Mqtt3AsyncClient test = MqttClient.builder()
                    .useMqttVersion3()
                    .identifier("easygraph-test-" + UUID.randomUUID())
                    .serverHost(config.getHost())
                    .serverPort(config.getPort())
                    .buildAsync();

            java.util.function.BiConsumer<Object, Throwable> done = (ack, error) -> {
                if (error == null) {
                    test.disconnect();
                }
                callback.onResult(error == null ? null : String.valueOf(error.getMessage()));
            };

            String user = config.getUsername();
            if (user != null && !user.isEmpty()) {
                test.connectWith()
                        .simpleAuth()
                        .username(user)
                        .password((config.getPassword() == null ? "" : config.getPassword())
                                .getBytes(StandardCharsets.UTF_8))
                        .applySimpleAuth()
                        .send()
                        .whenComplete(done);
            } else {
                test.connectWith().send().whenComplete(done);
            }
        } catch (IllegalArgumentException e) {
            callback.onResult(e.getMessage());
        }
    }
}