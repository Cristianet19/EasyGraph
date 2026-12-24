package com.example.easygraph.ui.widgets;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import com.example.easygraph.data.local.ReadingStore;
import com.example.easygraph.data.model.ForecastDay;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 7-day forecast: icon, max/min, rain probability and time of the last update. */
public class ForecastWidget extends LinearLayout implements DashboardWidget {

    private final TextView title;
    private final TableLayout table;

    public ForecastWidget(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setBackgroundColor(Color.WHITE);
        setPadding(12, 12, 12, 12);

        title = cell("");
        title.setTypeface(Typeface.DEFAULT_BOLD);
        addView(title);

        table = new TableLayout(context);
        table.setStretchAllColumns(true);
        addView(table);
        refresh();
    }

    @Override
    public void refresh() {
        List<ForecastDay> days = ReadingStore.get().getForecast();
        long time = ReadingStore.get().getForecastTime();
        table.removeAllViews();

        if (days.isEmpty()) {
            title.setText("Forecast: no data yet");
            return;
        }
        title.setText("Forecast · updated "
                + new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(time)));

        for (ForecastDay day : days) {
            TableRow row = new TableRow(getContext());
            String date = day.getDate().length() >= 10
                    ? day.getDate().substring(5) : day.getDate();
            row.addView(cell(date));
            row.addView(cell(icon(day.getWeatherCode())));
            row.addView(cell(temperature(day.getMaxTemp()) + " / "
                    + temperature(day.getMinTemp())));
            row.addView(cell("💧 " + day.getRainProbability() + "%"));
            table.addView(row);
        }
    }

    private TextView cell(String text) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextSize(13);
        view.setTextColor(Color.BLACK);
        return view;
    }

    private static String temperature(double value) {
        return Double.isNaN(value) ? "--" : String.format(Locale.getDefault(), "%.0f°", value);
    }

    /** WMO weather codes used by Open-Meteo. */
    private static String icon(int code) {
        if (code == 0) return "☀️";
        if (code == 1 || code == 2) return "⛅";
        if (code == 3) return "☁️";
        if (code == 45 || code == 48) return "🌫️";
        if (code >= 51 && code <= 67) return "🌧️";
        if (code >= 71 && code <= 77) return "❄️";
        if (code >= 80 && code <= 82) return "🌦️";
        if (code == 85 || code == 86) return "❄️";
        if (code >= 95) return "⛈️";
        return "?";
    }
}
