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

import com.example.hotelsimulation.service.economy.WageService;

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

    // Cached so money and debt can share one label; either update repaints both.
    private int lastMoney = 0;
    private int lastDebt = 0;
    // Cached so the time label can also show the current nightly rate.
    private String lastTimeText = "";
    private int lastRate = 0;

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

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Final teardown. On a rotation/recreate this unregisters the old
        // manager + its services from the EventBus before the new Activity
        // builds fresh ones — without it, old subscribers linger and every
        // tick reaction doubles up.
        if (gameManager != null) gameManager.dispose();
    }

    // -------- GameUI callbacks --------

    @Override
    public void updateMoney(int newAmount) {
        lastMoney = newAmount;
        runOnUiThread(this::renderFinances);
    }

    @Override
    public void updateDebt(int debt) {
        lastDebt = debt;
        runOnUiThread(this::renderFinances);
    }

    /** Repaint the money label, appending debt only when there is any. */
    private void renderFinances() {
        String text = "Money: $" + lastMoney;
        if (lastDebt > 0) text += "   ·   Debt: $" + lastDebt;
        moneyTextView.setText(text);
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
        lastTimeText = String.format("Day %d · %02d:00", day, hour);
        runOnUiThread(this::renderTime);
    }

    @Override
    public void updateRate(int ratePerNight) {
        lastRate = ratePerNight;
        runOnUiThread(this::renderTime);
    }

    /** Repaint the time label, appending the current nightly rate. */
    private void renderTime() {
        String text = lastTimeText;
        if (lastRate > 0) text += "   ·   Rooms from $" + lastRate;
        timeTextView.setText(text);
    }

    @Override
    public void redraw() {
        runOnUiThread(() -> gameView.invalidate());
    }

    @Override
    public void showMessage(String message) {
        runOnUiThread(() ->
                Toast.makeText(this, message, Toast.LENGTH_LONG).show());
    }

    @Override
    public void showGameOver(String message) {
        runOnUiThread(() ->
                new AlertDialog.Builder(this)
                        .setTitle("Game Over")
                        .setMessage(message)
                        .setCancelable(false)
                        // recreate() rebuilds the Activity -> a fresh GameManager
                        // (money reset, debt cleared) -> startNewGame(). The old
                        // manager already shut its services down, so nothing doubles up.
                        .setPositiveButton("New Game", (dialog, which) -> recreate())
                        .show());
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
                .setTitle("Staff — Cleaners ($"
                        + (int) WageService.DAILY_WAGE_PER_CLEANER + "/day each)")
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
                labels[i] = o.name + "  —  build $" + o.buildCost
                        + (o.nightlyBase > 0 ? "  ·  $" + o.nightlyBase + "/night" : "");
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
