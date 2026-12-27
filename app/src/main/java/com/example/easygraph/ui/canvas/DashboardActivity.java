package com.example.easygraph.ui.canvas;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.easygraph.data.local.LayoutRepository;
import com.example.easygraph.data.local.ReadingStore;
import com.example.easygraph.data.model.WidgetConfig;
import com.example.easygraph.ui.settings.AddWidgetDialog;
import com.example.easygraph.ui.widgets.BarChartWidget;
import com.example.easygraph.ui.widgets.DataTableWidget;
import com.example.easygraph.ui.widgets.ForecastWidget;
import com.example.easygraph.ui.widgets.GaugeWidget;
import com.example.easygraph.ui.widgets.LineChartWidget;
import com.example.easygraph.ui.widgets.MlPredictionWidget;
import com.example.easygraph.ui.widgets.StatusWidget;
import com.example.easygraph.ui.widgets.TrafficAlertsWidget;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.example.easygraph.ui.widgets.ControlWidget;
import com.example.easygraph.ui.widgets.Node2ControlWidget;

import java.util.ArrayList;
import java.util.List;

/** Dashboard canvas. TABLE, BAR, LINE, GAUGE, STATUS, FORECAST, TRAFFIC, ML and CONTROL are real widgets; other types are placeholders for now. */
public class DashboardActivity extends AppCompatActivity {

    private final Runnable onNewReading = this::refreshWidgets;
    private boolean editing = false;
    private DashboardCanvas canvas;
    private ScrollView scroll;
    private FloatingActionButton addButton;
    private LayoutRepository layoutRepository;
    private List<WidgetConfig> widgets; // what is on the canvas, and what gets saved

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        canvas = new DashboardCanvas(this);
        canvas.setWidgetFactory(this::createWidget); // to rebuild a card on style change
        layoutRepository = new LayoutRepository(this);
        canvas.setOnLayoutChanged(this::saveLayout);
        // The outer layout takes the system bar insets, so the top bar stays visible
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        scroll = new ScrollView(this); // the samples are taller than the screen
        scroll.addView(canvas);
        root.addView(createTopBar());
        root.addView(createCanvasArea(), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1)); // the rest of the screen
        setContentView(root);

        widgets = layoutRepository.loadWidgets();
        if (widgets.isEmpty()) {
            // First start: create the default layout and keep it
            widgets.addAll(DefaultLayout.create(
                    getResources().getConfiguration().screenWidthDp));
            saveLayout();
        }

        for (WidgetConfig config : widgets) {
            canvas.addWidget(createWidget(config), config);
        }
        updateCanvasHeight();
    }

    /** The scrollable canvas with the floating "add" button on top. */
    private View createCanvasArea() {
        FrameLayout area = new FrameLayout(this);
        area.addView(scroll);

        addButton = new FloatingActionButton(this);
        addButton.setImageResource(android.R.drawable.ic_input_add);
        addButton.setContentDescription("Add widget");
        addButton.setVisibility(View.GONE); // only in edit mode
        addButton.setOnClickListener(v -> AddWidgetDialog.show(this, this::addNewWidget));

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        int margin = Math.round(16 * getResources().getDisplayMetrics().density);
        params.setMargins(margin, margin, margin, margin);
        area.addView(addButton, params);
        return area;
    }

    /** Places the new card at the top of the visible area. */
    private void addNewWidget(WidgetConfig config) {
        config.setX(10);
        config.setY(scroll.getScrollY() / getResources().getDisplayMetrics().density + 10);
        widgets.add(config);
        canvas.addWidget(createWidget(config), config);
        updateCanvasHeight();
        saveLayout();
    }

    /** setY() does not count for measuring: give the canvas its real height. */
    private void updateCanvasHeight() {
        float bottom = 0;
        for (WidgetConfig config : widgets) {
            bottom = Math.max(bottom, config.getY() + config.getHeight());
        }
        // free space below the last card, so cards can still be dragged down
        canvas.setMinimumHeight(
                Math.round((bottom + 200) * getResources().getDisplayMetrics().density));
    }

    private void saveLayout() {
        layoutRepository.saveWidgets(widgets);
    }

    /** Title on the left, lock button on the right. */
    private View createTopBar() {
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
            addButton.setVisibility(editing ? View.VISIBLE : View.GONE);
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
        canvas.refreshWidgets();
    }

    private View createWidget(WidgetConfig config) {
        if (config.getType() == WidgetConfig.WidgetType.TABLE) {
            DataTableWidget table =
                    new DataTableWidget(this, config.getNodeId(), config.getVariable());
            return table;
        }
        if (config.getType() == WidgetConfig.WidgetType.BAR) {
            BarChartWidget chart = new BarChartWidget(this,
                    config.getNodeId(), config.getVariable(), config.getColor());
            return chart;
        }
        if (config.getType() == WidgetConfig.WidgetType.LINE) {
            LineChartWidget chart = new LineChartWidget(this,
                    config.getNodeId(), config.getVariable(), config.getColor());
            return chart;
        }
        if (config.getType() == WidgetConfig.WidgetType.GAUGE) {
            GaugeWidget gauge = new GaugeWidget(this,
                    config.getNodeId(), config.getVariable(), config.getColor());
            return gauge;
        }
        if (config.getType() == WidgetConfig.WidgetType.STATUS) {
            StatusWidget status = new StatusWidget(this, config.getNodeId());
            return status;
        }
        if (config.getType() == WidgetConfig.WidgetType.FORECAST) {
            ForecastWidget forecast = new ForecastWidget(this);
            return forecast;
        }
        if (config.getType() == WidgetConfig.WidgetType.TRAFFIC) {
            TrafficAlertsWidget traffic = new TrafficAlertsWidget(this);
            return traffic;
        }
        if (config.getType() == WidgetConfig.WidgetType.ML) {
            MlPredictionWidget ml = new MlPredictionWidget(this);
            return ml;
        }
        if (config.getType() == WidgetConfig.WidgetType.CONTROL && config.getNodeId() == 1) {
            return new ControlWidget(this);
        }
        if (config.getType() == WidgetConfig.WidgetType.CONTROL && config.getNodeId() == 2) {
            Node2ControlWidget control = new Node2ControlWidget(this);
            return control;
        }
        return placeholder(config);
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