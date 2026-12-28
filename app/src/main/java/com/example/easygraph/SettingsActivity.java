package com.example.easygraph;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.easygraph.data.local.LayoutRepository;
import com.example.easygraph.data.model.NodeConfig;
import com.example.easygraph.data.network.MqttRepository;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.UUID;

/** Connection settings of each node: broker, credentials, prefix, parser and transport. */
public class SettingsActivity extends AppCompatActivity {

    private LayoutRepository repository;
    private Spinner spNode, spProtocol, spParser;
    private EditText etHost, etPort, etUser, etPassword, etPrefix;
    private TextView tvResult;
    private CheckBox cbAnonymous;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        repository = new LayoutRepository(this);

        spNode = findViewById(R.id.spNode);
        spProtocol = findViewById(R.id.spProtocol);
        spParser = findViewById(R.id.spParser);
        etHost = findViewById(R.id.etSetHost);
        etPort = findViewById(R.id.etSetPort);
        etUser = findViewById(R.id.etSetUser);
        etPassword = findViewById(R.id.etSetPassword);
        etPrefix = findViewById(R.id.etSetPrefix);
        tvResult = findViewById(R.id.tvTestResult);
        cbAnonymous = findViewById(R.id.cbAnonymous);
        cbAnonymous.setOnCheckedChangeListener((view, checked) -> setCredentialsEnabled(!checked));
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        // same order as the enums NodeConfig.Protocol and NodeConfig.ParserProfile
        fill(spProtocol, "WiFi MQTT", "Sockets TCP", "Bluetooth");
        fill(spParser, "Plain number", "MeteoRoad JSON");
        fill(spNode, "Node 1 (water)", "Node 2 (MeteoRoad)");

        spNode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                load(position + 1);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        findViewById(R.id.btnTest).setOnClickListener(v -> testConnection());
        findViewById(R.id.btnSave).setOnClickListener(v -> save());
    }

    private void fill(Spinner spinner, String... items) {
        ArrayAdapter<String> adapter =
                new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
    }

    private void load(int nodeId) {
        NodeConfig c = repository.loadNodeConfig(nodeId);
        boolean saved = c != null;
        if (c == null) {
            c = nodeId == 1 ? NodeConfig.defaultWaterNode()
                    : new NodeConfig(2, "MeteoRoad", NodeConfig.Protocol.WIFI_MQTT,
                    "", 1883, "", "", "meteoroad/", NodeConfig.ParserProfile.METEOROAD_JSON);
        }
        spProtocol.setSelection(c.getProtocol().ordinal());
        spParser.setSelection(c.getParserProfile().ordinal());
        etHost.setText(c.getHost());
        etPort.setText(String.valueOf(c.getPort()));
        etUser.setText(c.getUsername());
        etPassword.setText(c.getPassword());
        // a saved device without user connects anonymously
        cbAnonymous.setChecked(saved
                && (c.getUsername() == null || c.getUsername().isEmpty()));
        etUser.setError(null);
        etPassword.setError(null);
        etPrefix.setText(c.getTopicPrefix());
        etPrefix.setEnabled(nodeId == 1); // MeteoRoad topics are fixed
        tvResult.setText("");
    }

    /** Greys out user and password when the broker allows anonymous access. */
    private void setCredentialsEnabled(boolean enabled) {
        for (EditText field : new EditText[]{etUser, etPassword}) {
            field.setEnabled(enabled);
            field.setAlpha(enabled ? 1f : 0.4f);
            field.setError(null);
        }
    }

    /** Builds a config from the fields, or returns null if something is wrong. */
    private NodeConfig readForm() {
        int nodeId = spNode.getSelectedItemPosition() + 1;
        NodeConfig.Protocol protocol =
                NodeConfig.Protocol.values()[spProtocol.getSelectedItemPosition()];
        String host = etHost.getText().toString().trim();
        String prefix = etPrefix.getText().toString().trim();

        if (host.isEmpty()) {
            etHost.setError("Required");
            return null;
        }
        int port;
        try {
            port = Integer.parseInt(etPort.getText().toString().trim());
        } catch (NumberFormatException e) {
            port = -1;
        }
        if (port < 1 || port > 65535) {
            etPort.setError("Invalid port");
            return null;
        }
        if (!prefix.endsWith("/")) {
            prefix = prefix + "/";
        }

        // credentials only apply to MQTT, and only without allow_anonymous
        boolean anonymous = cbAnonymous.isChecked();
        String user = anonymous ? "" : etUser.getText().toString().trim();
        String password = anonymous ? "" : etPassword.getText().toString();
        if (!anonymous && protocol == NodeConfig.Protocol.WIFI_MQTT) {
            if (user.isEmpty()) {
                etUser.setError("Required");
                return null;
            }
            if (password.isEmpty()) {
                etPassword.setError("Required");
                return null;
            }
        }

        return new NodeConfig(nodeId, nodeId == 1 ? "Water quality" : "MeteoRoad",
                protocol, host, port, user, password,
                prefix,
                NodeConfig.ParserProfile.values()[spParser.getSelectedItemPosition()]);
    }

    private void save() {
        NodeConfig config = readForm();
        if (config != null) {
            repository.saveNodeConfig(config);
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
        }
    }

    private void testConnection() {
        NodeConfig config = readForm();
        if (config == null) {
            return;
        }
        tvResult.setText("Testing...");

        switch (config.getProtocol()) {
            case WIFI_MQTT:
                MqttRepository.testConnection(config, this::showResult);
                break;
            case SOCKET:
                new Thread(() -> testSocket(config)).start();
                break;
            case BLUETOOTH:
                new Thread(() -> testBluetooth(config.getHost())).start();
                break;
        }
    }

    private void testSocket(NodeConfig config) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(config.getHost(), config.getPort()), 5000);
            showResult(null);
        } catch (Exception e) {
            showResult(String.valueOf(e.getMessage()));
        }
    }

    @SuppressLint("MissingPermission") // SecurityException is caught below
    private void testBluetooth(String mac) {
        try {
            BluetoothManager manager =
                    (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothDevice device = manager.getAdapter().getRemoteDevice(mac);
            try (BluetoothSocket socket = device.createRfcommSocketToServiceRecord(
                    UUID.fromString("00001101-0000-1000-8000-00805F9B34FB"))) {
                socket.connect();
                showResult(null);
            }
        } catch (Exception e) {
            showResult(String.valueOf(e.getMessage()));
        }
    }

    /** error = null means success. Can be called from any thread. */
    private void showResult(String error) {
        runOnUiThread(() -> tvResult.setText(
                error == null ? "Connection OK" : "Failed: " + error));
    }
}