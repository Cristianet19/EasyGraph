package com.example.easygraph.ui.canvas;

import com.example.easygraph.data.model.WidgetConfig;
import com.example.easygraph.data.model.WidgetConfig.WidgetType;

import java.util.ArrayList;
import java.util.List;

/** Dashboard shown on the first start (spec section 5.2). Sizes in dp. */
public class DefaultLayout {

    private static final int GAP = 10;

    /** Cards are sized to fit the given screen width. */
    public static List<WidgetConfig> create(int screenWidthDp) {
        int full = screenWidthDp - 2 * GAP;
        int half = (full - GAP) / 2;
        int right = 2 * GAP + half; // x of the right column

        List<WidgetConfig> widgets = new ArrayList<>();

        // Top: status of both nodes side by side
        widgets.add(card(1, "status", WidgetType.STATUS, GAP, 10, half, 100));
        widgets.add(card(2, "status", WidgetType.STATUS, right, 10, half, 100));

        // Upper center: node 2 gauges next to the rain prediction
        widgets.add(card(2, "temperatura", WidgetType.GAUGE, GAP, 120, half, 120));
        widgets.add(card(2, "humedad", WidgetType.GAUGE, right, 120, half, 120));
        widgets.add(card(2, "presion", WidgetType.GAUGE, GAP, 250, half, 120));
        widgets.add(card(2, "prediccion", WidgetType.ML, right, 250, half, 120));

        // Center: history lines. pH and TDS go apart because their scales differ
        widgets.add(card(1, "ph", WidgetType.LINE, GAP, 380, full, 150));
        widgets.add(card(1, "tds", WidgetType.LINE, GAP, 540, full, 150));
        widgets.add(card(2, "presion", WidgetType.LINE, GAP, 700, full, 150));

        // Bottom: forecast, traffic and both control panels
        widgets.add(card(2, "pronostico", WidgetType.FORECAST, GAP, 860, full, 230));
        widgets.add(card(2, "trafico", WidgetType.TRAFFIC, GAP, 1100, full, 280));
        widgets.add(card(1, "control", WidgetType.CONTROL, GAP, 1390, full, 110));
        widgets.add(card(2, "control", WidgetType.CONTROL, GAP, 1510, full, 230));
        return widgets;
    }

    private static WidgetConfig card(int nodeId, String variable, WidgetType type,
                                     float x, float y, int width, int height) {
        WidgetConfig config = new WidgetConfig(nodeId, variable, type);
        config.setX(x);
        config.setY(y);
        config.setWidth(width);
        config.setHeight(height);
        return config;
    }
}
