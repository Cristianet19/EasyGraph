package com.example.easygraph.ui.canvas;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.easygraph.data.local.LayoutRepository;
import com.example.easygraph.data.local.ReadingStore;
import com.example.easygraph.data.model.WidgetConfig;
import com.example.easygraph.ui.widgets.BarChartWidget;
import com.example.easygraph.ui.widgets.DashboardWidget;
import com.example.easygraph.ui.widgets.DataTableWidget;
import com.example.easygraph.ui.widgets.ForecastWidget;
import com.example.easygraph.ui.widgets.GaugeWidget;
import com.example.easygraph.ui.widgets.LineChartWidget;
import com.example.easygraph.ui.widgets.MlPredictionWidget;
import com.example.easygraph.ui.widgets.StatusWidget;
import com.example.easygraph.ui.widgets.TrafficAlertsWidget;
import com.example.easygraph.ui.widgets.ControlWidget;
import com.example.easygraph.ui.widgets.Node2ControlWidget;

import java.util.ArrayList;
import java.util.List;

/** Dashboard canvas. TABLE, BAR, LINE, GAUGE, STATUS, FORECAST, TRAFFIC, ML and CONTROL are real widgets; other types are placeholders for now. */
public class DashboardActivity extends AppCompatActivity {

    private final List<DashboardWidget> liveWidgets = new ArrayList<>();
    private final Runnable onNewReading = this::refreshWidgets;
    private boolean editing = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        DashboardCanvas canvas = new DashboardCanvas(this);
        // The outer layout takes the system bar insets, so the top bar stays visible
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        ScrollView scroll = new ScrollView(this); // the samples are taller than the screen
        scroll.addView(canvas);
        root.addView(createTopBar(canvas));
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1)); // the rest of the screen
        setContentView(root);

        List<WidgetConfig> widgets = new LayoutRepository(this).loadWidgets();
        if (widgets.isEmpty()) {
            // Samples only, not saved: the real default layout is step 50
            widgets.add(box(1, "status", WidgetConfig.WidgetType.STATUS, 10, 10, 165, 100));
            widgets.add(box(2, "status", WidgetConfig.WidgetType.STATUS, 185, 10, 165, 100));
            widgets.add(box(2, "temperatura", WidgetConfig.WidgetType.GAUGE, 10, 120, 165, 120));
            widgets.add(box(2, "humedad", WidgetConfig.WidgetType.GAUGE, 185, 120, 165, 120));
            widgets.add(box(2, "temperatura", WidgetConfig.WidgetType.BAR, 10, 250, 340, 130));
            widgets.add(box(2, "humedad", WidgetConfig.WidgetType.LINE, 10, 390, 340, 130));
            widgets.add(box(2, "temperatura,humedad,presion",
                    WidgetConfig.WidgetType.TABLE, 10, 530, 340, 130));
            widgets.add(box(2, "pronostico",
                    WidgetConfig.WidgetType.FORECAST, 10, 670, 340, 230));
            widgets.add(box(2, "trafico",
                    WidgetConfig.WidgetType.TRAFFIC, 10, 910, 340, 280));
            widgets.add(box(2, "prediccion",
                    WidgetConfig.WidgetType.ML, 10, 1200, 340, 110));
            widgets.add(box(1, "control",
                    WidgetConfig.WidgetType.CONTROL, 10, 1320, 340, 110));
            widgets.add(box(2, "control",
                    WidgetConfig.WidgetType.CONTROL, 10, 1440, 340, 230));
        }

        float bottom = 0;
        for (WidgetConfig config : widgets) {
            canvas.addWidget(createWidget(config), config);
            bottom = Math.max(bottom, config.getY() + config.getHeight());
        }
        // setY() does not count for measuring: give the canvas its real height
        canvas.setMinimumHeight(
                Math.round((bottom + 10) * getResources().getDisplayMetrics().density));
    }

    /** Title on the left, lock button on the right. */
    private View createTopBar(DashboardCanvas canvas) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int padding = Math.round(10 * getResources().getDisplayMetrics().density);
        bar.setPadding(padding, 0, padding, 0);

        TextView title = new TextView(this);
        title.setText("Dashboard");
        title.setTextSize(20);
        bar.addView(title, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        Button lockButton = new Button(this);
        lockButton.setText("Edit layout");
        lockButton.setOnClickListener(v -> {
            editing = !editing;
            canvas.setEditing(editing);
            lockButton.setText(editing ? "Lock layout" : "Edit layout");
        });
        bar.addView(lockButton);
        return bar;
    }

    @Override
    protected void onStart() {
        super.onStart();
        ReadingStore.get().addListener(onNewReading);
        refreshWidgets(); // data that arrived while the screen was hidden
    }

    @Override
    protected void onStop() {
        super.onStop();
        ReadingStore.get().removeListener(onNewReading);
    }

    private void refreshWidgets() {
        for (DashboardWidget widget : liveWidgets) {
            widget.refresh();
        }
    }

    private View createWidget(WidgetConfig config) {
        if (config.getType() == WidgetConfig.WidgetType.TABLE) {
            DataTableWidget table =
                    new DataTableWidget(this, config.getNodeId(), config.getVariable());
            liveWidgets.add(table);
            return table;
        }
        if (config.getType() == WidgetConfig.WidgetType.BAR) {
            BarChartWidget chart = new BarChartWidget(this,
                    config.getNodeId(), config.getVariable(), config.getColor());
            liveWidgets.add(chart);
            return chart;
        }
        if (config.getType() == WidgetConfig.WidgetType.LINE) {
            LineChartWidget chart = new LineChartWidget(this,
                    config.getNodeId(), config.getVariable(), config.getColor());
            liveWidgets.add(chart);
            return chart;
        }
        if (config.getType() == WidgetConfig.WidgetType.GAUGE) {
            GaugeWidget gauge = new GaugeWidget(this,
                    config.getNodeId(), config.getVariable(), config.getColor());
            liveWidgets.add(gauge);
            return gauge;
        }
        if (config.getType() == WidgetConfig.WidgetType.STATUS) {
            StatusWidget status = new StatusWidget(this, config.getNodeId());
            liveWidgets.add(status);
            return status;
        }
        if (config.getType() == WidgetConfig.WidgetType.FORECAST) {
            ForecastWidget forecast = new ForecastWidget(this);
            liveWidgets.add(forecast);
            return forecast;
        }
        if (config.getType() == WidgetConfig.WidgetType.TRAFFIC) {
            TrafficAlertsWidget traffic = new TrafficAlertsWidget(this);
            liveWidgets.add(traffic);
            return traffic;
        }
        if (config.getType() == WidgetConfig.WidgetType.ML) {
            MlPredictionWidget ml = new MlPredictionWidget(this);
            liveWidgets.add(ml);
            return ml;
        }
        if (config.getType() == WidgetConfig.WidgetType.CONTROL && config.getNodeId() == 1) {
            return new ControlWidget(this);
        }
        if (config.getType() == WidgetConfig.WidgetType.CONTROL && config.getNodeId() == 2) {
            Node2ControlWidget control = new Node2ControlWidget(this);
            liveWidgets.add(control);
            return control;
        }
        return placeholder(config);
    }

    private WidgetConfig box(int nodeId, String variable, WidgetConfig.WidgetType type,
                             float x, float y, int width, int height) {
        WidgetConfig config = new WidgetConfig(nodeId, variable, type);
        config.setX(x);
        config.setY(y);
        config.setWidth(width);
        config.setHeight(height);
        return config;
    }

    private TextView placeholder(WidgetConfig config) {
        TextView card = new TextView(this);
        card.setText("Node " + config.getNodeId() + "\n" + config.getVariable()
                + "\n" + config.getType());
        card.setGravity(Gravity.CENTER);
        card.setTextColor(Color.WHITE);

        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.parseColor(config.getColor()));
        background.setCornerRadius(24);
        card.setBackground(background);
        return card;
    }
}