package com.example.easygraph;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/** Home screen: top bar (logo + future tabs) and the welcome view. */
public class HomeActivity extends AppCompatActivity {

    private View welcomeView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        welcomeView = findViewById(R.id.welcomeView);
        findViewById(R.id.btnHome).setOnClickListener(v -> showHome());

        findViewById(R.id.btnNewDashboard).setOnClickListener(v ->
                Toast.makeText(this, R.string.coming_soon, Toast.LENGTH_SHORT).show());

        findViewById(R.id.btnAddDevice).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));

        // Temporary: long press on the logo opens the old screen, used to connect
        findViewById(R.id.btnHome).setOnLongClickListener(v -> {
            startActivity(new Intent(this, MainActivity.class));
            return true;
        });
    }

    /** The logo always brings back the welcome view. */
    private void showHome() {
        welcomeView.setVisibility(View.VISIBLE);
    }
}
