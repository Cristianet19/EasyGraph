package com.example.easygraph.ui.widgets;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import com.example.easygraph.data.local.ReadingStore;
import com.example.easygraph.data.model.TrafficAlert;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Incidents colored by severity, summary by category and filter by type. The Source says which
 * topic of node 2 the card shows, so three cards do not repeat each other:
 * ALERTS = the alerts received (trafico/alertas, they add up), LIST = the current list
 * (trafico/lista, it replaces itself), SUMMARY = only the counts by type (trafico/resumen).
 */
public class TrafficAlertsWidget extends LinearLayout implements DashboardWidget {

    public enum Source { ALERTS, LIST, SUMMARY }

    private static final String ALL = "All types";

    private final TextView summary;
    private final Spinner filter;
    private final LinearLayout list;
    private final List<String> options = new ArrayList<>();
    private final Source source;
    private List<TrafficAlert> current = new ArrayList<>(); // what the list shows now

    public TrafficAlertsWidget(Context context) {
        this(context, Source.ALERTS);
    }

    public TrafficAlertsWidget(Context context, Source source) {
        super(context);
        this.source = source;
        setOrientation(VERTICAL);
        setBackgroundColor(Color.WHITE);
        setPadding(12, 12, 12, 12);

        summary = text("", Color.BLACK);
        summary.setTypeface(Typeface.DEFAULT_BOLD);
        addView(summary);

        filter = new Spinner(context);
        filter.setBackgroundColor(Color.LTGRAY);
        addView(filter);
        filter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                showAlerts();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        ScrollView scroll = new ScrollView(context);
        list = new LinearLayout(context);
        list.setOrientation(VERTICAL);
        scroll.addView(list);
        addView(scroll);
        if (source == Source.SUMMARY) { // compact: the counts only
            filter.setVisibility(GONE);
            scroll.setVisibility(GONE);
            summary.setTextSize(18);
        }
        refresh();
    }

    /** Lets the list scroll even inside the scrollable dashboard. */
    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        getParent().requestDisallowInterceptTouchEvent(true);
        return super.onInterceptTouchEvent(event);
    }

    @Override
    public void refresh() {
        ReadingStore store = ReadingStore.get();
        current = source == Source.LIST ? store.getIncidentList() : store.getAlerts();
        Map<String, Integer> counts = source == Source.LIST
                ? countByType(current) : store.getTrafficSummary();
        StringBuilder sb = new StringBuilder(source == Source.LIST ? "Incidents" : "Traffic");
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            sb.append(" · ").append(entry.getKey()).append(' ').append(entry.getValue());
        }
        if (source == Source.SUMMARY && counts.isEmpty()) {
            sb.append(": no data yet");
        }
        summary.setText(sb.toString());
        updateOptions(counts);
        showAlerts();
    }

    /** The adapter is rebuilt only when a new type appears, to keep the selection. */
    private void updateOptions(Map<String, Integer> counts) {
        List<String> types = new ArrayList<>(options);
        if (types.isEmpty()) {
            types.add(ALL);
        }
        for (String type : counts.keySet()) {
            if (!types.contains(type)) {
                types.add(type);
            }
        }
        for (TrafficAlert alert : current) {
            if (!types.contains(alert.getType())) {
                types.add(alert.getType());
            }
        }
        if (types.equals(options)) {
            return;
        }
        Object selected = filter.getSelectedItem();
        options.clear();
        options.addAll(types);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(getContext(),
                android.R.layout.simple_spinner_item, new ArrayList<>(options));
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        filter.setAdapter(adapter);
        if (selected != null) {
            filter.setSelection(options.indexOf(selected.toString()));
        }
    }

    private void showAlerts() {
        Object selected = filter.getSelectedItem();
        String type = selected == null ? ALL : selected.toString();
        list.removeAllViews();

        for (TrafficAlert alert : current) {
            if (!type.equals(ALL) && !type.equals(alert.getType())) {
                continue;
            }
            TextView row = text("Level " + alert.getLevel() + " · " + alert.getType()
                            + " · " + alert.getRoad() + "\n" + alert.getText(),
                    alert.getLevel() >= 2 ? Color.WHITE : Color.BLACK);
            row.setBackgroundColor(Color.parseColor(
                    alert.getLevel() >= 2 ? "#C62828" : "#F9A825"));
            row.setPadding(12, 8, 12, 8);
            LayoutParams params = new LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            params.topMargin = 8;
            list.addView(row, params);
        }
        if (list.getChildCount() == 0) {
            list.addView(text("No incidents received", Color.DKGRAY));
        }
    }

    private static Map<String, Integer> countByType(List<TrafficAlert> alerts) {
        Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        for (TrafficAlert alert : alerts) {
            Integer n = counts.get(alert.getType());
            counts.put(alert.getType(), n == null ? 1 : n + 1);
        }
        return counts;
    }

    private TextView text(String value, int color) {
        TextView view = new TextView(getContext());
        view.setText(value);
        view.setTextSize(13);
        view.setTextColor(color);
        return view;
    }
}
