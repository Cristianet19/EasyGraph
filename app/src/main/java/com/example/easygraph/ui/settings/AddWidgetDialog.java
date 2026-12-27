package com.example.easygraph.ui.settings;

import android.content.Context;

import com.example.easygraph.data.model.WidgetConfig;
import com.example.easygraph.data.model.WidgetConfig.WidgetType;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.function.Consumer;

/** Two steps to create a widget: choose the node, then the content. */
public class AddWidgetDialog {

    private static final String[] NODES = {"Node 1 · Water quality", "Node 2 · MeteoRoad"};

    private static class Option {
        final String label;
        final String variable;
        final WidgetType type;
        final int width;  // dp
        final int height; // dp

        Option(String label, String variable, WidgetType type, int width, int height) {
            this.label = label;
            this.variable = variable;
            this.type = type;
            this.width = width;
            this.height = height;
        }
    }

    private static final Option[] NODE1_OPTIONS = {
            new Option("pH", "ph", WidgetType.GAUGE, 165, 120),
            new Option("TDS", "tds", WidgetType.GAUGE, 165, 120),
            new Option("Turbidity", "turbidity", WidgetType.GAUGE, 165, 120),
            new Option("Temperature", "temperature", WidgetType.GAUGE, 165, 120),
            new Option("Status", "status", WidgetType.STATUS, 165, 100),
            new Option("Controls", "control", WidgetType.CONTROL, 340, 110)
    };

    private static final Option[] NODE2_OPTIONS = {
            new Option("Temperature", "temperatura", WidgetType.GAUGE, 165, 120),
            new Option("Humidity", "humedad", WidgetType.GAUGE, 165, 120),
            new Option("Pressure", "presion", WidgetType.GAUGE, 165, 120),
            new Option("All readings (table)", "temperatura,humedad,presion",
                    WidgetType.TABLE, 340, 130),
            new Option("Status", "status", WidgetType.STATUS, 165, 100),
            new Option("Forecast", "pronostico", WidgetType.FORECAST, 340, 230),
            new Option("Traffic alerts", "trafico", WidgetType.TRAFFIC, 340, 280),
            new Option("Rain prediction", "prediccion", WidgetType.ML, 340, 110),
            new Option("Controls", "control", WidgetType.CONTROL, 340, 230)
    };

    /** The new config has no position yet: the caller places it. */
    public static void show(Context context, Consumer<WidgetConfig> onCreated) {
        new MaterialAlertDialogBuilder(context)
                .setTitle("New widget: node")
                .setItems(NODES, (dialog, which) -> showContent(context, which + 1, onCreated))
                .show();
    }

    private static void showContent(Context context, int nodeId,
                                    Consumer<WidgetConfig> onCreated) {
        Option[] options = nodeId == 1 ? NODE1_OPTIONS : NODE2_OPTIONS;
        String[] labels = new String[options.length];
        for (int i = 0; i < options.length; i++) {
            labels[i] = options[i].label;
        }
        new MaterialAlertDialogBuilder(context)
                .setTitle("New widget: content")
                .setItems(labels, (dialog, which) -> {
                    Option option = options[which];
                    WidgetConfig config =
                            new WidgetConfig(nodeId, option.variable, option.type);
                    config.setWidth(option.width);
                    config.setHeight(option.height);
                    onCreated.accept(config);
                })
                .show();
    }
}
