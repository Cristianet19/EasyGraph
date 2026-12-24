package com.example.easygraph.data.network;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Classic Bluetooth serial (SPP) link with an ESP32 that is ALREADY PAIRED
 * in the Android settings. Same line format as SocketRepository: topic=payload
 * Permissions (BLUETOOTH_CONNECT on Android 12+) are asked by PermissionHelper.
 */
@SuppressLint("MissingPermission") // SecurityException is caught below
public class BluetoothRepository {

    // Standard UUID of the Serial Port Profile (used by ESP32 BluetoothSerial)
    private static final UUID SPP_UUID =
            UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private static final long MAX_BACKOFF_MS = 30000;

    private final BluetoothAdapter adapter;
    private final MutableLiveData<MqttRepository.ConnectionState> connectionState =
            new MutableLiveData<>(MqttRepository.ConnectionState.DISCONNECTED);
    private final MutableLiveData<String> lastError = new MutableLiveData<>();
    private final ExecutorService writer = Executors.newSingleThreadExecutor();

    private volatile Thread readerThread;
    private volatile BluetoothSocket socket;

    public BluetoothRepository(Context context) {
        BluetoothManager manager = (BluetoothManager)
                context.getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = manager != null ? manager.getAdapter() : null;
    }

    public LiveData<MqttRepository.ConnectionState> getConnectionState() { return connectionState; }
    public LiveData<String> getLastError() { return lastError; }

    /** mac = address of the paired device, e.g. "24:6F:28:AA:BB:CC". */
    public synchronized void connect(String mac, MqttRepository.MessageListener listener) {
        disconnect();
        if (adapter == null || !BluetoothAdapter.checkBluetoothAddress(mac)) {
            lastError.postValue("Bluetooth not available or invalid MAC");
            connectionState.postValue(MqttRepository.ConnectionState.ERROR);
            return;
        }
        Thread thread = new Thread(() -> readLoop(mac, listener), "bluetooth-reader");
        readerThread = thread;
        thread.start();
    }

    private void readLoop(String mac, MqttRepository.MessageListener listener) {
        Thread self = Thread.currentThread();
        long backoff = 1000;

        while (readerThread == self) {
            connectionState.postValue(MqttRepository.ConnectionState.CONNECTING);
            try {
                BluetoothDevice device = adapter.getRemoteDevice(mac);
                try (BluetoothSocket s = device.createRfcommSocketToServiceRecord(SPP_UUID)) {
                    synchronized (this) {
                        if (readerThread != self) {
                            return;
                        }
                        socket = s; // saved before connect() so disconnect() can cancel it
                    }
                    s.connect();
                    connectionState.postValue(MqttRepository.ConnectionState.CONNECTED);
                    backoff = 1000;

                    BufferedReader in = new BufferedReader(
                            new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                    String line;
                    while ((line = in.readLine()) != null) {
                        int separator = line.indexOf('=');
                        if (separator > 0) {
                            listener.onMessage(
                                    line.substring(0, separator).trim(),
                                    line.substring(separator + 1).trim()
                                            .getBytes(StandardCharsets.UTF_8));
                        }
                    }
                }
            } catch (SecurityException e) {
                lastError.postValue("Bluetooth permission denied");
                connectionState.postValue(MqttRepository.ConnectionState.ERROR);
                return; // retrying would not help
            } catch (IOException e) {
                if (readerThread == self) {
                    lastError.postValue(e.getMessage());
                }
            }

            if (readerThread != self) {
                return;
            }
            connectionState.postValue(MqttRepository.ConnectionState.DISCONNECTED);
            try {
                Thread.sleep(backoff);
            } catch (InterruptedException e) {
                return;
            }
            backoff = Math.min(backoff * 2, MAX_BACKOFF_MS);
        }
    }

    /** Sends one line without blocking the main thread. */
    public void send(String line) {
        writer.execute(() -> {
            BluetoothSocket s = socket;
            if (s == null || !s.isConnected()) {
                lastError.postValue("Bluetooth not connected");
                return;
            }
            try {
                OutputStream out = s.getOutputStream();
                out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            } catch (IOException e) {
                lastError.postValue("Send failed: " + e.getMessage());
            }
        });
    }

    public synchronized void disconnect() {
        Thread thread = readerThread;
        readerThread = null;
        if (thread != null) {
            thread.interrupt();
        }
        if (socket != null) {
            try {
                socket.close(); // unblocks connect() and readLine()
            } catch (IOException ignored) {
                // nothing to do, we are closing anyway
            }
            socket = null;
        }
        connectionState.postValue(MqttRepository.ConnectionState.DISCONNECTED);
    }
}