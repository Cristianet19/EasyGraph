package com.example.easygraph.ui.widgets;

import android.content.Context;
import android.graphics.Color;

import com.example.easygraph.data.local.ReadingStore;
import com.example.easygraph.data.model.SensorReading;
import com.github.mikephil.charting.charts.BarChart;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Bar chart bound to the ReadingStore.
 * One variable: its last readings. Several: the latest value of each one.
 */
public class BarChartWidget extends BarChart
        implements DashboardWidget, ColorableWidget {

    private static final int MAX_BARS = 15;

    private final int nodeId;
    private final String[] variables;
    private int color;

    /** variableList: one variable or several separated by commas. */
    public BarChartWidget(Context context, int nodeId, String variableList, String hexColor) {
        super(context);
        this.nodeId = nodeId;
        this.variables = variableList.split(",");
        this.color = Color.parseColor(hexColor);

        setBackgroundColor(Color.WHITE);
        setNoDataText("No data yet");
        getDescription().setEnabled(false);
        getAxisRight().setEnabled(false);

        XAxis xAxis = getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setGranularity(1f);
        xAxis.setDrawGridLines(false);
        refresh();
    }

    @Override
    public void setAccentColor(String hexColor) {
        color = Color.parseColor(hexColor);
        refresh();
    }

    @Override
    public void refresh() {
        List<BarEntry> entries = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        String legend;

        if (variables.length == 1) {
            String variable = variables[0].trim();
            List<SensorReading> history = ReadingStore.get().history(nodeId, variable);
            SimpleDateFormat format = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
            int start = Math.max(0, history.size() - MAX_BARS);
            for (int i = start; i < history.size(); i++) {
                SensorReading r = history.get(i);
                entries.add(new BarEntry(entries.size(), (float) r.getValue()));
                labels.add(format.format(new Date(r.getTimestamp())));
            }
            legend = variable;
        } else {
            for (String name : variables) {
                List<SensorReading> history = ReadingStore.get().history(nodeId, name.trim());
                if (history.isEmpty()) {
                    continue;
                }
                SensorReading last = history.get(history.size() - 1);
                entries.add(new BarEntry(entries.size(), (float) last.getValue()));
                labels.add(name.trim() + " (" + last.getUnit() + ")");
            }
            legend = "Latest values";
        }

        if (entries.isEmpty()) {
            clear(); // shows the "No data yet" text
            return;
        }

        float min = 0;
        for (BarEntry entry : entries) {
            min = Math.min(min, entry.getY());
        }
        if (min >= 0) {
            getAxisLeft().setAxisMinimum(0f); // bars start at zero
        } else {
            getAxisLeft().resetAxisMinimum(); // negative temperatures
        }

        BarDataSet dataSet = new BarDataSet(entries, legend);
        dataSet.setColor(color);

        getXAxis().setValueFormatter(new IndexAxisValueFormatter(labels));
        getXAxis().setLabelCount(Math.min(labels.size(), 4));
        setData(new BarData(dataSet));
        invalidate();
    }
}