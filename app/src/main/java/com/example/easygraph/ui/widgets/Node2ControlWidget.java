package com.example.easygraph.ui.widgets;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.SwitchCompat;

import com.example.easygraph.data.local.ReadingStore;
import com.example.easygraph.data.network.CommandCenter;

/** Card with the remote commands of node 2: OLED page, power mode and publish interval. */
public class Node2ControlWidget extends LinearLayout implements DashboardWidget {

    private static final int MIN_INTERVAL_S = 5;
    private static final int MAX_INTERVAL_S = 300;
    private static final int DEFAULT_INTERVAL_S = 10;

    private final SwitchCompat savingSwitch;
    private boolean knownSaving; // last mode received from the broker

    public Node2ControlWidget(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setBackgroundColor(Color.WHITE);
        setPadding(12, 12, 12, 12);

        TextView title = text("MeteoRoad controls");
        title.setTypeface(Typeface.DEFAULT_BOLD);
        addView(title);

        // OLED page selector
        addView(text("OLED page"));
        LinearLayout pages = new LinearLayout(context);
        for (int page = 0; page <= 3; page++) {
            pages.addView(pageButton(page), new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        }
        addView(pages);

        // Power mode switch
        savingSwitch = new SwitchCompat(context);
        savingSwitch.setText("Power saving");
        savingSwitch.setTextColor(Color.BLACK);
        knownSaving = ReadingStore.get().isNode2EnergySaving();
        savingSwitch.setChecked(knownSaving);
        savingSwitch.setOnCheckedChangeListener((view, checked) -> {
            // ignore changes made by code
            if (view.isPressed() && !send("cmd/modo", checked ? "ahorro" : "normal", true)) {
                savingSwitch.setChecked(!checked);
            }
        });
        addView(savingSwitch);

        // Publish interval: sent only when the finger is released
        TextView intervalLabel = text(intervalText(DEFAULT_INTERVAL_S));
        addView(intervalLabel);
        SeekBar slider = new SeekBar(context);
        slider.setMin(MIN_INTERVAL_S);
        slider.setMax(MAX_INTERVAL_S);
        slider.setProgress(DEFAULT_INTERVAL_S);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                intervalLabel.setText(intervalText(progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                send("cmd/intervalo", String.valueOf(bar.getProgress()), true);
            }
        });
        addView(slider, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    @Override
    public void refresh() {
        boolean saving = ReadingStore.get().isNode2EnergySaving();
        if (saving != knownSaving) {
            knownSaving = saving;
            savingSwitch.setChecked(saving);
        }
    }

    private Button pageButton(int page) {
        Button button = new Button(getContext());
        button.setText(String.valueOf(page));
        button.setOnClickListener(v -> send("cmd/display", String.valueOf(page), false));
        return button;
    }

    private TextView text(String value) {
        TextView view = new TextView(getContext());
        view.setText(value);
        view.setTextColor(Color.BLACK);
        return view;
    }

    private String intervalText(int seconds) {
        return "Publish interval: " + seconds + " s";
    }

    private boolean send(String subTopic, String value, boolean retain) {
        boolean sent = CommandCenter.get().sendNode2(subTopic, value, retain);
        String message = sent ? "Sent: " + value : "Connect node 2 first";
        Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
        return sent;
    }
}
