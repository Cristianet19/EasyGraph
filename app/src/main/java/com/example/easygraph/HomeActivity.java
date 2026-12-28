package com.example.easygraph;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;

import com.example.easygraph.data.local.DashboardRepository;
import com.example.easygraph.data.local.DeviceRepository;
import com.example.easygraph.data.model.NodeConfig;
import com.example.easygraph.data.model.TopicRef;
import com.example.easygraph.ui.canvas.TopicDashboard;

import java.util.ArrayList;
import java.util.List;

/** Home screen: top bar (logo + tabs), welcome view and the open dashboard. */
public class HomeActivity extends AppCompatActivity {

    private static final String STATE_SELECTED = "selected";
    private static final int NONE = -1; // no tab selected: welcome view
    private static final int DARK = 0xFF202124;
    private static final int GREY = 0xFF5F6368;
    // the first one (0) means "no color"
    private static final int[] DASHBOARD_COLORS = {
            0, 0xFF202124, 0xFF78866B, 0xFF188038, 0xFF1A73E8,
            0xFFD93025, 0xFFE8710A, 0xFFF9AB00, 0xFF8E24AA
    };

    private DashboardRepository repository;
    private DeviceRepository deviceRepository;
    private DrawerLayout drawer;
    private TopicDashboard topicDashboard;
    private ArrayList<String> dashboards; // every dashboard created
    private ArrayList<String> tabs;       // the ones open in the top bar
    private int selectedTab = NONE;

    private View welcomeView;
    private View dashboardView;
    private LinearLayout tabStrip;
    private HorizontalScrollView tabScroll;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        welcomeView = findViewById(R.id.welcomeView);
        dashboardView = findViewById(R.id.dashboardView);
        tabStrip = findViewById(R.id.tabStrip);
        tabScroll = findViewById(R.id.tabScroll);
        repository = new DashboardRepository(this);
        dashboards = repository.loadCreated();
        tabs = repository.loadOpen();
        findViewById(R.id.btnAddTab).setOnClickListener(v -> showDashboardList());
        deviceRepository = new DeviceRepository(this);
        topicDashboard = new TopicDashboard(this, repository, deviceRepository);
        setUpSidePanel();
        findViewById(R.id.btnHome).setOnClickListener(v -> select(NONE));

        findViewById(R.id.btnNewDashboard).setOnClickListener(v -> showDashboardDialog(null));

        findViewById(R.id.btnAddDevice).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));

        // Temporary: long press on the logo opens the old screen, used to connect
        findViewById(R.id.btnHome).setOnLongClickListener(v -> {
            startActivity(new Intent(this, MainActivity.class));
            return true;
        });

        // keep the selected tab if the screen is recreated (e.g. rotation)
        int selected = savedInstanceState == null
                ? NONE : savedInstanceState.getInt(STATE_SELECTED, NONE);
        select(selected < tabs.size() ? selected : NONE);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_SELECTED, selectedTab);
    }

    // connected to the devices only while this screen is visible
    @Override
    protected void onStart() {
        super.onStart();
        topicDashboard.start();
    }

    @Override
    protected void onStop() {
        topicDashboard.stop();
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        drawSidePanel(); // a device may have been added or edited
        select(selectedTab);
    }

    private void setUpSidePanel() {
        drawer = findViewById(R.id.drawer);
        findViewById(R.id.btnPanel).setOnClickListener(v -> {
            drawSidePanel();
            drawer.openDrawer(GravityCompat.END);
        });

        // the system back button closes the panel first
        OnBackPressedCallback closePanel = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                drawer.closeDrawer(GravityCompat.END);
            }
        };
        getOnBackPressedDispatcher().addCallback(this, closePanel);
        drawer.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerOpened(View drawerView) {
                closePanel.setEnabled(true);
            }

            @Override
            public void onDrawerClosed(View drawerView) {
                closePanel.setEnabled(false);
            }
        });
    }

    private void drawSidePanel() {
        LinearLayout dashboardList = findViewById(R.id.listDashboards);
        dashboardList.removeAllViews();
        for (String name : dashboards) {
            addRow(dashboardList, name, repository.loadColor(name),
                    () -> {
                        open(name);
                        drawer.closeDrawer(GravityCompat.END);
                    },
                    () -> showDashboardDialog(name),
                    () -> confirmDelete(name, () -> deleteDashboard(name)));
        }
        if (dashboards.isEmpty()) {
            addEmptyText(dashboardList, R.string.no_dashboards);
        }

        LinearLayout deviceList = findViewById(R.id.listDevices);
        deviceList.removeAllViews();
        for (NodeConfig device : deviceRepository.loadAll()) {
            Runnable edit = () -> startActivity(new Intent(this, SettingsActivity.class)
                    .putExtra(SettingsActivity.EXTRA_DEVICE_ID, device.getId()));
            addRow(deviceList, device.getName(), 0, edit, edit,
                    () -> confirmDelete(device.getName(), () -> {
                        deleteDevice(device.getId());
                    }));
        }
        if (deviceList.getChildCount() == 0) {
            addEmptyText(deviceList, R.string.no_devices);
        }
    }

    /** Name + gear (edit) + x (delete). */
    private void addRow(LinearLayout list, String label, int color,
                        Runnable onClick, Runnable onEdit, Runnable onDelete) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView name = new TextView(this);
        name.setText(label);
        name.setTextSize(16);
        name.setTextColor(color == 0 ? DARK : textOn(color));
        name.setSingleLine(true);
        name.setPadding(0, dp(12), 0, dp(12));
        name.setOnClickListener(v -> onClick.run());
        row.addView(name, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        TextView gear = iconButton("\u2699", R.string.edit, onEdit);
        TextView delete = iconButton("\u00D7", R.string.delete, onDelete);
        row.addView(gear, new LinearLayout.LayoutParams(dp(44), dp(44)));
        row.addView(delete, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (color != 0) {
            GradientDrawable background = new GradientDrawable();
            background.setColor(color);
            background.setCornerRadius(dp(12));
            row.setBackground(background);
            row.setPadding(dp(12), 0, 0, 0);
            params.bottomMargin = dp(6);
            gear.setTextColor(textOn(color));
            delete.setTextColor(textOn(color));
        }
        list.addView(row, params);
    }

    private TextView iconButton(String symbol, int description, Runnable action) {
        TextView button = new TextView(this);
        button.setText(symbol);
        button.setTextSize(22);
        button.setTextColor(Color.parseColor("#5F6368"));
        button.setGravity(Gravity.CENTER);
        button.setContentDescription(getString(description));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private void addEmptyText(LinearLayout list, int message) {
        TextView text = new TextView(this);
        text.setText(message);
        text.setTextColor(Color.parseColor("#5F6368"));
        text.setPadding(0, dp(12), 0, dp(12));
        list.addView(text);
    }

    /** Deleting cannot be undone, so it asks first. */
    private void confirmDelete(String name, Runnable onConfirmed) {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(getString(R.string.delete_question, name))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, which) -> onConfirmed.run())
                .create();
        dialog.show();
        roundWhite(dialog);
    }

    /** Its topics are removed too, because a new device could get the same id. */
    private void deleteDevice(int id) {
        deviceRepository.delete(id);
        for (String name : dashboards) {
            List<TopicRef> topics = repository.loadTopics(name);
            topics.removeIf(ref -> ref.getDeviceId() == id);
            repository.saveTopics(name, topics);
        }
        topicDashboard.start();
        select(selectedTab);
        drawSidePanel();
    }

    private void deleteDashboard(String name) {
        repository.deleteTopics(name);
        dashboards.remove(name);
        repository.saveCreated(dashboards);
        int tab = tabs.indexOf(name);
        if (tab >= 0) {
            close(tab);
        }
        drawSidePanel();
    }

    private void renameDashboard(String oldName, String newName) {
        repository.renameTopics(oldName, newName);
        dashboards.set(dashboards.indexOf(oldName), newName);
        repository.saveCreated(dashboards);
        int tab = tabs.indexOf(oldName);
        if (tab >= 0) {
            tabs.set(tab, newName);
            repository.saveOpen(tabs);
            select(selectedTab);
        }
        drawSidePanel();
    }

    /** Small window that asks for the name. current = null creates a new dashboard. */
    private void showDashboardDialog(String current) {
        View content = getLayoutInflater().inflate(R.layout.dialog_new_dashboard, null);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(content).create();
        EditText name = content.findViewById(R.id.etDashboardName);

        if (current != null) {
            ((TextView) content.findViewById(R.id.tvDialogTitle)).setText(R.string.rename_dashboard);
            ((TextView) content.findViewById(R.id.btnCreate)).setText(R.string.save);
            name.setText(current);
        }

        int[] color = {current == null ? 0 : repository.loadColor(current)};
        addColorCircles(content.findViewById(R.id.rowColors), color);
        content.findViewById(R.id.btnDialogBack).setOnClickListener(v -> dialog.dismiss());
        content.findViewById(R.id.btnCreate).setOnClickListener(v -> {
            String text = name.getText().toString().trim();
            if (text.isEmpty()) {
                name.setError("Required");
                return;
            }
            // changing only the capitals of its own name is allowed
            if (!text.equalsIgnoreCase(current) && isNameUsed(text)) {
                name.setError(getString(R.string.name_used));
                return;
            }
            if (current == null) {
                dashboards.add(text);
                repository.saveCreated(dashboards);
                repository.saveColor(text, color[0]);
                open(text);
            } else {
                if (!text.equals(current)) {
                    renameDashboard(current, text);
                }
                repository.saveColor(text, color[0]);
                drawTabs();
                drawSidePanel();
            }
            dialog.dismiss();
        });

        dialog.show();
        roundWhite(dialog);
        dialog.getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        name.requestFocus();
    }

    /** Row of color circles; the chosen one gets a thick border. */
    private void addColorCircles(LinearLayout row, int[] chosen) {
        for (int option : DASHBOARD_COLORS) {
            View circle = new View(this);
            circle.setOnClickListener(v -> {
                chosen[0] = option;
                for (int i = 0; i < row.getChildCount(); i++) {
                    row.getChildAt(i).setBackground(
                            circle(DASHBOARD_COLORS[i], DASHBOARD_COLORS[i] == option));
                }
            });
            circle.setBackground(circle(option, option == chosen[0]));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(36), dp(36));
            params.setMarginEnd(dp(8));
            row.addView(circle, params);
        }
    }

    private GradientDrawable circle(int color, boolean selected) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(color == 0 ? Color.WHITE : color);
        shape.setStroke(dp(selected ? 4 : 1), selected ? 0xFF8AB4F8 : 0xFFDADCE0);
        return shape;
    }

    /** Dark or white text, whichever can be read on that color. */
    private int textOn(int background) {
        return ColorUtils.calculateLuminance(background) > 0.3 ? DARK : Color.WHITE;
    }

    private boolean isNameUsed(String name) {
        for (String existing : dashboards) {
            if (existing.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    /** "+" button: choose one of the created dashboards. */
    private void showDashboardList() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(R.string.your_dashboards);
        if (dashboards.isEmpty()) {
            builder.setMessage(R.string.no_dashboards);
        } else {
            builder.setItems(dashboards.toArray(new String[0]),
                    (dialog, which) -> open(dashboards.get(which)));
        }
        AlertDialog dialog = builder.create();
        dialog.show();
        roundWhite(dialog);
    }

    /** Opens the dashboard in a tab, or just selects it if it is already open. */
    private void open(String name) {
        if (!tabs.contains(name)) {
            tabs.add(name);
            repository.saveOpen(tabs);
        }
        select(tabs.indexOf(name));
    }

    /** Removes the tab only: the dashboard stays saved. */
    private void close(int index) {
        tabs.remove(index);
        repository.saveOpen(tabs);
        if (selectedTab == NONE) {
            select(NONE);
        } else if (index < selectedTab) {
            select(selectedTab - 1);
        } else {
            // closing the selected one shows its neighbour, or the welcome view
            select(Math.min(selectedTab, tabs.size() - 1)); // -1 is NONE
        }
    }

    private void roundWhite(AlertDialog dialog) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.WHITE);
        background.setCornerRadius(dp(16));
        dialog.getWindow().setBackgroundDrawable(background);
    }

    /** Shows the dashboard of that tab, or the welcome view with NONE. */
    private void select(int index) {
        selectedTab = index;
        welcomeView.setVisibility(index == NONE ? View.VISIBLE : View.GONE);
        dashboardView.setVisibility(index == NONE ? View.GONE : View.VISIBLE);
        topicDashboard.show(index == NONE ? null : tabs.get(index));
        drawTabs();
    }

    private void drawTabs() {
        tabStrip.removeAllViews();
        for (int i = 0; i < tabs.size(); i++) {
            int index = i;

            // one tab = name + close button
            LinearLayout tab = new LinearLayout(this);
            tab.setGravity(Gravity.CENTER_VERTICAL);
            tab.setPadding(dp(14), 0, dp(4), 0);
            int color = repository.loadColor(tabs.get(i));
            // a colored tab that is not selected is shown paler
            int fill = color == 0 ? Color.WHITE
                    : i == selectedTab ? color : ColorUtils.blendARGB(color, Color.WHITE, 0.5f);
            if (i == selectedTab || color != 0) {
                GradientDrawable shape = new GradientDrawable();
                shape.setColor(fill);
                float r = dp(12); // rounded top corners, like a browser tab
                shape.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
                tab.setBackground(shape);
            }
            tab.setOnClickListener(v -> select(index));

            TextView name = new TextView(this);
            name.setText(tabs.get(i));
            name.setTextColor(color == 0 ? DARK : textOn(fill));
            if (i == selectedTab) {
                name.setTypeface(null, Typeface.BOLD);
            }
            name.setSingleLine(true);
            name.setMinWidth(dp(64));
            tab.addView(name);

            TextView close = new TextView(this);
            close.setText("\u00D7"); // x
            close.setTextSize(20);
            close.setTextColor(color == 0 ? GREY : textOn(fill));
            close.setGravity(Gravity.CENTER);
            close.setContentDescription(getString(R.string.close_tab));
            close.setOnClickListener(v -> close(index));
            tab.addView(close, new LinearLayout.LayoutParams(dp(36), dp(36)));

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT);
            params.topMargin = dp(8);
            params.setMarginEnd(dp(2)); // two colored tabs must not look like one
            tabStrip.addView(tab, params);
        }

        // bring the selected tab into view
        tabScroll.post(() -> {
            View selected = tabStrip.getChildAt(selectedTab);
            if (selected != null) {
                tabScroll.smoothScrollTo(selected.getLeft(), 0);
            }
        });
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
