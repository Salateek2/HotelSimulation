package com.example.hotelsimulation;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.util.DisplayMetrics;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

/**
 * Themed replacement for the plain gray AlertDialog: cream panel, brown
 * border, chunky orange buttons. Usage:
 * <pre>
 * new GameDialog(ctx).title("Sell?").message("...")
 *     .button("Sell", () -> ...).cancelButton("Cancel").show();
 * </pre>
 */
public class GameDialog {

    private final Context ctx;
    private final float d;
    private final Typeface black =
            Typeface.create("sans-serif-black", Typeface.NORMAL);
    private final LinearLayout panel;
    private final LinearLayout buttons;
    private final ScrollView scroll;
    private final LinearLayout body;
    private AlertDialog dialog;
    private boolean cancelable = true;

    public GameDialog(Context ctx) {
        this.ctx = ctx;
        this.d = ctx.getResources().getDisplayMetrics().density;
        int pad = (int) (16 * d);

        panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(R.drawable.bg_dialog_panel);
        panel.setPadding(pad, pad, pad, pad);

        body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll = new ScrollView(ctx);
        scroll.addView(body);

        buttons = new LinearLayout(ctx);
        buttons.setOrientation(LinearLayout.VERTICAL);
    }

    public GameDialog title(String text) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextSize(22);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(black);
        t.setTextColor(ctx.getResources().getColor(R.color.ui_text_dark, null));
        t.setPadding(0, 0, 0, (int) (10 * d));
        panel.addView(t, 0);
        return this;
    }

    public GameDialog message(String text) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextSize(16);
        t.setTextColor(0xFF6B4A2F);
        body.addView(t);
        return this;
    }

    /** Add any view (e.g. the staff rows) to the scrolling body. */
    public GameDialog content(View v) {
        body.addView(v);
        return this;
    }

    public GameDialog cancelable(boolean c) {
        cancelable = c;
        return this;
    }

    /** Orange button; the dialog closes, then the action runs. */
    public GameDialog button(String label, Runnable action) {
        Button b = new Button(new ContextThemeWrapper(ctx, R.style.GameButton), null, 0);
        b.setBackgroundResource(R.drawable.ui_btn_orange_selector);
        b.setText(label);
        b.setOnClickListener(v -> {
            if (dialog != null) dialog.dismiss();
            if (action != null) action.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (8 * d);
        buttons.addView(b, lp);
        return this;
    }

    public GameDialog cancelButton(String label) {
        return button(label, null);
    }

    public AlertDialog show() {
        panel.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        if (buttons.getChildCount() > 0) panel.addView(buttons);

        dialog = new AlertDialog.Builder(ctx)
                .setView(panel)
                .setCancelable(cancelable)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        dialog.show();
        if (dialog.getWindow() != null) {
            DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            int w = (int) (dm.widthPixels * 0.88f);
            int maxH = (int) (dm.heightPixels * 0.85f);
            dialog.getWindow().setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
            // Tall content (e.g. 5 staff floors): cap the height so the body
            // scrolls and the buttons stay on screen.
            panel.post(() -> {
                if (dialog.getWindow() != null && panel.getHeight() > maxH) {
                    dialog.getWindow().setLayout(w, maxH);
                }
            });
        }
        return dialog;
    }
}
