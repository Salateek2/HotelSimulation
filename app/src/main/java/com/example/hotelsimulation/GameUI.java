package com.example.hotelsimulation;

import java.util.List;

/**
 * The "screen" from GameManager's point of view.
 * GameManager calls these whenever something the user should see has changed.
 * It does NOT know that the implementation is an Activity.
 */
public interface GameUI {

    /** Money changed — show this number to the player. */
    void updateMoney(int newAmount);

    /** Game clock advanced — show day/time to the player. */
    void updateTime(long tickNumber);

    /** Anything visual changed — repaint the board. */
    void redraw();

    /**
     * The player tapped an empty cell. The UI should show a menu so the
     * player can pick what to build there. The picked option should be
     * sent back via gameManager.tryBuild(option, floor, col).
     */
    void showBuildMenu(int floor, int col, List<BuildOption> options);
}
