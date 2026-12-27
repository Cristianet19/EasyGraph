package com.example.easygraph.ui.canvas;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.example.easygraph.data.model.WidgetConfig;
import com.example.easygraph.ui.settings.WidgetStyleBottomSheet;

/** Wraps one widget and lets the user drag it around the canvas. */
public class DraggableWidgetContainer extends FrameLayout {

    private final WidgetConfig config;
    private final View widget;
    private boolean editing = false; // locked by default
    private final TextView settingsButton;
    private boolean dragging; // the current gesture belongs to the container

    // Distance between the finger and the card corner when the drag starts
    private float offsetX;
    private float offsetY;

    public DraggableWidgetContainer(Context context, View widget, WidgetConfig config) {
        super(context);
        this.config = config;
        this.widget = widget;
        addView(widget, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        settingsButton = createSettingsButton();
    }

    /** Gear in the top right corner, only visible in edit mode. */
    private TextView createSettingsButton() {
        float density = getResources().getDisplayMetrics().density;
        TextView button = new TextView(getContext());
        button.setText("\u2699"); // gear
        button.setTextSize(20);
        button.setTextColor(Color.WHITE);
        button.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Color.DKGRAY);
        button.setBackground(circle);
        button.setElevation(8 * density); // above Material buttons
        button.setVisibility(GONE);
        button.setOnClickListener(v -> WidgetStyleBottomSheet.show(getContext(), config, widget));

        int size = Math.round(36 * density);
        addView(button, new LayoutParams(size, size, Gravity.TOP | Gravity.END));
        return button;
    }

    public void setEditing(boolean editing) {
        this.editing = editing;
        settingsButton.setVisibility(editing ? VISIBLE : GONE);
    }

    /** In edit mode the container takes the touch, except on the settings button. */
    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        // decided when the finger goes down and kept for the whole gesture
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            dragging = editing && !isOnSettingsButton(event);
        }
        return dragging;
    }

    private boolean isOnSettingsButton(MotionEvent event) {
        return event.getX() >= settingsButton.getLeft()
                && event.getY() <= settingsButton.getBottom();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!editing) {
            return super.onTouchEvent(event);
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // keep the ScrollView from stealing the gesture
                getParent().requestDisallowInterceptTouchEvent(true);
                offsetX = event.getRawX() - getX();
                offsetY = event.getRawY() - getY();
                bringToFront();
                return true;
            case MotionEvent.ACTION_MOVE:
                View canvas = (View) getParent();
                setX(clamp(event.getRawX() - offsetX, canvas.getWidth() - getWidth()));
                setY(clamp(event.getRawY() - offsetY, canvas.getHeight() - getHeight()));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float density = getResources().getDisplayMetrics().density;
                config.setX(getX() / density);
                config.setY(getY() / density);
                return true;
            default:
                return true;
        }
    }

    /** Keeps a coordinate between 0 and max. */
    private float clamp(float value, float max) {
        return Math.max(0, Math.min(value, max));
    }
}
