package com.example.easygraph.ui.widgets;

import android.content.Context;
import android.graphics.Color;

import com.example.easygraph.data.local.ReadingStore;
import com.example.easygraph.data.model.SensorReading;
import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Line chart with the recent history of one variable. */
public class LineChartWidget extends LineChart
        implements DashboardWidget, ColorableWidget {

    private final int nodeId;
    private final String variable;
    private int color;

    /** If variableList has several variables, only the first one is drawn. */
    public LineChartWidget(Context context, int nodeId, String variableList, String hexColor) {
        super(context);
        this.nodeId = nodeId;
        this.variable = variableList.split(",")[0].trim();
        this.color = Color.parseColor(hexColor);

        setBackgroundColor(Color.WHITE);
        setNoDataText("No data yet");
        getDescription().setEnabled(false);
        getAxisRight().setEnabled(false);

        XAxis xAxis = getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setGranularity(1f);
        xAxis.setLabelCount(4);
        refresh();
    }

    @Override
    public void setAccentColor(String hexColor) {
        color = Color.parseColor(hexColor);
        refresh();
    }

    @Override
    public void refresh() {
        List<SensorReading> history = ReadingStore.get().history(nodeId, variable);
        if (history.isEmpty()) {
            clear();
            return;
        }

        SimpleDateFormat format = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
        List<Entry> entries = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (SensorReading r : history) {
            entries.add(new Entry(entries.size(), (float) r.getValue()));
            labels.add(format.format(new Date(r.getTimestamp())));
        }

        LineDataSet dataSet = new LineDataSet(entries,
                variable + " (" + history.get(0).getUnit() + ")");
        dataSet.setColor(color);
        dataSet.setLineWidth(2f);
        dataSet.setDrawCircles(entries.size() == 1); // a single point needs a circle
        dataSet.setCircleColor(color);
        dataSet.setDrawValues(false);

        getXAxis().setValueFormatter(new IndexAxisValueFormatter(labels));
        setData(new LineData(dataSet));
        invalidate();
    }
}