package com.example.hotelsimulation;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;

import androidx.appcompat.app.AlertDialog;

import com.example.hotelsimulation.persistence.SaveStore;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

public class MainActivity extends AppCompatActivity {

    private Button continueButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 1️⃣ Attach the XML layout to this Activity
        setContentView(R.layout.activity_main);

        // 2️⃣ Find the button from the XML
        Button startGameButton = findViewById(R.id.startGameButton);

        continueButton = findViewById(R.id.continueButton);

        // 3️⃣ Start Game = a fresh hotel. If a save exists, confirm first,
        //    because the new game will overwrite it.
        startGameButton.setOnClickListener(v -> {
            if (!SaveStore.exists(this)) {
                launchGame(true);
                return;
            }
            new GameDialog(this)
                    .title("Start a new game?")
                    .message("Your saved hotel will be replaced.")
                    .button("New Game", () -> launchGame(true))
                    .cancelButton("Cancel")
                    .show();
        });

        // Continue = pick up the saved hotel where it was left.
        continueButton.setOnClickListener(v -> launchGame(false));
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Re-check every time we come back: a save appears after playing and
        // disappears after a game over.
        continueButton.setVisibility(SaveStore.exists(this) ? View.VISIBLE : View.GONE);
    }

    private void launchGame(boolean newGame) {
        Intent intent = new Intent(MainActivity.this, GameActivity.class);
        intent.putExtra(GameActivity.EXTRA_NEW_GAME, newGame);
        startActivity(intent);
    }
}