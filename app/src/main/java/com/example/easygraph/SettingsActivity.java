package com.example.easygraph;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.easygraph.data.local.DeviceRepository;
import com.example.easygraph.data.model.NodeConfig;
import com.example.easygraph.data.network.MqttRepository;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.UUID;

/** "Add device" screen: name, transport, message format, broker and credentials. */
public class SettingsActivity extends AppCompatActivity {

    public static final String EXTRA_DEVICE_ID = "device_id"; // present when editing
    private static final int NEW_DEVICE = -1;

    private int editingId = NEW_DEVICE;

    private DeviceRepository repository;
    private Spinner spProtocol, spParser;
    private EditText etName, etHost, etPort, etUser, etPassword, etPrefix;
    private TextView tvResult;
    private CheckBox cbAnonymous;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        repository = new DeviceRepository(this);

        etName = findViewById(R.id.etSetName);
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
        fill(spParser, "Plain number", "JSON");
        etPort.setText("1883"); // default MQTT port

        findViewById(R.id.btnTest).setOnClickListener(v -> testConnection());
        findViewById(R.id.btnSave).setOnClickListener(v -> save());

        NodeConfig device = repository.find(getIntent().getIntExtra(EXTRA_DEVICE_ID, NEW_DEVICE));
        if (device != null) {
            fillForm(device);
        }
    }

    private void fill(Spinner spinner, String... items) {
        ArrayAdapter<String> adapter =
                new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
    }

    /** Shows the data of an existing device so it can be changed. */
    private void fillForm(NodeConfig device) {
        editingId = device.getId();
        ((TextView) findViewById(R.id.tvTitle)).setText(R.string.edit_device);
        etName.setText(device.getName());
        spProtocol.setSelection(device.getProtocol().ordinal());
        spParser.setSelection(device.getParserProfile().ordinal());
        etHost.setText(device.getHost());
        etPort.setText(String.valueOf(device.getPort()));
        etPrefix.setText(device.getTopicPrefix());
        etUser.setText(device.getUsername());
        etPassword.setText(device.getPassword());
        cbAnonymous.setChecked(device.getUsername() == null || device.getUsername().isEmpty());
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
        String name = etName.getText().toString().trim();
        NodeConfig.Protocol protocol =
                NodeConfig.Protocol.values()[spProtocol.getSelectedItemPosition()];
        String host = etHost.getText().toString().trim();
        String prefix = etPrefix.getText().toString().trim();

        if (name.isEmpty()) {
            etName.setError("Required");
            return null;
        }
        if (editingId != NEW_DEVICE && repository.isNameTaken(name, editingId)) {
            etName.setError(getString(R.string.name_used));
            return null;
        }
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
        // empty prefix = all topics
        if (!prefix.isEmpty() && !prefix.endsWith("/")) {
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

        int id = editingId != NEW_DEVICE ? editingId : repository.idFor(name);
        return new NodeConfig(id, name,
                protocol, host, port, user, password,
                prefix,
                NodeConfig.ParserProfile.values()[spParser.getSelectedItemPosition()]);
    }

    private void save() {
        NodeConfig config = readForm();
        if (config != null) {
            repository.save(config);
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
            if (editingId != NEW_DEVICE) {
                finish();
            }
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