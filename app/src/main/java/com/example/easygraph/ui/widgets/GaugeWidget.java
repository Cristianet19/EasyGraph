package com.example.easygraph.ui.widgets;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import com.example.easygraph.data.local.ReadingStore;
import com.example.easygraph.data.model.SensorReading;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Radial gauge with a big number for the latest value of one variable. */
public class GaugeWidget extends View
        implements DashboardWidget, ColorableWidget {

    private static final float START_ANGLE = 150f;
    private static final float SWEEP_ANGLE = 240f;

    private final int nodeId;
    private final String variable;
    private int color;
    private final float min;
    private final float max;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arc = new RectF();
    private SensorReading last; // null = no data yet

    public GaugeWidget(Context context, int nodeId, String variableList, String hexColor) {
        super(context);
        this.nodeId = nodeId;
        this.variable = variableList.split(",")[0].trim();
        this.color = Color.parseColor(hexColor);

        // Scale of each variable
        switch (variable) {
            case "temperatura":
            case "temperature":
                min = -10;
                max = 50;
                break;
            case "presion":
                min = 950;
                max = 1050;
                break;
            case "ph":
                min = 0;
                max = 14;
                break;
            case "tds":
                min = 0;
                max = 1000;
                break;
            case "turbidity":
                min = 0;
                max = 3000; // relative value: adjust it to your sensor
                break;
            default: // humidity (%)
                min = 0;
                max = 100;
                break;
        }
        setBackgroundColor(Color.WHITE);
        refresh();
    }

    @Override
    public void setAccentColor(String hexColor) {
        color = Color.parseColor(hexColor);
        invalidate();
    }

    @Override
    public void refresh() {
        List<SensorReading> history = ReadingStore.get().history(nodeId, variable);
        last = history.isEmpty() ? null : history.get(history.size() - 1);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        float stroke = height * 0.08f;
        float radius = Math.min(width / 2f, height * 0.5f) - stroke;
        float cx = width / 2f;
        float cy = height * 0.52f;
        arc.set(cx - radius, cy - radius, cx + radius, cy + radius);

        boolean stale = last != null
                && ReadingStore.get().isStale(nodeId, last.getTimestamp());

        // background arc
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(stroke);
        paint.setColor(Color.LTGRAY);
        canvas.drawArc(arc, START_ANGLE, SWEEP_ANGLE, false, paint);

        // value arc
        if (last != null) {
            float fraction = ((float) last.getValue() - min) / (max - min);
            fraction = Math.max(0f, Math.min(1f, fraction));
            paint.setColor(stale ? Color.GRAY : color);
            canvas.drawArc(arc, START_ANGLE, SWEEP_ANGLE * fraction, false, paint);
        }

        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);

        paint.setColor(Color.DKGRAY);
        paint.setTextSize(height * 0.11f);
        canvas.drawText(variable, cx, height * 0.12f + stroke / 2, paint);

        paint.setColor(stale ? Color.GRAY : Color.BLACK);
        paint.setTextSize(height * 0.2f);
        String value = last == null ? "--"
                : String.format(Locale.getDefault(), "%.1f", last.getValue());
        canvas.drawText(value, cx, cy + height * 0.05f, paint);

        paint.setTextSize(height * 0.1f);
        if (last != null) {
            canvas.drawText(last.getUnit(), cx, cy + height * 0.18f, paint);
            String time = new SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                    .format(new Date(last.getTimestamp()));
            canvas.drawText(stale ? time + " (stale)" : time, cx, height * 0.95f, paint);
            postInvalidateDelayed(5000); // so it turns gray even without new data
        }
    }
}
