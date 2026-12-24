package com.example.easygraph.ui.widgets;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.example.easygraph.data.local.ReadingStore;
import com.example.easygraph.data.model.MlPrediction;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Rain trend predicted by the ESP32: label, confidence bar and color. */
public class MlPredictionWidget extends LinearLayout implements DashboardWidget {

    private final TextView label;
    private final ProgressBar confidence;
    private final TextView detail;

    public MlPredictionWidget(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setBackgroundColor(Color.WHITE);
        setPadding(24, 16, 24, 16);

        label = new TextView(context);
        label.setTextSize(18);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        addView(label);

        confidence = new ProgressBar(context, null,
                android.R.attr.progressBarStyleHorizontal);
        confidence.setMax(100);
        addView(confidence, new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        detail = new TextView(context);
        detail.setTextColor(Color.DKGRAY);
        addView(detail);
        refresh();
    }

    @Override
    public void refresh() {
        MlPrediction prediction = ReadingStore.get().getPrediction();
        if (prediction == null) {
            label.setText("Rain trend: no data yet");
            label.setTextColor(Color.GRAY);
            confidence.setProgress(0);
            detail.setText("");
            return;
        }

        int percent = (int) Math.round(prediction.getProbability() * 100);
        String name;
        int color;
        switch (prediction.getLabel()) {
            case "estable":
                name = "Stable";
                color = Color.parseColor("#2E7D32");
                break;
            case "empeora":
                name = "Getting worse";
                color = Color.parseColor("#F9A825");
                break;
            case "lluvia_proxima":
                name = "Rain coming";
                color = Color.parseColor("#1565C0");
                break;
            default:
                name = prediction.getLabel(); // unknown class: show it as received
                color = Color.GRAY;
                break;
        }

        label.setText(name);
        label.setTextColor(color);
        confidence.setProgress(percent);
        confidence.setProgressTintList(ColorStateList.valueOf(color));
        detail.setText("Confidence " + percent + "% · received "
                + new SimpleDateFormat("HH:mm", Locale.getDefault())
                .format(new Date(ReadingStore.get().getPredictionTime())));
    }
}
