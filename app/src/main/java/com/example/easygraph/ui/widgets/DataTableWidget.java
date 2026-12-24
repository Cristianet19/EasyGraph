package com.example.easygraph.ui.widgets;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import com.example.easygraph.data.local.ReadingStore;
import com.example.easygraph.data.model.SensorReading;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Table with the last readings of one or several variables of a node. */
public class DataTableWidget extends ScrollView implements DashboardWidget {

    private static final int MAX_ROWS = 20;

    private final int nodeId;
    private final String[] variables;
    private final TableLayout table;
    private final SimpleDateFormat timeFormat =
            new SimpleDateFormat("HH:mm:ss", Locale.getDefault());

    /** variableList: one variable or several separated by commas. */
    public DataTableWidget(Context context, int nodeId, String variableList) {
        super(context);
        this.nodeId = nodeId;
        this.variables = variableList.split(",");

        setBackgroundColor(Color.WHITE);
        table = new TableLayout(context);
        table.setStretchAllColumns(true);
        table.setPadding(12, 12, 12, 12);
        addView(table);
        refresh();
    }

    /** Lets the table scroll even inside the scrollable dashboard. */
    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        getParent().requestDisallowInterceptTouchEvent(true);
        return super.onInterceptTouchEvent(event);
    }

    /** Reads the store again and rebuilds the rows, newest first. */
    @Override
    public void refresh() {
        List<SensorReading> readings = new ArrayList<>();
        for (String variable : variables) {
            readings.addAll(ReadingStore.get().history(nodeId, variable.trim()));
        }
        Collections.sort(readings,
                (a, b) -> Long.compare(b.getTimestamp(), a.getTimestamp()));

        table.removeAllViews();
        addRow(true, "Time", "Variable", "Value");
        if (readings.isEmpty()) {
            addRow(false, "--", "No data yet", "--");
        }
        for (int i = 0; i < Math.min(readings.size(), MAX_ROWS); i++) {
            SensorReading r = readings.get(i);
            addRow(false,
                    timeFormat.format(new Date(r.getTimestamp())),
                    r.getVariable(),
                    String.format(Locale.getDefault(), "%.1f %s", r.getValue(), r.getUnit()));
        }
    }

    private void addRow(boolean header, String... cells) {
        TableRow row = new TableRow(getContext());
        for (String text : cells) {
            TextView cell = new TextView(getContext());
            cell.setText(text);
            cell.setTextSize(12);
            cell.setTextColor(Color.BLACK);
            if (header) {
                cell.setTypeface(Typeface.DEFAULT_BOLD);
            }
            row.addView(cell);
        }
        table.addView(row);
    }
}
