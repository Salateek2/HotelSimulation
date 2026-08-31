package com.example.hotelsimulation;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import java.util.List;

/**
 * The screen the player sees while playing. Pure glue code.
 */
public class GameActivity extends AppCompatActivity implements GameUI {

    private GameManager gameManager;
    private GameView gameView;
    private TextView moneyTextView;
    private TextView timeTextView;
    private Button welcomeGuestButton;
    private Button staffPanelButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_game);

        moneyTextView      = findViewById(R.id.moneyTextView);
        timeTextView       = findViewById(R.id.timeTextView);
        gameView           = findViewById(R.id.gameView);
        welcomeGuestButton = findViewById(R.id.welcomeGuestButton);
        staffPanelButton   = findViewById(R.id.staffPanelButton);

        gameManager = new GameManager(this);
        gameView.setGameManager(gameManager);
        gameManager.startNewGame();

        // Guests now arrive on their own each tick via GuestService — the
        // manual "Welcome Guest" button is no longer needed. Hidden here
        // (rather than removed from the layout) so it's easy to flip back on
        // for debugging.
        welcomeGuestButton.setVisibility(View.GONE);

        staffPanelButton.setOnClickListener(v -> showStaffPanel());

        // --- Edge-to-edge / status-bar handling (unchanged) ---
        EdgeToEdge.enable(this);
        WindowInsetsControllerCompat insetsController =
                new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        insetsController.hide(
                WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.navigationBars());
        insetsController.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Stop the clock when the screen goes to the background so the game
        // doesn't keep ticking (and burning callbacks) while the user is away.
        if (gameManager != null) gameManager.stopTicking();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (gameManager != null) gameManager.startTicking();
    }

    // -------- GameUI callbacks --------

    @Override
    public void updateMoney(int newAmount) {
        runOnUiThread(() -> moneyTextView.setText("Money: $" + newAmount));
    }

    /**
     * Format the tick count as "Day N · HH:00".
     *
     * Mapping: 1 tick = 1 in-game hour, 24 ticks = 1 day. Day 1 covers
     * ticks 0–23, Day 2 covers 24–47, etc. The clock advances one full
     * hour per tick — minutes always show :00 because we don't have
     * sub-hour resolution.
     */
    @Override
    public void updateTime(long tickNumber) {
        long day  = (tickNumber / 24) + 1;
        long hour = tickNumber % 24;
        String text = String.format("Day %d · %02d:00", day, hour);
        runOnUiThread(() -> timeTextView.setText(text));
    }

    @Override
    public void redraw() {
        runOnUiThread(() -> gameView.invalidate());
    }

    /**
     * Open the Staff panel. One row per floor with the current cleaner count
     * and +/− buttons. Hire/fire calls go through GameManager so the wage
     * and rendering systems stay consistent.
     */
    private void showStaffPanel() {
        int floors = gameManager.getGrid().getFloors();

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad, pad, pad);

        // Build top floor first so the layout matches what the player sees on
        // the game board (top floor at the top of the list).
        for (int f = floors - 1; f >= 0; f--) {
            container.addView(buildStaffRow(f));
        }

        // Wrap in a ScrollView so taller hotels (or smaller screens) don't
        // hide the top floors. Without this, AlertDialog crops floors 4–5
        // off the top on most phones.
        ScrollView scroll = new ScrollView(this);
        scroll.addView(container);

        new AlertDialog.Builder(this)
                .setTitle("Staff — Cleaners ($20/day each)")
                .setView(scroll)
                .setPositiveButton("Done", null)
                .show();
    }

    /** Build one row: "Floor N: X cleaners   [+]   [−]". */
    private LinearLayout buildStaffRow(int floor) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int rowPad = (int) (8 * getResources().getDisplayMetrics().density);
        row.setPadding(0, rowPad, 0, rowPad);

        TextView label = new TextView(this);
        label.setTextSize(16);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        label.setLayoutParams(labelParams);
        updateStaffRowLabel(label, floor);

        Button plus = new Button(this);
        plus.setText("+");
        plus.setOnClickListener(v -> {
            boolean hired = gameManager.hireCleaner(floor);
            if (!hired) {
                String reason = gameManager.getLastBuildError();
                Toast.makeText(this,
                        reason != null ? reason : "Couldn't hire.",
                        Toast.LENGTH_SHORT).show();
            }
            updateStaffRowLabel(label, floor);
        });

        Button minus = new Button(this);
        minus.setText("−");
        minus.setOnClickListener(v -> {
            boolean fired = gameManager.fireCleaner(floor);
            if (!fired) {
                Toast.makeText(this, "No cleaners on floor " + floor + ".",
                        Toast.LENGTH_SHORT).show();
            }
            updateStaffRowLabel(label, floor);
        });

        row.addView(label);
        row.addView(minus);
        row.addView(plus);
        return row;
    }

    private void updateStaffRowLabel(TextView label, int floor) {
        int count = gameManager.getStaffService().getCleanerCount(floor);
        String word = (count == 1) ? "cleaner" : "cleaners";
        label.setText("Floor " + floor + ":  " + count + " " + word);
    }

    /**
     * Pop a "What do you want to build here?" dialog. Each list entry shows
     * the name and cost. Tapping one calls back into the manager to actually
     * try to build it.
     */
    @Override
    public void showBuildMenu(int floor, int col, List<BuildOption> options) {
        runOnUiThread(() -> {
            String[] labels = new String[options.size()];
            for (int i = 0; i < options.size(); i++) {
                BuildOption o = options.get(i);
                labels[i] = o.name + "  —  $" + o.buildCost;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Build at floor " + floor + ", col " + col)
                    .setItems(labels, (dialog, which) -> {
                        BuildOption picked = options.get(which);
                        boolean built = gameManager.tryBuild(picked, floor, col);
                        if (!built) {
                            String reason = gameManager.getLastBuildError();
                            String msg = (reason != null && !reason.isEmpty())
                                    ? "Can't build here — " + reason
                                    : "Can't build here.";
                            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }
}
