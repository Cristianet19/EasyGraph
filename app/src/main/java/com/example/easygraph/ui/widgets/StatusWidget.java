package com.example.easygraph.ui.widgets;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;

import androidx.appcompat.widget.AppCompatTextView;

import com.example.easygraph.data.local.ReadingStore;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Traffic light card. Node 1: water state + heartbeat.
 * Node 2: online/offline, power mode and time of the last data.
 */
public class StatusWidget extends AppCompatTextView implements DashboardWidget {

    private static final int GREEN = Color.parseColor("#2E7D32");
    private static final int AMBER = Color.parseColor("#F9A825");
    private static final int RED = Color.parseColor("#C62828");

    private final int nodeId;
    private final GradientDrawable background = new GradientDrawable();
    private final Runnable periodicRefresh = this::refresh;

    public StatusWidget(Context context, int nodeId) {
        super(context);
        this.nodeId = nodeId;
        setGravity(Gravity.CENTER);
        setTextColor(Color.WHITE);
        setTextSize(13);
        background.setCornerRadius(24);
        setBackground(background);
        refresh();
    }

    @Override
    public void refresh() {
        ReadingStore store = ReadingStore.get();
        long last = store.getLastData(nodeId);
        boolean stale = last > 0 && store.isStale(nodeId, last);

        String text;
        int color = Color.GRAY;

        if (nodeId == 1) {
            String state = store.getWaterState();
            text = "Water: " + (state == null ? "UNKNOWN" : state);
            if ("CLEAN".equals(state)) {
                color = GREEN;
            } else if ("DOUBTFUL".equals(state)) {
                color = AMBER;
            } else if ("CONTAMINATED".equals(state)) {
                color = RED;
            }
            if (store.getHeartbeat() != null) {
                text += "\n" + store.getHeartbeat();
            }
        } else {
            Boolean online = store.getNode2Online();
            text = "MeteoRoad: "
                    + (online == null ? "UNKNOWN" : online ? "ONLINE" : "OFFLINE");
            if (online != null) {
                color = online ? GREEN : RED;
            }
            if (store.isNode2EnergySaving()) {
                text += "\nPower saving";
                color = AMBER; // sleeping is not a failure
            } else if (store.isNode2ModeKnown()) {
                text += "\nMode: normal";
            }
        }

        if (last > 0) {
            text += "\n" + new SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                    .format(new Date(last)) + (stale ? " (stale)" : "");
        }
        // node 1: old water data must not look current
        if (stale && nodeId == 1) {
            color = Color.GRAY;
        }

        setText(text);
        background.setColor(color);

        // check again later, so it becomes stale even without new messages
        removeCallbacks(periodicRefresh);
        postDelayed(periodicRefresh, 5000);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(periodicRefresh);
        super.onDetachedFromWindow();
    }
}
