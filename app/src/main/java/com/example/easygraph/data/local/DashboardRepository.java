package com.example.easygraph.data.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.easygraph.data.model.TopicRef;
import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Created dashboards and the ones currently open as tabs.
 * Closing a tab does not delete its dashboard.
 */
public class DashboardRepository {

    private static final String TAG = "DashboardRepository";
    private static final String PREFS = "easygraph_dashboards";
    private static final String KEY_CREATED = "created";
    private static final String KEY_OPEN = "open";
    private static final String KEY_TOPICS = "topics_"; // + dashboard name
    private static final String KEY_COLOR = "color_";   // + dashboard name

    private final SharedPreferences prefs;
    private final Gson gson = new Gson();

    public DashboardRepository(Context context) {
        prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Names of every created dashboard. */
    public ArrayList<String> loadCreated() {
        return load(KEY_CREATED);
    }

    /** Names of the dashboards open as tabs, in order. */
    public ArrayList<String> loadOpen() {
        return load(KEY_OPEN);
    }

    public void saveCreated(ArrayList<String> names) {
        save(KEY_CREATED, names);
    }

    public void saveOpen(ArrayList<String> names) {
        save(KEY_OPEN, names);
    }

    /** Topics shown in that dashboard. */
    public List<TopicRef> loadTopics(String dashboard) {
        String json = prefs.getString(KEY_TOPICS + dashboard, null);
        if (json != null) {
            try {
                TopicRef[] topics = gson.fromJson(json, TopicRef[].class);
                if (topics != null) {
                    return new ArrayList<>(Arrays.asList(topics));
                }
            } catch (JsonSyntaxException e) {
                Log.e(TAG, "Saved topics are corrupt: " + dashboard, e);
            }
        }
        return new ArrayList<>();
    }

    public void saveTopics(String dashboard, List<TopicRef> topics) {
        prefs.edit().putString(KEY_TOPICS + dashboard, gson.toJson(topics)).apply();
    }

    /** Color of its tab and of its row in the side panel. 0 = no color. */
    public int loadColor(String dashboard) {
        return prefs.getInt(KEY_COLOR + dashboard, 0);
    }

    public void saveColor(String dashboard, int color) {
        prefs.edit().putInt(KEY_COLOR + dashboard, color).apply();
    }

    public void renameTopics(String oldName, String newName) {
        int color = loadColor(oldName);
        List<TopicRef> topics = loadTopics(oldName);
        deleteTopics(oldName);
        saveTopics(newName, topics);
        saveColor(newName, color);
    }

    public void deleteTopics(String dashboard) {
        prefs.edit().remove(KEY_TOPICS + dashboard).remove(KEY_COLOR + dashboard).apply();
    }

    private ArrayList<String> load(String key) {
        String json = prefs.getString(key, null);
        if (json != null) {
            try {
                String[] names = gson.fromJson(json, String[].class);
                if (names != null) {
                    return new ArrayList<>(Arrays.asList(names));
                }
            } catch (JsonSyntaxException e) {
                Log.e(TAG, "Saved list is corrupt: " + key, e);
            }
        }
        return new ArrayList<>();
    }

    private void save(String key, ArrayList<String> names) {
        prefs.edit().putString(key, gson.toJson(names)).apply();
    }
}
