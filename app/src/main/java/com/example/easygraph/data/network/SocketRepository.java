package com.example.easygraph.data.network;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Direct TCP link with an ESP32, without broker (alternative to MQTT).
 * Assumed line format, one message per line:  topic=payload
 *   e.g.  water/node1/ph=7.2
 * so the same parsers used for MQTT work here too.
 */
public class SocketRepository {

    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final long MAX_BACKOFF_MS = 30000;

    private final MutableLiveData<MqttRepository.ConnectionState> connectionState =
            new MutableLiveData<>(MqttRepository.ConnectionState.DISCONNECTED);
    private final MutableLiveData<String> lastError = new MutableLiveData<>();
    private final ExecutorService writer = Executors.newSingleThreadExecutor();

    private volatile Thread readerThread;
    private volatile Socket socket;

    public LiveData<MqttRepository.ConnectionState> getConnectionState() { return connectionState; }
    public LiveData<String> getLastError() { return lastError; }

    /** Connects in a background thread. The listener is also called from that thread. */
    public synchronized void connect(String host, int port,
                                     MqttRepository.MessageListener listener) {
        disconnect();
        Thread thread = new Thread(() -> readLoop(host, port, listener), "socket-reader");
        readerThread = thread;
        thread.start();
    }

    private void readLoop(String host, int port, MqttRepository.MessageListener listener) {
        Thread self = Thread.currentThread();
        long backoff = 1000;

        while (readerThread == self) {
            connectionState.postValue(MqttRepository.ConnectionState.CONNECTING);
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
                synchronized (this) {
                    if (readerThread != self) {
                        return;
                    }
                    socket = s;
                }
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
                Thread.sleep(backoff); // exponential backoff before reconnecting
            } catch (InterruptedException e) {
                return;
            }
            backoff = Math.min(backoff * 2, MAX_BACKOFF_MS);
        }
    }

    /** Sends one line (e.g. a command) without blocking the main thread. */
    public void send(String line) {
        writer.execute(() -> {
            Socket s = socket;
            if (s == null || s.isClosed()) {
                lastError.postValue("Socket not connected");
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
                socket.close(); // unblocks readLine()
            } catch (IOException ignored) {
                // nothing to do, we are closing anyway
            }
            socket = null;
        }
        connectionState.postValue(MqttRepository.ConnectionState.DISCONNECTED);
    }
}