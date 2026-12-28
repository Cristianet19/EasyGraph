package com.example.easygraph.ui.canvas;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import com.example.easygraph.data.model.TopicRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds one widget at its own position and size. In edit mode, dragging the card
 * moves it and dragging the dot in the bottom right corner resizes it.
 */
class WidgetFrame extends FrameLayout {

    private static final int MIN_WIDTH = 140;  // dp
    private static final int MIN_HEIGHT = 110; // dp
    private static final int HANDLE_TOUCH = 44; // dp, touch area of the corner
    private static final int GRID = 8;          // dp, helps to align the cards
    private static final int BLUE = Color.parseColor("#1A73E8");

    private final TopicRef ref;
    private final Runnable onChanged;
    private final boolean editing;
    private final List<View> buttons = new ArrayList<>(); // keep receiving their taps
    private boolean dragging;
    private boolean resizing;
    private boolean moved;
    private float downX;
    private float downY;
    private int startLeft;
    private int startTop;
    private int startWidth;
    private int startHeight;

    WidgetFrame(Context context, View card, TopicRef ref, boolean editing, Runnable onChanged) {
        super(context);
        this.ref = ref;
        this.editing = editing;
        this.onChanged = onChanged;
        addView(card, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        if (editing) {
            addSelection();
        }
    }

    void keepTappable(View button) {
        buttons.add(button);
    }

    /** Blue border and resize dot, like a selected image in a text editor. */
    private void addSelection() {
        GradientDrawable border = new GradientDrawable();
        border.setColor(Color.TRANSPARENT);
        border.setCornerRadius(dp(12));
        border.setStroke(dp(2), BLUE);
        setForeground(border);

        View handle = new View(getContext());
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(BLUE);
        dot.setStroke(dp(2), Color.WHITE);
        handle.setBackground(dot);
        handle.setElevation(dp(8)); // above the content of the card
        LayoutParams params = new LayoutParams(dp(20), dp(20), Gravity.BOTTOM | Gravity.END);
        params.setMargins(0, 0, dp(3), dp(3));
        addView(handle, params);
    }

    /** In edit mode the frame takes every touch, except on its buttons. */
    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        // decided when the finger goes down and kept for the whole gesture
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            dragging = editing && !isOnButton(event);
        }
        return dragging;
    }

    private boolean isOnButton(MotionEvent event) {
        for (View button : buttons) {
            Rect area = new Rect(0, 0, button.getWidth(), button.getHeight());
            offsetDescendantRectToMyCoords(button, area);
            if (area.contains((int) event.getX(), (int) event.getY())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!editing) {
            return super.onTouchEvent(event);
        }
        LayoutParams params = (LayoutParams) getLayoutParams();
        View canvas = (View) getParent();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // keep the ScrollView and the side panel from stealing the gesture
                canvas.getParent().requestDisallowInterceptTouchEvent(true);
                resizing = event.getX() > getWidth() - dp(HANDLE_TOUCH)
                        && event.getY() > getHeight() - dp(HANDLE_TOUCH);
                moved = false;
                downX = event.getRawX();
                downY = event.getRawY();
                startLeft = params.leftMargin;
                startTop = params.topMargin;
                startWidth = getWidth();
                startHeight = getHeight();
                bringToFront();
                return true;
            case MotionEvent.ACTION_MOVE:
                int dx = Math.round(event.getRawX() - downX);
                int dy = Math.round(event.getRawY() - downY);
                moved |= dx != 0 || dy != 0;
                int available = canvas.getWidth()
                        - canvas.getPaddingLeft() - canvas.getPaddingRight();
                if (resizing) {
                    params.width = clamp(startWidth + dx, dp(MIN_WIDTH), available - startLeft);
                    params.height = Math.max(dp(MIN_HEIGHT), startHeight + dy);
                } else {
                    params.leftMargin = clamp(startLeft + dx, 0, available - params.width);
                    params.topMargin = Math.max(0, startTop + dy);
                }
                setLayoutParams(params); // the canvas grows with its lowest card
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (moved) {
                    save(params, canvas);
                }
                return true;
            default:
                return true;
        }
    }

    /** Snaps to the grid and stores the result in dp. */
    private void save(LayoutParams params, View canvas) {
        int available = canvas.getWidth() - canvas.getPaddingLeft() - canvas.getPaddingRight();
        if (resizing) {
            params.width = clamp(snap(params.width), dp(MIN_WIDTH), available - params.leftMargin);
            params.height = Math.max(dp(MIN_HEIGHT), snap(params.height));
        } else {
            params.leftMargin = clamp(snap(params.leftMargin), 0, available - params.width);
            params.topMargin = snap(params.topMargin);
        }
        setLayoutParams(params);
        float density = getResources().getDisplayMetrics().density;
        ref.setBounds(params.leftMargin / density, params.topMargin / density,
                params.width / density, params.height / density);
        onChanged.run();
    }

    private int snap(int pixels) {
        return Math.round((float) pixels / dp(GRID)) * dp(GRID);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
