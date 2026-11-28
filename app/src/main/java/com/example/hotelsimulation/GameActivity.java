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

import com.example.hotelsimulation.model.room.Room;
import com.example.hotelsimulation.persistence.SaveStore;
import com.example.hotelsimulation.service.economy.WageService;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/**
 * The screen the player sees while playing. Pure glue code.
 */
public class GameActivity extends AppCompatActivity implements GameUI {

    /** Intent extra: true = ignore any save and start a fresh hotel. */
    public static final String EXTRA_NEW_GAME = "new_game";

    private GameManager gameManager;
    private GameView gameView;
    private TextView moneyTextView;
    private TextView timeTextView;
    private Button welcomeGuestButton;
    private Button staffPanelButton;
    private TextView goalTextView;
    /** Repeating "look here" bounce on the Staff button while a goal points at it. */
    private android.animation.ObjectAnimator staffPulse;
    /** True while a tutorial dialog has the clock paused. */
    private boolean pausedForDialog = false;
    /** Show Rosa's welcome once the screen is up (new games only). */
    private boolean showIntroOnResume = false;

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
        goalTextView       = findViewById(R.id.goalTextView);

        // "New game" only counts on the first launch of this screen. If Android
        // later recreates the Activity (savedInstanceState != null), we resume
        // from the save written in onPause instead of wiping the hotel again.
        boolean wantNewGame = savedInstanceState == null
                && getIntent().getBooleanExtra(EXTRA_NEW_GAME, false);

        gameManager = new GameManager(this);
        if (wantNewGame || !tryLoadSavedGame()) {
            gameManager.startNewGame();
            showIntroOnResume = true;
        }
        gameView.setGameManager(gameManager);
        gameView.setGoalCell(gameManager.getGoalCell());

        findViewById(R.id.helpButton).setOnClickListener(v -> showReceptionistPanel());
        goalTextView.setOnClickListener(v -> showReceptionistPanel());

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

    /**
     * Resume from the save file if there is a usable one. On a missing or
     * unreadable save, leaves a fresh GameManager in place and returns false.
     */
    private boolean tryLoadSavedGame() {
        String json = SaveStore.load(this);
        if (json == null) return false;
        try {
            gameManager.loadGame(new JSONObject(json));
            return true;
        } catch (JSONException | RuntimeException e) {
            // Broken save: the manager may be half-loaded, so replace it.
            gameManager.dispose();
            gameManager = new GameManager(this);
            Toast.makeText(this, "Couldn't load your saved hotel — starting a new one.",
                    Toast.LENGTH_LONG).show();
            return false;
        }
    }

    /** Write the current game to the save file (skipped once the run is over). */
    private void saveGame() {
        if (gameManager == null || gameManager.isGameOver()) return;
        try {
            SaveStore.save(this, gameManager.saveState().toString());
        } catch (JSONException e) {
            // Nothing sensible to do mid-pause; the previous save stays in place.
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Stop the clock when the screen goes to the background so the game
        // doesn't keep ticking (and burning callbacks) while the user is away.
        if (gameManager != null) gameManager.stopTicking();
        // Save here, not in onDestroy: onPause is the last callback Android
        // guarantees before it may kill the app.
        saveGame();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (gameManager != null && !pausedForDialog) gameManager.startTicking();
        if (showIntroOnResume) {
            showIntroOnResume = false;
            showIntro();
        }
    }

    // -------- New-player guide --------

    /** Stop the clock while the player reads; {@link #resumeAfterDialog} restarts it. */
    private void pauseForDialog() {
        pausedForDialog = true;
        gameManager.stopTicking();
    }

    private void resumeAfterDialog() {
        pausedForDialog = false;
        if (!gameManager.isGameOver()) gameManager.startTicking();
    }

    /** Rosa's welcome on a brand-new hotel. The clock waits until it's closed. */
    private void showIntro() {
        pauseForDialog();
        gameView.receptionistSay("Hi! I'm Rosa!", 4000L);
        new GameDialog(this)
                .title("Welcome to your hotel!")
                .message("Hi, I'm Rosa, your receptionist — that's me behind the lobby desk! "
                        + "Let's turn this little lobby into a busy hotel tower.\n\n"
                        + "I'll give you one goal at a time (bottom of the screen), and a "
                        + "yellow arrow shows where to tap. Tap me or the ? button any time "
                        + "for help.\n\n"
                        + "First goal: " + gameManager.getTutorial().current().title + "!")
                .cancelable(false)
                .button("Let's go!", this::resumeAfterDialog)
                .button("I know how to play — skip", () -> {
                    gameManager.skipTutorial();
                    resumeAfterDialog();
                })
                .show();
    }

    @Override
    public void updateGoal(Tutorial.Step current, Tutorial.Step justCompleted) {
        runOnUiThread(() -> {
            if (current == Tutorial.Step.DONE) {
                goalTextView.setVisibility(View.GONE);
            } else {
                goalTextView.setVisibility(View.VISIBLE);
                goalTextView.setText("Goal: " + current.title);
            }
            setStaffPulse(current.pointer == Tutorial.Pointer.STAFF_BUTTON);
            if (gameManager != null) gameView.setGoalCell(gameManager.getGoalCell());

            if (justCompleted != null) {
                gameView.receptionistSay(justCompleted.praise, 3500L);
                // Let the cheer land, then explain the next goal.
                // Read the goal at show time: another may have finished meanwhile.
                gameView.postDelayed(() -> {
                    if (!pausedForDialog) showGoalDialog(gameManager.getTutorial().current());
                }, 1200L);
            }
        });
    }

    /** "New goal" card. Pauses the game while open. */
    private void showGoalDialog(Tutorial.Step goal) {
        if (isFinishing() || gameManager.isGameOver()) return;
        pauseForDialog();
        boolean done = goal == Tutorial.Step.DONE;
        new GameDialog(this)
                .title(done ? "Tutorial complete!" : "New goal: " + goal.title)
                .message(goal.explanation)
                .cancelable(false)
                .button(done ? "Let's grow!" : "Got it", this::resumeAfterDialog)
                .show();
    }

    /** Talk to Rosa: the current goal, how to play, and a skip option. */
    private void showReceptionistPanel() {
        Tutorial.Step goal = gameManager.getTutorial().current();
        gameView.receptionistSay("How can I help?", 2500L);
        GameDialog dlg = new GameDialog(this).title("Rosa · Reception");
        if (goal == Tutorial.Step.DONE) {
            dlg.message("You're running the place now! Need a refresher?\n\n" + Tutorial.HOW_TO_PLAY);
        } else {
            dlg.message("Current goal: " + goal.title + "\n\n" + goal.explanation
                    + "\n\n— How to play —\n\n" + Tutorial.HOW_TO_PLAY);
            dlg.button("Skip tutorial", gameManager::skipTutorial);
        }
        dlg.button("Thanks, Rosa!", null).show();
    }

    private void setStaffPulse(boolean on) {
        if (on && staffPulse == null) {
            android.animation.PropertyValuesHolder sx =
                    android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.15f);
            android.animation.PropertyValuesHolder sy =
                    android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.15f);
            staffPulse = android.animation.ObjectAnimator.ofPropertyValuesHolder(staffPanelButton, sx, sy);
            staffPulse.setDuration(450);
            staffPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            staffPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            staffPulse.start();
        } else if (!on && staffPulse != null) {
            staffPulse.cancel();
            staffPulse = null;
            staffPanelButton.setScaleX(1f);
            staffPanelButton.setScaleY(1f);
        }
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
        String text = "$" + lastMoney;   // the coin icon on the bar says "money"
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
        runOnUiThread(() -> {
            // The goal spot can move as the player builds, even without a new goal.
            if (gameManager != null) gameView.setGoalCell(gameManager.getGoalCell());
            gameView.invalidate();
        });
    }

    @Override
    public void showMessage(String message) {
        runOnUiThread(() ->
                Toast.makeText(this, message, Toast.LENGTH_LONG).show());
    }

    @Override
    public void showGameOver(String message) {
        // A lost run can't be continued — drop the save so "New Game" (and the
        // title screen) start clean.
        SaveStore.delete(this);
        runOnUiThread(() ->
                new GameDialog(this)
                        .title("Game Over")
                        .message(message)
                        .cancelable(false)
                        // recreate() rebuilds the Activity -> a fresh GameManager.
                        .button("New Game", this::recreate)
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

        new GameDialog(this)
                .title("Staff — Cleaners ($"
                        + (int) WageService.DAILY_WAGE_PER_CLEANER + "/day each)")
                .content(container)
                .button("Done", null)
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
        label.setTextColor(getResources().getColor(R.color.ui_text_dark, null));
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        label.setLayoutParams(labelParams);
        updateStaffRowLabel(label, floor);

        Button plus = smallGameButton("+");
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

        Button minus = smallGameButton("−");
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

    private Button smallGameButton(String text) {
        Button b = new Button(new android.view.ContextThemeWrapper(this, R.style.GameButton), null, 0);
        b.setBackgroundResource(R.drawable.ui_btn_orange_selector);
        b.setText(text);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        int w = (int) (56 * getResources().getDisplayMetrics().density);
        b.setLayoutParams(new LinearLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT));
        return b;
    }

    private void updateStaffRowLabel(TextView label, int floor) {
        int count = gameManager.getStaffService().getCleanerCount(floor);
        String word = (count == 1) ? "cleaner" : "cleaners";
        label.setText("Floor " + floor + ":  " + count + " " + word);
    }

    /**
     * Room panel: what's happening in the tapped room, plus a Sell button when
     * selling is allowed (otherwise the reason it isn't is shown in the text).
     * The text is a snapshot from the moment of the tap.
     */
    @Override
    public void showRoomDetails(Room room) {
        if (room instanceof com.example.hotelsimulation.model.room.Lobby) {
            // The lobby is where Rosa works: tapping it talks to her.
            runOnUiThread(this::showReceptionistPanel);
            return;
        }
        runOnUiThread(() -> {
            String details = gameManager.describeRoom(room);
            String blocked = gameManager.getSellBlockReason(room);
            int sellValue = gameManager.getSellValue(room);
            if (blocked != null) details += "\n\nCan't sell: " + blocked;

            GameDialog dlg = new GameDialog(this)
                    .title(gameManager.getRoomTitle(room))
                    .message(details);
            if (blocked == null) {
                dlg.button("Sell for $" + sellValue, () -> confirmSell(room, sellValue));
            }
            dlg.button("Close", null).show();
        });
    }

    /** Selling can't be undone, so ask once before demolishing. */
    private void confirmSell(Room room, int sellValue) {
        new GameDialog(this)
                .title("Sell this room?")
                .message("It will be demolished and you get $" + sellValue
                        + " back. This can't be undone.")
                .button("Sell", () -> {
                    String error = gameManager.sellRoom(room);
                    if (error != null) {
                        Toast.makeText(this, "Can't sell — " + error, Toast.LENGTH_SHORT).show();
                    }
                })
                .cancelButton("Cancel")
                .show();
    }

    /**
     * Pop a "What do you want to build here?" dialog. Each list entry shows
     * the name and cost. Tapping one calls back into the manager to actually
     * try to build it.
     */
    @Override
    public void showBuildMenu(int floor, int col, List<BuildOption> options) {
        runOnUiThread(() -> {
            float d = getResources().getDisplayMetrics().density;
            int pad = (int) (16 * d);
            android.graphics.Typeface black = android.graphics.Typeface.create(
                    "sans-serif-black", android.graphics.Typeface.NORMAL);

            LinearLayout panel = new LinearLayout(this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setBackgroundResource(R.drawable.bg_dialog_panel);
            panel.setPadding(pad, pad, pad, pad);

            TextView title = new TextView(this);
            title.setText("Build here");
            title.setTextSize(24);
            title.setGravity(Gravity.CENTER);
            title.setTypeface(black);
            title.setTextColor(getResources().getColor(R.color.ui_text_dark, null));
            title.setPadding(0, 0, 0, (int) (10 * d));
            panel.addView(title);

            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            ScrollView scroll = new ScrollView(this);
            scroll.addView(list);
            // weight 1 + height 0 lets the list shrink and scroll on short
            // screens while keeping Cancel pinned at the bottom.
            panel.addView(scroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            Button cancel = new Button(
                    new android.view.ContextThemeWrapper(this, R.style.GameButton),
                    null, 0);
            cancel.setBackgroundResource(R.drawable.ui_btn_orange_selector);
            cancel.setText("Cancel");
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.topMargin = (int) (10 * d);
            panel.addView(cancel, cp);

            AlertDialog dialog = new AlertDialog.Builder(this).setView(panel).create();
            cancel.setOnClickListener(v -> dialog.dismiss());

            for (BuildOption o : options) {
                list.addView(buildOptionCard(o, d, black, () -> {
                    dialog.dismiss();
                    boolean built = gameManager.tryBuild(o, floor, col);
                    if (!built) {
                        String reason = gameManager.getLastBuildError();
                        String msg = (reason != null && !reason.isEmpty())
                                ? "Can't build here — " + reason
                                : "Can't build here.";
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                    }
                }));
            }

            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(
                        new android.graphics.drawable.ColorDrawable(
                                android.graphics.Color.TRANSPARENT));
            }
            dialog.show();
            if (dialog.getWindow() != null) {
                android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
                dialog.getWindow().setLayout((int) (dm.widthPixels * 0.9f),
                        (int) (dm.heightPixels * 0.85f));
            }
        });
    }

    /** One card in the build menu: preview art, name, nightly rate, price. */
    private View buildOptionCard(BuildOption o, float d,
                                 android.graphics.Typeface black, Runnable onTap) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackgroundResource(R.drawable.bg_build_card);
        int p = (int) (10 * d);
        card.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = (int) (8 * d);
        card.setLayoutParams(lp);

        int imgRes = previewFor(o);
        if (imgRes != 0) {
            android.widget.ImageView img = new android.widget.ImageView(this);
            img.setImageResource(imgRes);
            img.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            card.addView(img, new LinearLayout.LayoutParams(
                    (int) (96 * d), (int) (60 * d)));
        }

        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.leftMargin = (int) (12 * d);
        card.addView(text, tp);

        TextView name = new TextView(this);
        name.setText(o.name);
        name.setTextSize(17);
        name.setTypeface(black);
        name.setTextColor(getResources().getColor(R.color.ui_text_dark, null));
        text.addView(name);

        if (o.nightlyBase > 0) {
            TextView rate = new TextView(this);
            rate.setText("Earns ~$" + o.nightlyBase + " / night");
            rate.setTextSize(13);
            rate.setTextColor(0xFF6B4A2F);
            text.addView(rate);
        }

        TextView price = new TextView(this);
        price.setText("$" + o.buildCost);
        price.setTextSize(18);
        price.setTypeface(black);
        price.setTextColor(0xFFD2691E);
        card.addView(price);

        card.setOnClickListener(v -> onTap.run());
        return card;
    }

    /** Preview art for a build option, or 0 if there is none. */
    private int previewFor(BuildOption o) {
        switch (o.type) {
            case BEDROOM:
                return o.width >= 3 ? R.drawable.room_bedroom3_clean
                        : o.width == 2 ? R.drawable.room_bedroom2_clean
                        : R.drawable.room_bedroom1_clean;
            case RESTAURANT: return R.drawable.room_restaurant;
            case BAR: return R.drawable.room_bar;
            default: return 0;
        }
    }
}
