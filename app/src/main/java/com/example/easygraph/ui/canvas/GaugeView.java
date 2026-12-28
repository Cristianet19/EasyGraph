package com.example.easygraph.ui.canvas;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Half circle that fills according to the value, between min and max. */
class GaugeView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arc = new RectF();
    private final double min;
    private final double max;
    private Double value; // null = no data yet

    GaugeView(Context context, double min, double max) {
        super(context);
        this.min = min;
        this.max = max;
    }

    void setValue(Double value) {
        this.value = value;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float stroke = getHeight() * 0.12f;
        float radius = Math.min(getWidth() / 2f, getHeight() * 0.8f) - stroke;
        float cx = getWidth() / 2f;
        float cy = getHeight() * 0.82f;
        arc.set(cx - radius, cy - radius, cx + radius, cy + radius);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setColor(Color.parseColor("#DADCE0"));
        canvas.drawArc(arc, 180, 180, false, paint);
        if (value != null) {
            double fraction = Math.max(0, Math.min(1, (value - min) / (max - min)));
            paint.setColor(Color.parseColor("#78866B"));
            canvas.drawArc(arc, 180, (float) (180 * fraction), false, paint);
        }

        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(Color.parseColor("#202124"));
        paint.setTextSize(getHeight() * 0.2f);
        canvas.drawText(value == null ? "--" : String.valueOf(value), cx, cy, paint);

        paint.setColor(Color.parseColor("#5F6368"));
        paint.setTextSize(getHeight() * 0.09f);
        canvas.drawText(String.valueOf(min), cx - radius, getHeight() * 0.95f, paint);
        canvas.drawText(String.valueOf(max), cx + radius, getHeight() * 0.95f, paint);
    }
}
