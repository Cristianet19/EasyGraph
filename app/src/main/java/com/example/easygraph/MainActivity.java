package com.example.easygraph;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler; // NEW
import android.os.Looper; // NEW
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.easygraph.data.local.LayoutRepository;
import com.example.easygraph.data.model.ForecastDay;
import com.example.easygraph.data.model.MlPrediction;
import com.example.easygraph.data.model.NodeConfig;
import com.example.easygraph.data.model.SensorReading;
import com.example.easygraph.data.model.TrafficAlert;
import com.example.easygraph.data.network.CommandCenter;
import com.example.easygraph.data.network.MqttRepository;
import com.example.easygraph.data.parser.MeteoRoadParser;
import com.example.easygraph.data.parser.NodeEvent;
import com.example.easygraph.data.parser.PlainNumberParser;
import com.example.easygraph.util.AlertNotifier;
import com.example.easygraph.util.PermissionHelper;
import com.example.easygraph.data.local.ReadingStore;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList; // NEW
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Temporary fixed screen: connection settings, one card per variable
 * and a log. It will be replaced by the free-position dashboard canvas.
 */
public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private static final String PREFS = "easygraph_prefs";
    private static final int MAX_LOG_CHARS = 20000;

    // NEW: data older than this is shown as stale. Adjust it to the publish
    // interval of your ESP32 (a good value is 2-3 times that interval).
    private static final long STALE_AFTER_MS = 2 * 60 * 1000L;

    // NEW: node 2 in power saving wakes up every 5-10 min (deep sleep),
    // so the silence between cycles must not be shown as a failure.
    private static final long N2_SAVING_STALE_AFTER_MS = 12 * 60 * 1000L;
    private static final long NEVER_STALE = Long.MAX_VALUE;
    private static final long AGE_REFRESH_MS = 5000L;

    private static final int COLOR_OK = Color.parseColor("#2E7D32");
    private static final int COLOR_WARNING = Color.parseColor("#F9A825");
    private static final int COLOR_BAD = Color.parseColor("#C62828");
    private static final int COLOR_RAIN = Color.parseColor("#1565C0");

    /** NEW: value + age views of one card, and when its last data arrived. */
    private static class CardView {
        final TextView value;
        final TextView age;
        long lastUpdate = 0; // 0 = no data received yet

        CardView(TextView value, TextView age) {
            this.value = value;
            this.age = age;
        }

        void update(String text) {
            value.setText(text);
            value.setAlpha(1f);
            lastUpdate = System.currentTimeMillis();
            age.setText("just now");
        }

        void refreshAge(long now, long staleAfterMs, boolean forceStale) {
            if (lastUpdate == 0) {
                age.setText("");
                return;
            }
            long elapsed = now - lastUpdate;
            boolean stale = forceStale || elapsed > staleAfterMs;
            age.setText(formatAge(elapsed) + " ago" + (stale ? " (stale)" : ""));
            value.setAlpha(stale ? 0.4f : 1f);
        }
    }

    // Must be created in onCreate(), before the activity is started
    private PermissionHelper permissionHelper;
    private AlertNotifier alertNotifier;

    private MqttRepository mqttRepository;
    private volatile PlainNumberParser parser;
    private volatile String commandTopic;

    // NEW: node 2 (its own repository = its own broker, credentials and client ID)
    private MqttRepository mqttRepository2;
    private volatile MeteoRoadParser parser2;
    private LayoutRepository layoutRepository;

    private EditText etUser;
    private EditText etPassword;

    private EditText etHost;
    private EditText etPort;
    private EditText etPrefix;
    private TextView tvStatus;
    private TextView tvLog;

    // NEW: node 2 connection fields
    private EditText etN2Host;
    private EditText etN2Port;
    private EditText etN2User;
    private EditText etN2Password;
    private TextView tvStatusN2;

    // Node 1 (water) cards
    private CardView cardPh; // NEW (was TextView)
    private CardView cardTds;
    private CardView cardTurbidity;
    private CardView cardTemperature;
    private CardView cardState;
    private CardView cardHeartbeat;
    private final List<CardView> node1Cards = new ArrayList<>(); // NEW

    // NEW: Node 2 (MeteoRoad) cards
    private CardView cardN2Temperature;
    private CardView cardN2Humidity;
    private CardView cardN2Pressure;
    private CardView cardN2Status;
    private CardView cardN2Ml;
    private CardView cardN2Forecast;
    private CardView cardN2Traffic;
    private final List<CardView> node2TelemetryCards = new ArrayList<>(); // can go stale
    private final List<CardView> node2RetainedCards = new ArrayList<>();  // only show their age

    // NEW: node 2 state, always touched from the main thread
    private Boolean node2Online = null;     // null = unknown yet
    private boolean node2EnergySaving = false;
    private String lastAlertText = "";
    private int lastAlertColor = Color.GRAY;
    private String lastSummaryText = "";

    // NEW: periodic refresh of the "age" lines
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ageRefresher = new Runnable() {
        @Override
        public void run() {
            refreshAges();
            handler.postDelayed(this, AGE_REFRESH_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        permissionHelper = new PermissionHelper(this, allGranted -> {
            Log.d(TAG, "Permissions result, all granted: " + allGranted);
            if (!allGranted) {
                // The app keeps working over WiFi/MQTT without these
                Toast.makeText(this,
                        "Bluetooth and notifications are disabled",
                        Toast.LENGTH_LONG).show();
            }
        });
        permissionHelper.requestMissingPermissions();

        layoutRepository = new LayoutRepository(this);
        alertNotifier = new AlertNotifier(this);
        etUser = findViewById(R.id.etUser);
        etPassword = findViewById(R.id.etPassword);

        etHost = findViewById(R.id.etHost);
        etPort = findViewById(R.id.etPort);
        etPrefix = findViewById(R.id.etPrefix);
        tvStatus = findViewById(R.id.tvStatus);
        tvLog = findViewById(R.id.tvLog);
        Button btnConnect = findViewById(R.id.btnConnect);

        etN2Host = findViewById(R.id.etN2Host);
        etN2Port = findViewById(R.id.etN2Port);
        etN2User = findViewById(R.id.etN2User);
        etN2Password = findViewById(R.id.etN2Password);
        tvStatusN2 = findViewById(R.id.tvStatusN2);
        Button btnConnectN2 = findViewById(R.id.btnConnectN2);

        // Node 2 command buttons
        findViewById(R.id.btnOled0).setOnClickListener(v -> sendNode2Command("cmd/display", "0", false));
        findViewById(R.id.btnOled1).setOnClickListener(v -> sendNode2Command("cmd/display", "1", false));
        findViewById(R.id.btnOled2).setOnClickListener(v -> sendNode2Command("cmd/display", "2", false));
        findViewById(R.id.btnOled3).setOnClickListener(v -> sendNode2Command("cmd/display", "3", false));
        findViewById(R.id.btnModeNormal).setOnClickListener(v -> sendNode2Command("cmd/modo", "normal", true));
        findViewById(R.id.btnModeSaving).setOnClickListener(v -> sendNode2Command("cmd/modo", "ahorro", true));
        findViewById(R.id.btnInterval).setOnClickListener(v -> sendInterval());

        bindCards();
        loadSavedSettings();
        loadSavedNode2Settings();

        mqttRepository = new MqttRepository(this);
        mqttRepository.getConnectionState().observe(this,
                state -> tvStatus.setText("Status: " + state));
        mqttRepository.getLastError().observe(this, error -> {
            if (error != null) {
                appendLog("ERROR: " + error);
            }
        });

        // NEW: second repository, with its own client ID suffix
        mqttRepository2 = new MqttRepository(this, "n2");
        mqttRepository2.getConnectionState().observe(this,
                state -> tvStatusN2.setText("Status: " + state));
        mqttRepository2.getLastError().observe(this, error -> {
            if (error != null) {
                appendLog("[N2] ERROR: " + error);
            }
        });

        btnConnect.setOnClickListener(v -> connect());
        btnConnectN2.setOnClickListener(v -> connectNode2());

        // Node 1 command buttons
        findViewById(R.id.btnSample).setOnClickListener(v -> sendCommand("sample"));
        findViewById(R.id.btnAlertOff).setOnClickListener(v -> sendCommand("alert_off"));

        findViewById(R.id.btnSettings).setOnClickListener(v ->
                startActivity(new android.content.Intent(this, SettingsActivity.class)));

        findViewById(R.id.btnDashboard).setOnClickListener(v ->
                startActivity(new android.content.Intent(this,
                        com.example.easygraph.ui.canvas.DashboardActivity.class)));
    }

    // NEW: the age refresher only runs while the screen is visible
    @Override
    protected void onResume() {
        super.onResume();
        handler.post(ageRefresher);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(ageRefresher);
    }

    /** Sets the label of a card and returns its views. */
    private CardView bindCard(int cardId, String label) { // NEW: returns CardView
        View card = findViewById(cardId);
        ((TextView) card.findViewById(R.id.tvLabel)).setText(label);
        return new CardView(card.findViewById(R.id.tvValue), card.findViewById(R.id.tvAge));
    }

    private void bindCards() {
        // Node 1: water quality
        cardPh = bindCard(R.id.cardPh, "pH");
        cardTds = bindCard(R.id.cardTds, "TDS");
        cardTurbidity = bindCard(R.id.cardTurbidity, "Turbidity");
        cardTemperature = bindCard(R.id.cardTemperature, "Temperature");
        cardState = bindCard(R.id.cardState, "Water state");
        cardHeartbeat = bindCard(R.id.cardHeartbeat, "Heartbeat");

        node1Cards.add(cardPh);
        node1Cards.add(cardTds);
        node1Cards.add(cardTurbidity);
        node1Cards.add(cardTemperature);
        node1Cards.add(cardState);
        node1Cards.add(cardHeartbeat);

        // Node 2: MeteoRoad (labels only, values stay "--" until its parser is connected)
        cardN2Temperature = bindCard(R.id.cardN2Temperature, "Temperature");
        cardN2Humidity = bindCard(R.id.cardN2Humidity, "Humidity");
        cardN2Pressure = bindCard(R.id.cardN2Pressure, "Pressure");
        cardN2Status = bindCard(R.id.cardN2Status, "Status");
        cardN2Ml = bindCard(R.id.cardN2Ml, "Rain trend (ML)");
        cardN2Forecast = bindCard(R.id.cardN2Forecast, "Forecast (7 days)");
        cardN2Traffic = bindCard(R.id.cardN2Traffic, "Traffic alerts");

        node2TelemetryCards.add(cardN2Temperature);
        node2TelemetryCards.add(cardN2Humidity);
        node2TelemetryCards.add(cardN2Pressure);

        node2RetainedCards.add(cardN2Status);
        node2RetainedCards.add(cardN2Ml);
        node2RetainedCards.add(cardN2Forecast);
        node2RetainedCards.add(cardN2Traffic);
    }

    /** NEW: updates the age line (and the stale look) of every node 1 card. */
    private void refreshAges() {
        long now = System.currentTimeMillis();
        for (CardView card : node1Cards) {
            card.refreshAge(now, STALE_AFTER_MS, false);
        }

        // Step 24: node 2 telemetry is stale after 2 min without data, or when the
        // node is offline. In power saving mode, the threshold grows to 12 min and
        // "offline" is ignored (deep sleep is not a failure).

        long n2Threshold = node2EnergySaving ? N2_SAVING_STALE_AFTER_MS : STALE_AFTER_MS;
        boolean n2Offline = Boolean.FALSE.equals(node2Online) && !node2EnergySaving;
        for (CardView card : node2TelemetryCards) {
            card.refreshAge(now, n2Threshold, n2Offline);
        }

        // Step 23: retained data (forecast, ML, status, traffic) is painted at once
        // when subscribing; here it only shows how old it is.

        for (CardView card : node2RetainedCards) {
            card.refreshAge(now, NEVER_STALE, false);
        }
    }

    /** NEW: 45 s, 3 min, ... */
    private static String formatAge(long ms) {
        long seconds = ms / 1000;
        if (seconds < 60) {
            return seconds + " s";
        }
        return (seconds / 60) + " min";
    }

    private void loadSavedSettings() {
        NodeConfig saved = layoutRepository.loadNodeConfig(1);
        if (saved == null) {
            // settings saved by the previous version of the app
            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            etHost.setText(prefs.getString("host", ""));
            etPort.setText(prefs.getString("port", "1883"));
            etPrefix.setText(prefs.getString("prefix", "water/node1/"));
            return;
        }
        etHost.setText(saved.getHost());
        etPort.setText(String.valueOf(saved.getPort()));
        etPrefix.setText(saved.getTopicPrefix());
        etUser.setText(saved.getUsername());
        etPassword.setText(saved.getPassword());
    }

    private void loadSavedNode2Settings() {
        NodeConfig saved = layoutRepository.loadNodeConfig(2);
        if (saved == null) {
            etN2Port.setText("1883");
            return;
        }
        etN2Host.setText(saved.getHost());
        etN2Port.setText(String.valueOf(saved.getPort()));
        etN2User.setText(saved.getUsername());
        etN2Password.setText(saved.getPassword());
    }

    // ------------------------------------------------------------------
    // Node 1
    // ------------------------------------------------------------------
    private void connect() {
        String host = etHost.getText().toString().trim();
        String prefix = etPrefix.getText().toString().trim();

        if (host.isEmpty()) {
            etHost.setError("Required");
            return;
        }
        if (prefix.isEmpty()) {
            etPrefix.setError("Required");
            return;
        }
        int port;
        try {
            port = Integer.parseInt(etPort.getText().toString().trim());
        } catch (NumberFormatException e) {
            etPort.setError("Invalid port");
            return;
        }
        if (!prefix.endsWith("/")) {
            prefix = prefix + "/";
        }

        // Remember the settings for the next time the app is opened
        NodeConfig config = new NodeConfig(1, "Water quality",
                NodeConfig.Protocol.WIFI_MQTT, host, port,
                etUser.getText().toString().trim(),
                etPassword.getText().toString(),
                prefix, NodeConfig.ParserProfile.PLAIN_NUMBER);
        layoutRepository.saveNodeConfig(config);

        parser = new PlainNumberParser(config.getId(), prefix);
        commandTopic = prefix + "cmd";

        appendLog("Connecting to " + host + ":" + port + " ...");
        mqttRepository.connect(config);
        CommandCenter.get().setNode1(mqttRepository, commandTopic);
        mqttRepository.subscribe(prefix + "#", this::onMqttMessage);
    }

    /** Runs on a background thread: parse here, update the UI on the main thread. */
    private void onMqttMessage(String topic, byte[] payload) {
        PlainNumberParser currentParser = parser;
        if (currentParser == null) {
            return;
        }
        List<NodeEvent> events = currentParser.parse(topic, payload);
        String raw = new String(payload, StandardCharsets.UTF_8);

        runOnUiThread(() -> {
            if (events.isEmpty()) {
                appendLog("(ignored) " + topic + " = " + raw);
                return;
            }
            for (NodeEvent event : events) {
                showEvent(event);
            }
            appendLog(topic + " = " + raw);
        });
    }

    /** Must run on the main thread. */
    private void showEvent(NodeEvent event) {
        if (event instanceof NodeEvent.Reading) {
            SensorReading r = ((NodeEvent.Reading) event).reading;
            ReadingStore.get().add(r);
            String text = formatReading(r);
            switch (r.getVariable()) {
                case "ph":
                    cardPh.update(text);
                    break;
                case "tds":
                    cardTds.update(text);
                    break;
                case "turbidity":
                    cardTurbidity.update(text);
                    break;
                case "temperature":
                    cardTemperature.update(text);
                    break;
                default:
                    break;
            }
        } else if (event instanceof NodeEvent.WaterState) {
            String state = ((NodeEvent.WaterState) event).state;
            ReadingStore.get().setWaterState(state);
            alertNotifier.onWaterState(state);
            cardState.update(state);
            cardState.value.setTextColor(colorForState(state));
        } else if (event instanceof NodeEvent.Heartbeat) {
            NodeEvent.Heartbeat hb = (NodeEvent.Heartbeat) event;
            ReadingStore.get().setHeartbeat(hb.detail);
            cardHeartbeat.update(hb.detail);
            cardHeartbeat.value.setTextColor(hb.ok ? COLOR_OK : COLOR_BAD);
        }
    }

    private String formatReading(SensorReading r) {
        String value = String.format(Locale.getDefault(), "%.2f", r.getValue());
        return r.getUnit().isEmpty() ? value : value + " " + r.getUnit();
    }

    private int colorForState(String state) {
        switch (state) {
            case "CLEAN":
                return COLOR_OK;
            case "DOUBTFUL":
                return COLOR_WARNING;
            case "CONTAMINATED":
                return COLOR_BAD;
            default:
                return Color.GRAY;
        }
    }

    /** Publishes a plain-text command to the node (e.g. water/node1/cmd). */
    private void sendCommand(String command) {
        String topic = commandTopic;
        if (topic == null) {
            Toast.makeText(this, "Connect first", Toast.LENGTH_SHORT).show();
            return;
        }
        mqttRepository.publish(topic, command);
        appendLog("Sent '" + command + "' to " + topic);
    }


    // ------------------------------------------------------------------
    // Node 2 (MeteoRoad)
    // ------------------------------------------------------------------

    private void connectNode2() {
        String host = etN2Host.getText().toString().trim();
        String user = etN2User.getText().toString().trim();
        String password = etN2Password.getText().toString();

        if (host.isEmpty()) {
            etN2Host.setError("Required");
            return;
        }
        int port;
        try {
            port = Integer.parseInt(etN2Port.getText().toString().trim());
        } catch (NumberFormatException e) {
            etN2Port.setError("Invalid port");
            return;
        }

        NodeConfig config = new NodeConfig(2, "MeteoRoad",
                NodeConfig.Protocol.WIFI_MQTT, host, port, user, password,
                MeteoRoadParser.PREFIX, NodeConfig.ParserProfile.METEOROAD_JSON);

        // Settings go to JSON (without password), the password to encrypted storage
        layoutRepository.saveNodeConfig(config);

        parser2 = new MeteoRoadParser(config.getId(), MeteoRoadParser.PREFIX);

        appendLog("[N2] Connecting to " + host + ":" + port + " ...");
        mqttRepository2.connect(config);
        CommandCenter.get().setNode2(mqttRepository2);

        // Step 16: the six output topics with the QoS of spec section 4.2.
        // QoS 0 for telemetry, QoS 1 for everything else (retained messages arrive
        // right after subscribing). cmd/modo (retained) is read back to know if the
        // node is in power saving mode.
        mqttRepository2.subscribe(MeteoRoadParser.TOPIC_TELEMETRY, 0, this::onMqttMessage2);
        mqttRepository2.subscribe(MeteoRoadParser.TOPIC_STATUS, 1, this::onMqttMessage2);
        mqttRepository2.subscribe(MeteoRoadParser.TOPIC_FORECAST, 1, this::onMqttMessage2);
        mqttRepository2.subscribe(MeteoRoadParser.TOPIC_ML, 1, this::onMqttMessage2);
        mqttRepository2.subscribe(MeteoRoadParser.TOPIC_ALERTS, 1, this::onMqttMessage2);
        mqttRepository2.subscribe(MeteoRoadParser.TOPIC_SUMMARY, 1, this::onMqttMessage2);
        mqttRepository2.subscribe(MeteoRoadParser.TOPIC_CMD_MODE, 1, this::onMqttMessage2);
    }

    private void sendNode2Command(String subTopic, String value, boolean retain) {
        if (mqttRepository2.getConnectionState().getValue()
                != MqttRepository.ConnectionState.CONNECTED) {
            Toast.makeText(this, "Connect node 2 first", Toast.LENGTH_SHORT).show();
            return;
        }
        String topic = MeteoRoadParser.PREFIX + subTopic;
        mqttRepository2.publish(topic, value, retain);
        appendLog("[N2] Sending '" + value + "' to " + topic);
    }

    private void sendInterval() {
        EditText etInterval = findViewById(R.id.etInterval);
        int seconds;
        try {
            seconds = Integer.parseInt(etInterval.getText().toString().trim());
        } catch (NumberFormatException e) {
            etInterval.setError("Required");
            return;
        }
        if (seconds < 5 || seconds > 300) {
            etInterval.setError("5 to 300");
            return;
        }
        sendNode2Command("cmd/intervalo", String.valueOf(seconds), true);
    }

    /** Runs on a background thread: parse here, update the UI on the main thread. */
    private void onMqttMessage2(String topic, byte[] payload) {
        MeteoRoadParser currentParser = parser2;
        if (currentParser == null) {
            return;
        }
        List<NodeEvent> events = currentParser.parse(topic, payload);
        String raw = new String(payload, StandardCharsets.UTF_8);

        runOnUiThread(() -> {
            if (events.isEmpty()) {
                appendLog("[N2] (ignored) " + topic + " = " + raw);
                return;
            }
            for (NodeEvent event : events) {
                showNode2Event(event);
            }
            refreshAges(); // reflect a new offline / power mode state right away
            appendLog("[N2] " + topic + " = " + raw);
        });
    }

    /** Must run on the main thread. */
    private void showNode2Event(NodeEvent event) {
        if (event instanceof NodeEvent.Reading) {
            SensorReading r = ((NodeEvent.Reading) event).reading;
            ReadingStore.get().add(r);
            String text = formatReading(r);
            switch (r.getVariable()) {
                case "temperatura":
                    cardN2Temperature.update(text);
                    break;
                case "humedad":
                    cardN2Humidity.update(text);
                    break;
                case "presion":
                    cardN2Pressure.update(text);
                    break;
                default:
                    break;
            }
        } else if (event instanceof NodeEvent.Status) {
            node2Online = ((NodeEvent.Status) event).status.isOnline();
            ReadingStore.get().setNode2Online(node2Online);
            renderN2Status(true);
        } else if (event instanceof NodeEvent.PowerMode) {
            node2EnergySaving = ((NodeEvent.PowerMode) event).energySaving;
            ReadingStore.get().setNode2EnergySaving(node2EnergySaving);
            renderN2Status(false);
        } else if (event instanceof NodeEvent.Ml) {
            MlPrediction p = ((NodeEvent.Ml) event).prediction;
            ReadingStore.get().setPrediction(p);
            cardN2Ml.update(p.getLabel() + " ("
                    + Math.round(p.getProbability() * 100) + "%)");
            cardN2Ml.value.setTextColor(colorForMl(p.getLabel()));
        } else if (event instanceof NodeEvent.Forecast) {
            List<ForecastDay> days = ((NodeEvent.Forecast) event).days;
            ReadingStore.get().setForecast(days);
            cardN2Forecast.update(formatForecast(days));
        } else if (event instanceof NodeEvent.Alert) {
            TrafficAlert a = ((NodeEvent.Alert) event).alert;
            ReadingStore.get().addAlert(a);
            alertNotifier.onTrafficAlert(a);
            if (a.getLevel() <= 0) {
                lastAlertText = "No incidents";
            } else {
                lastAlertText = "Level " + a.getLevel() + " · " + a.getType()
                        + (a.getRoad().isEmpty() ? "" : " · " + a.getRoad())
                        + (a.getText().isEmpty() ? "" : "\n" + a.getText());
            }
            lastAlertColor = colorForLevel(a.getLevel());
            renderTraffic();
        } else if (event instanceof NodeEvent.Summary) {
            Map<String, Integer> counts =
                    ((NodeEvent.Summary) event).summary.getCountByType();
            ReadingStore.get().setTrafficSummary(counts);
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Integer> entry : counts.entrySet()) {
                if (sb.length() > 0) {
                    sb.append(", ");
                }
                sb.append(entry.getKey()).append(": ").append(entry.getValue());
            }
            lastSummaryText = sb.toString();
            renderTraffic();
        }
    }

    /** touch = true when a new status message arrived (resets the age). */
    private void renderN2Status(boolean touch) {
        String text;
        int color;
        if (node2Online == null) {
            text = "UNKNOWN";
            color = Color.GRAY;
        } else if (node2Online) {
            text = "ONLINE";
            color = COLOR_OK;
        } else {
            text = "OFFLINE";
            color = COLOR_BAD;
        }
        if (node2EnergySaving) {
            text += " · power saving";
        }
        if (touch) {
            cardN2Status.update(text);
        } else {
            cardN2Status.value.setText(text);
        }
        cardN2Status.value.setTextColor(color);
    }

    private void renderTraffic() {
        String text = lastAlertText;
        if (!lastSummaryText.isEmpty()) {
            text += (text.isEmpty() ? "" : "\n") + lastSummaryText;
        }
        cardN2Traffic.update(text);
        cardN2Traffic.value.setTextColor(lastAlertColor);
    }

    private String formatForecast(List<ForecastDay> days) {
        StringBuilder sb = new StringBuilder();
        for (ForecastDay d : days) {
            String date = d.getDate().length() >= 10 ? d.getDate().substring(5) : d.getDate();
            if (sb.length() > 0) {
                sb.append("\n");
            }
            sb.append(date).append("   ")
                    .append(formatTemp(d.getMaxTemp())).append(" / ")
                    .append(formatTemp(d.getMinTemp())).append("   ")
                    .append(d.getRainProbability()).append("%");
        }
        return sb.toString();
    }

    private String formatTemp(double t) {
        return Double.isNaN(t) ? "--" : String.format(Locale.getDefault(), "%.0f°", t);
    }

    private int colorForMl(String label) {
        switch (label) {
            case "estable":
                return COLOR_OK;
            case "empeora":
                return COLOR_WARNING;
            case "lluvia_proxima":
                return COLOR_RAIN;
            default:
                return Color.GRAY;
        }
    }

    private int colorForLevel(int level) {
        if (level >= 2) {
            return COLOR_BAD;
        }
        if (level == 1) {
            return COLOR_WARNING;
        }
        return COLOR_OK;
    }

    // ------------------------------------------------------------------


    private void appendLog(String line) {
        String time = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
        tvLog.append(time + "  " + line + "\n");

        // Keep the log short so the screen does not slow down
        if (tvLog.length() > MAX_LOG_CHARS) {
            CharSequence text = tvLog.getText();
            tvLog.setText(text.subSequence(text.length() - MAX_LOG_CHARS / 2, text.length()));
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(ageRefresher); // NEW
        CommandCenter.get().clearNode1();
        CommandCenter.get().clearNode2();
        if (mqttRepository != null) {
            mqttRepository.disconnect();
        }
        if (mqttRepository2 != null) {
            mqttRepository2.disconnect();
        }
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        loadSavedSettings();
        loadSavedNode2Settings();
    }
}