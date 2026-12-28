package com.example.easygraph.data.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.easygraph.data.model.NodeConfig;
import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Devices added by the user. Passwords go to SecureStore, not to the JSON. */
public class DeviceRepository {

    private static final String TAG = "DeviceRepository";
    private static final String PREFS = "easygraph_devices";
    private static final String KEY_DEVICES = "devices";
    private static final int FIRST_ID = 100; // ids 1 and 2 belong to the old screen

    private final SharedPreferences prefs;
    private final SecureStore secureStore;
    private final Gson gson = new Gson();

    public DeviceRepository(Context context) {
        prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        secureStore = new SecureStore(context);
    }

    /** Saved devices, without their passwords. */
    public List<NodeConfig> loadAll() {
        String json = prefs.getString(KEY_DEVICES, null);
        if (json != null) {
            try {
                NodeConfig[] saved = gson.fromJson(json, NodeConfig[].class);
                if (saved != null) {
                    return new ArrayList<>(Arrays.asList(saved));
                }
            } catch (JsonSyntaxException e) {
                Log.e(TAG, "Saved devices are corrupt", e);
            }
        }
        return new ArrayList<>();
    }

    /** The device with its password, or null if it does not exist. */
    public NodeConfig find(int id) {
        for (NodeConfig device : loadAll()) {
            if (device.getId() == id) {
                device.setPassword(secureStore.getPassword(id));
                return device;
            }
        }
        return null;
    }

    /** True if a different device already has that name. */
    public boolean isNameTaken(String name, int id) {
        for (NodeConfig device : loadAll()) {
            if (device.getId() != id && device.getName().equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    public void delete(int id) {
        List<NodeConfig> devices = loadAll();
        devices.removeIf(device -> device.getId() == id);
        prefs.edit().putString(KEY_DEVICES, gson.toJson(devices)).apply();
        secureStore.deletePassword(id);
    }

    /** Id of the device with that name, or a new one if there is none. */
    public int idFor(String name) {
        int next = FIRST_ID;
        for (NodeConfig device : loadAll()) {
            if (device.getName().equalsIgnoreCase(name)) {
                return device.getId();
            }
            next = Math.max(next, device.getId() + 1);
        }
        return next;
    }

    /** Adds the device, or replaces the one with the same id. */
    public void save(NodeConfig device) {
        List<NodeConfig> devices = loadAll();
        devices.removeIf(other -> other.getId() == device.getId());
        devices.add(device);
        prefs.edit().putString(KEY_DEVICES, gson.toJson(devices)).apply();

        String password = device.getPassword();
        if (password == null || password.isEmpty()) {
            secureStore.deletePassword(device.getId());
        } else {
            secureStore.savePassword(device.getId(), password);
        }
    }
}
