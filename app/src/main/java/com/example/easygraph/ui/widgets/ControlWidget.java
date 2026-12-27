package com.example.easygraph.ui.widgets;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.example.easygraph.data.network.CommandCenter;

/** Card with the remote commands of node 1. */
public class ControlWidget extends LinearLayout {

    public ControlWidget(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setBackgroundColor(Color.WHITE);
        setPadding(12, 12, 12, 12);

        TextView title = new TextView(context);
        title.setText("Water node controls");
        title.setTextColor(Color.BLACK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        addView(title);

        LinearLayout row = new LinearLayout(context);
        row.addView(commandButton("Measure now", "sample"), buttonParams());
        row.addView(commandButton("Alert off", "alert_off"), buttonParams());
        addView(row);
    }

    private Button commandButton(String label, String command) {
        Button button = new Button(getContext());
        button.setText(label);
        button.setOnClickListener(v -> send(command));
        return button;
    }

    /** Both buttons share the width equally. */
    private LayoutParams buttonParams() {
        return new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
    }

    private void send(String command) {
        boolean sent = CommandCenter.get().sendNode1(command);
        String message = sent ? "Sent: " + command : "Connect node 1 first";
        Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
    }
}
