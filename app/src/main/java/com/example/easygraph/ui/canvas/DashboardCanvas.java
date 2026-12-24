package com.example.easygraph.ui.canvas;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;

import com.example.easygraph.data.model.WidgetConfig;

/**
 * Free-position canvas: every widget is placed at its own (x, y).
 * WidgetConfig stores x, y, width and height in dp, so a saved layout
 * looks the same on screens with different density.
 */
public class DashboardCanvas extends FrameLayout {

    public DashboardCanvas(Context context) {
        super(context);
    }

    public DashboardCanvas(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void addWidget(View view, WidgetConfig config) {
        LayoutParams params = new LayoutParams(
                Math.round(toPx(config.getWidth())),
                Math.round(toPx(config.getHeight())));
        view.setTag(config.getId()); // to find its config later (drag, menu)
        addView(view, params);
        view.setX(toPx(config.getX()));
        view.setY(toPx(config.getY()));
    }

    private float toPx(float dp) {
        return dp * getResources().getDisplayMetrics().density;
    }
}

