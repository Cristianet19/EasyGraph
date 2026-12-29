package com.example.easygraph.ui.canvas;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.example.easygraph.R;
import com.example.easygraph.data.model.ChartCatalog;
import com.example.easygraph.data.model.TopicRef;
import com.example.easygraph.data.parser.JsonFields;
import com.example.easygraph.data.parser.MeteoRoadParser;
import com.example.easygraph.data.parser.PayloadSchema;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** The two small windows used to add a widget: choose its kind, then its options. */
class WidgetDialogs {

    private static final int[] COLORS = {
            0xFFFFFFFF, 0xFFF1F3F4, 0xFF202124, 0xFF78866B, 0xFF188038,
            0xFF1A73E8, 0xFFD93025, 0xFFE8710A, 0xFFF9AB00
    };

    private final Activity activity;
    private final int deviceId;
    private final String topic;
    private final PayloadSchema schema;     // what the topic carries: filters the charts
    private final Consumer<TopicRef> onAdd; // receives the new or edited widget
    private TopicRef editing;               // null while creating a widget

    WidgetDialogs(Activity activity, int deviceId, String topic, PayloadSchema schema,
                  Consumer<TopicRef> onAdd) {
        this.activity = activity;
        this.deviceId = deviceId;
        this.topic = topic;
        this.schema = schema;
        this.onAdd = onAdd;
    }

    /** First window: button, label or chart, each with a small preview. */
    void chooseKind() {
        LinearLayout row = new LinearLayout(activity);
        row.setPadding(dp(12), dp(16), dp(12), dp(8));
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(topic)
                .setView(row)
                .setNegativeButton(R.string.cancel, null)
                .create();

        TextView button = sample("ON", Color.WHITE, 0xFF78866B, 24);
        TextView label = sample("23.5", 0xFF202124, 0xFFF1F3F4, 4);
        ImageView chart = new ImageView(activity);
        chart.setImageResource(R.drawable.ic_logo); // the logo is a small chart

        boolean chartFits = !ChartCatalog.optionsFor(schema).isEmpty();
        addTile(row, dialog, button, R.string.kind_button, TopicRef.Kind.BUTTON, true);
        addTile(row, dialog, label, R.string.kind_label, TopicRef.Kind.LABEL, true);
        addTile(row, dialog, chart, R.string.kind_chart, TopicRef.Kind.CHART, chartFits);
        show(dialog);
    }

    private TextView sample(String content, int textColor, int backgroundColor, int radius) {
        TextView view = new TextView(activity);
        view.setText(content);
        view.setTextColor(textColor);
        view.setGravity(Gravity.CENTER);
        view.setBackground(rounded(backgroundColor, radius));
        return view;
    }

    private void addTile(LinearLayout row, AlertDialog dialog, View preview,
                         int caption, TopicRef.Kind kind, boolean enabled) {
        LinearLayout tile = new LinearLayout(activity);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(dp(4), dp(8), dp(4), dp(8));
        tile.addView(preview, new LinearLayout.LayoutParams(dp(64), dp(48)));
        TextView text = text(activity.getString(caption));
        text.setGravity(Gravity.CENTER);
        tile.addView(text);
        tile.setAlpha(enabled ? 1f : 0.4f); // a chart that cannot read the topic is greyed out
        tile.setOnClickListener(v -> {
            if (!enabled) {
                Toast.makeText(activity, R.string.no_chart_for_topic, Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            configure(kind);
        });
        row.addView(tile, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
    }

    /** Opens the options of an existing widget, filled with its current values. */
    void edit(TopicRef ref) {
        editing = ref;
        configure(ref.getKind());
    }

    /** Second window: the options of the chosen kind. */
    private void configure(TopicRef.Kind kind) {
        TopicRef ref = editing != null ? editing : new TopicRef(deviceId, topic, kind);
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(24), dp(8), dp(24), 0);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);

        List<EditText> fields = new ArrayList<>();
        Spinner chartType = new Spinner(activity);
        Spinner fieldSpinner = new Spinner(activity);
        CheckBox retain = new CheckBox(activity);
        List<ChartCatalog.Option> options = new ArrayList<>(ChartCatalog.optionsFor(schema));
        List<String> fieldChoices = new ArrayList<>(ChartCatalog.fieldChoices(schema));
        int title;

        if (kind == TopicRef.Kind.CHART) {
            title = R.string.kind_chart;

            // only the charts that can read this topic; an old widget keeps its own type
            if (editing != null && !hasType(options, ref.getChartType())) {
                options.add(0, ChartCatalog.optionOf(ref.getChartType()));
            }
            String savedField = ref.getField() != null
                    ? ref.getField() : JsonFields.fieldOf(ref.getTopic());
            if (savedField != null && !fieldChoices.contains(savedField)) {
                fieldChoices.add(0, savedField);
            }
            String[] labels = new String[options.size()];
            for (int i = 0; i < labels.length; i++) {
                labels[i] = options.get(i).label;
            }
            form.addView(text(activity.getString(R.string.chart_type)));
            chartType.setAdapter(spinnerAdapter(labels));
            chartType.setSelection(editing != null ? indexOfType(options, ref.getChartType()) : 0);
            form.addView(chartType);

            // the numeric field of the JSON, only for the charts that read one
            LinearLayout fieldBox = new LinearLayout(activity);
            fieldBox.setOrientation(LinearLayout.VERTICAL);
            fieldBox.addView(text(activity.getString(R.string.chart_field)));
            fieldSpinner.setAdapter(spinnerAdapter(fieldChoices.toArray(new String[0])));
            fieldSpinner.setSelection(Math.max(0, fieldChoices.indexOf(savedField)));
            fieldBox.addView(fieldSpinner);
            form.addView(fieldBox);

            // the range, only for the charts that need it
            LinearLayout rangeBox = new LinearLayout(activity);
            rangeBox.setOrientation(LinearLayout.VERTICAL);
            form.addView(rangeBox);
            double[] range = editing != null
                    ? new double[]{ref.getMin(), ref.getMax()}
                    : ChartCatalog.defaultRange(schema, fieldChoices.isEmpty() ? null
                                                        : fieldChoices.get(fieldSpinner.getSelectedItemPosition()));
            fields.add(field(rangeBox, R.string.range_min, plain(range[0]), true));
            fields.add(field(rangeBox, R.string.range_max, plain(range[1]), true));

            Runnable showParts = () -> {
                ChartCatalog.Option option = options.get(chartType.getSelectedItemPosition());
                fieldBox.setVisibility(option.needsField && fieldChoices.size() > 1
                        ? View.VISIBLE : View.GONE);
                rangeBox.setVisibility(option.usesRange ? View.VISIBLE : View.GONE);
            };
            showParts.run();

            // a new field gets a range that fits its value (rssi -76 -> -200..0)
            fieldSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                private int last = fieldSpinner.getSelectedItemPosition();

                @Override
                public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    if (position == last) {
                        return; // the first call, or the same field
                    }
                    last = position;
                    double[] fit = ChartCatalog.defaultRange(schema, fieldChoices.get(position));
                    fields.get(0).setText(plain(fit[0]));
                    fields.get(1).setText(plain(fit[1]));
                }

                @Override
                public void onNothingSelected(AdapterView<?> parent) { }
            });
            chartType.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    showParts.run();
                }

                @Override
                public void onNothingSelected(AdapterView<?> parent) { }
            });
        } else {
            title = kind == TopicRef.Kind.BUTTON ? R.string.kind_button : R.string.kind_label;
            TextView preview = sample(kind == TopicRef.Kind.BUTTON ? "ON" : "23.5",
                    ref.getTextColor(), ref.getBackgroundColor(), 12);
            preview.setTextSize(20);
            form.addView(preview, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(56)));

            if (kind == TopicRef.Kind.BUTTON) {
                EditText buttonText = field(form, R.string.button_text, editing != null
                        ? ref.getButtonText()
                        : topic.substring(topic.lastIndexOf('/') + 1), false);
                fields.add(buttonText);
                fields.add(field(form, R.string.button_message,
                        editing != null ? ref.getMessage() : "1", false));
                fields.add(field(form, R.string.button_topic, JsonFields.baseTopic(topic), false));
                // the mode is read by a node that sleeps: the broker must keep it for it
                retain.setText(R.string.button_retain);
                retain.setChecked(editing != null ? ref.isRetain()
                        : MeteoRoadParser.VAR_MODE.equals(MeteoRoadParser.variableOf(topic)));
                form.addView(retain);
            }

            addColors(form, R.string.background_color, ref.getBackgroundColor(), color -> {
                ref.setBackgroundColor(color);
                preview.setBackground(rounded(color, 12));
            });
            addColors(form, R.string.text_color, ref.getTextColor(), color -> {
                ref.setTextColor(color);
                preview.setTextColor(color);
            });
        }

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(scroll)
                .setNegativeButton(editing == null ? R.string.back : R.string.cancel,
                        (d, which) -> {
                            if (editing == null) {
                                chooseKind();
                            }
                        })
                // set below, so it can stay open
                .setPositiveButton(editing == null ? R.string.add : R.string.save, null)
                .create();
        show(dialog);

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (kind == TopicRef.Kind.CHART) {
                ChartCatalog.Option option = options.get(chartType.getSelectedItemPosition());
                if (option.usesRange) {
                    Double min = number(fields.get(0));
                    Double max = number(fields.get(1));
                    if (min == null || max == null) {
                        return;
                    }
                    if (max <= min) {
                        fields.get(1).setError(activity.getString(R.string.range_error));
                        return;
                    }
                    ref.setRange(min, max);
                }
                String chosen = option.needsField && !fieldChoices.isEmpty()
                        ? fieldChoices.get(fieldSpinner.getSelectedItemPosition()) : null;
                // the topic stays clean, the field goes apart ("topic" + "up")
                ref.setTopic(JsonFields.baseTopic(ref.getTopic()));
                ref.setField(chosen);
                ref.setChartType(option.type);
            } else if (kind == TopicRef.Kind.BUTTON) {
                for (EditText field : fields) {
                    if (field.getText().toString().trim().isEmpty()) {
                        field.setError("Required");
                        return;
                    }
                }
                String target = fields.get(2).getText().toString().trim();
                if (target.contains("#") || target.contains("+")) {
                    fields.get(2).setError("No wildcards");
                    return;
                }
                ref.setButtonText(fields.get(0).getText().toString().trim());
                ref.setMessage(fields.get(1).getText().toString().trim());
                ref.setRetain(retain.isChecked());
                ref.setTopic(target);
            }
            onAdd.accept(ref);
            dialog.dismiss();
        });
    }

    private ArrayAdapter<String> spinnerAdapter(String[] items) {
        ArrayAdapter<String> adapter =
                new ArrayAdapter<>(activity, android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return adapter;
    }

    private static boolean hasType(List<ChartCatalog.Option> options, TopicRef.ChartType type) {
        return indexOfType(options, type) >= 0;
    }

    private static int indexOfType(List<ChartCatalog.Option> options, TopicRef.ChartType type) {
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).type == type) {
                return i;
            }
        }
        return 0;
    }

    private EditText field(LinearLayout form, int caption, String value, boolean numeric) {
        form.addView(text(activity.getString(caption)));
        EditText field = new EditText(activity);
        field.setSingleLine(true);
        if (numeric) {
            field.setInputType(InputType.TYPE_CLASS_NUMBER
                    | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        }
        field.setText(value);
        form.addView(field);
        return field;
    }

    /** 100.0 is shown as 100. */
    private static String plain(double number) {
        String text = String.valueOf(number);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }

    private Double number(EditText field) {
        try {
            return Double.parseDouble(field.getText().toString().trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            field.setError("Required");
            return null;
        }
    }

    /** Row of color circles; the chosen one gets a thick border. */
    private void addColors(LinearLayout form, int caption, int current,
                           IntConsumer onChosen) {
        TextView title = text(activity.getString(caption));
        title.setPadding(0, dp(12), 0, dp(4));
        form.addView(title);

        LinearLayout row = new LinearLayout(activity);
        for (int color : COLORS) {
            View circle = new View(activity);
            circle.setBackground(circle(color, color == current));
            circle.setOnClickListener(v -> {
                for (int i = 0; i < row.getChildCount(); i++) {
                    row.getChildAt(i).setBackground(circle(COLORS[i], COLORS[i] == color));
                }
                onChosen.accept(color);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(36), dp(36));
            params.setMarginEnd(dp(8));
            row.addView(circle, params);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.addView(row);
        form.addView(scroll);
    }

    private GradientDrawable circle(int color, boolean selected) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(color);
        shape.setStroke(dp(selected ? 4 : 1), selected ? 0xFF8AB4F8 : 0xFFDADCE0);
        return shape;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(1), 0xFFDADCE0);
        return shape;
    }

    private void show(AlertDialog dialog) {
        dialog.show();
        dialog.getWindow().setBackgroundDrawable(rounded(Color.WHITE, 16));
    }

    private TextView text(String content) {
        TextView view = new TextView(activity);
        view.setText(content);
        view.setTextColor(0xFF5F6368);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
