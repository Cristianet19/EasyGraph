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
        DraggableWidgetContainer container =
                new DraggableWidgetContainer(getContext(), view, config);
        LayoutParams params = new LayoutParams(
                Math.round(toPx(config.getWidth())),
                Math.round(toPx(config.getHeight())));
        container.setTag(config.getId()); // to find its config later (menu)
        addView(container, params);
        container.setX(toPx(config.getX()));
        container.setY(toPx(config.getY()));
    }

    /** Locks or unlocks dragging on every card. */
    public void setEditing(boolean editing) {
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child instanceof DraggableWidgetContainer) {
                ((DraggableWidgetContainer) child).setEditing(editing);
            }
        }
    }

    private float toPx(float dp) {
        return dp * getResources().getDisplayMetrics().density;
    }
}

