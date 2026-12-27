package com.example.easygraph.ui.settings;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.example.easygraph.data.model.WidgetConfig;
import com.example.easygraph.ui.widgets.ColorableWidget;
import com.google.android.material.bottomsheet.BottomSheetDialog;

/** Customization menu of one widget. Style (step 48) goes here too. */
public class WidgetStyleBottomSheet {

    private static final String[] COLORS = {
            "#2196F3", "#2E7D32", "#F9A825", "#C62828", "#6A1B9A", "#00838F"
    };

    public static void show(Context context, WidgetConfig config, View widget) {
        BottomSheetDialog dialog = new BottomSheetDialog(context);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(20 * context.getResources().getDisplayMetrics().density);
        content.setPadding(padding, padding, padding, padding);

        TextView title = text(context, "Node " + config.getNodeId()
                + " · " + config.getVariable() + " (" + config.getType() + ")", 18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        content.addView(title);

        if (widget instanceof ColorableWidget) {
            content.addView(text(context, "Color", 16));
            content.addView(colorRow(context, config, (ColorableWidget) widget, dialog));
        } else {
            content.addView(text(context, "Color: not available for this widget", 16));
        }
        content.addView(text(context, "Style: available soon", 16));

        dialog.setContentView(content);
        dialog.show();
    }

    /** One circle per color; the current one is marked. */
    private static LinearLayout colorRow(Context context, WidgetConfig config,
                                         ColorableWidget widget, BottomSheetDialog dialog) {
        LinearLayout row = new LinearLayout(context);
        float density = context.getResources().getDisplayMetrics().density;
        int size = Math.round(40 * density);
        for (String hex : COLORS) {
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(Color.parseColor(hex));
            if (hex.equalsIgnoreCase(config.getColor())) {
                circle.setStroke(Math.round(4 * density), Color.LTGRAY);
            }
            View swatch = new View(context);
            swatch.setBackground(circle);
            swatch.setOnClickListener(v -> {
                config.setColor(hex);
                widget.setAccentColor(hex);
                dialog.dismiss();
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
            params.setMarginEnd(Math.round(12 * density));
            row.addView(swatch, params);
        }
        return row;
    }

    private static TextView text(Context context, String value, int size) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setPadding(0, 12, 0, 12);
        return view;
    }
}
