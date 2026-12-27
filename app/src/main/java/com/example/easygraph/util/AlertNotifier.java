package com.example.easygraph.util;

import android.annotation.SuppressLint;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.example.easygraph.data.model.TrafficAlert;

import java.util.HashSet;
import java.util.Set;

/**
 * Local notifications for severe events, only once per event.
 * What was already notified is saved, so a retained MQTT message
 * does not notify again after restarting the app.
 */
public class AlertNotifier {

    private static final String CHANNEL_ID = "alerts";
    private static final String PREFS = "easygraph_notifications";
    private static final String KEY_WATER = "water_contaminated";
    private static final String KEY_TRAFFIC = "traffic_events";
    private static final int WATER_NOTIFICATION_ID = 1;

    private final Context context;
    private final SharedPreferences prefs;

    public AlertNotifier(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);

        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "Severe alerts", NotificationManager.IMPORTANCE_HIGH);
        this.context.getSystemService(NotificationManager.class)
                .createNotificationChannel(channel);
    }

    /** A new event starts each time the water becomes contaminated. */
    public void onWaterState(String state) {
        if (!"CONTAMINATED".equals(state)) {
            prefs.edit().remove(KEY_WATER).apply();
            return;
        }
        if (prefs.getBoolean(KEY_WATER, false)) {
            return;
        }
        if (show(WATER_NOTIFICATION_ID, "Water contaminated",
                "Node 1 reports contaminated water")) {
            prefs.edit().putBoolean(KEY_WATER, true).apply();
        }
    }

    /** Level 2 notifies; level 0 (no incidents) forgets the previous events. */
    public void onTrafficAlert(TrafficAlert alert) {
        if (alert.getLevel() <= 0) {
            prefs.edit().remove(KEY_TRAFFIC).apply();
            return;
        }
        if (alert.getLevel() < 2) {
            return;
        }
        String event = alert.getRoad() + "|" + alert.getText();
        Set<String> notified =
                new HashSet<>(prefs.getStringSet(KEY_TRAFFIC, new HashSet<>()));
        if (notified.contains(event)) {
            return;
        }
        if (show(event.hashCode(), "Severe traffic alert · " + alert.getRoad(),
                alert.getText())) {
            notified.add(event);
            prefs.edit().putStringSet(KEY_TRAFFIC, notified).apply();
        }
    }

    /** Returns false if the user has not allowed notifications. */
    @SuppressLint("MissingPermission") // checked with areNotificationsEnabled()
    private boolean show(int id, String title, String text) {
        NotificationManagerCompat manager = NotificationManagerCompat.from(context);
        if (!manager.areNotificationsEnabled()) {
            return false;
        }
        Intent openApp = context.getPackageManager()
                .getLaunchIntentForPackage(context.getPackageName());
        NotificationCompat.Builder builder =
                new NotificationCompat.Builder(context, CHANNEL_ID)
                        .setSmallIcon(android.R.drawable.ic_dialog_alert)
                        .setContentTitle(title)
                        .setContentText(text)
                        .setContentIntent(PendingIntent.getActivity(
                                context, 0, openApp, PendingIntent.FLAG_IMMUTABLE))
                        .setAutoCancel(true);
        manager.notify(id, builder.build());
        return true;
    }
}
