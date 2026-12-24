package com.example.easygraph.data.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.easygraph.data.model.NodeConfig;
import com.example.easygraph.data.model.WidgetConfig;
import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;

import java.util.ArrayList;
import java.util.List;

/**
 * Single entry point for everything the app remembers between restarts.
 * Step 29: connection settings of both nodes (JSON + encrypted password).
 * Step 30: list of widgets of the dashboard (position, style, color...).
 */
public class LayoutRepository {

    private static final String TAG = "LayoutRepository";
    private static final String LAYOUT_PREFS = "easygraph_layout";
    private static final String KEY_WIDGETS = "widgets";

    private final SharedPreferences layoutPrefs;
    private final Gson gson = new Gson();
    private final AppPreferences preferences;
    private final SecureStore secureStore;

    public LayoutRepository(Context context) {
        preferences = new AppPreferences(context);
        secureStore = new SecureStore(context);
        layoutPrefs = context.getApplicationContext()
                .getSharedPreferences(LAYOUT_PREFS, Context.MODE_PRIVATE);
    }

    public void saveNodeConfig(NodeConfig config) {
        preferences.saveNodeConfig(config); // without password (transient field)

        String password = config.getPassword();
        if (password == null || password.isEmpty()) {
            secureStore.deletePassword(config.getId());
        } else {
            secureStore.savePassword(config.getId(), password);
        }
    }

    /** Saved config with its password restored, or null if there is none yet. */
    public NodeConfig loadNodeConfig(int nodeId) {
        NodeConfig config = preferences.loadNodeConfig(nodeId);
        if (config != null) {
            config.setPassword(secureStore.getPassword(nodeId));
        }
        return config;
    }

    /** Saves the whole list, replacing the previous one. */
    public void saveWidgets(List<WidgetConfig> widgets) {
        layoutPrefs.edit().putString(KEY_WIDGETS, gson.toJson(widgets)).apply();
    }

    /** Saved widgets, or an empty list if there are none (first start). */
    public List<WidgetConfig> loadWidgets() {
        List<WidgetConfig> widgets = new ArrayList<>();
        String json = layoutPrefs.getString(KEY_WIDGETS, null);
        if (json == null) {
            return widgets;
        }
        try {
            WidgetConfig[] saved = gson.fromJson(json, WidgetConfig[].class);
            if (saved != null) {
                for (WidgetConfig widget : saved) {
                    // a type unknown to this version is read as null: skip it
                    if (widget != null && widget.getType() != null) {
                        widgets.add(widget);
                    }
                }
            }
        } catch (JsonSyntaxException e) {
            Log.e(TAG, "Saved layout is corrupt", e);
        }
        return widgets;
    }
}