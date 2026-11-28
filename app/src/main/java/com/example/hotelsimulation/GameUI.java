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

    /** Outstanding bank debt changed — show it (or hide it when zero). */
    void updateDebt(int debt);

    /** Current demand-based nightly rate changed — show it to the player. */
    void updateRate(int ratePerNight);

    /** Game clock advanced — show day/time to the player. */
    void updateTime(long tickNumber);

    /**
     * The new-player guide changed. {@code current} is the goal to show now;
     * {@code justCompleted} is the goal the player just finished, or null when
     * this is only a sync (new game, load, skip).
     */
    void updateGoal(Tutorial.Step current, Tutorial.Step justCompleted);

    /** Anything visual changed — repaint the board. */
    void redraw();

    /** Show a brief, hotel-wide message to the player (e.g. a random event). */
    void showMessage(String message);

    /** The run has ended — show a game-over screen with a restart option. */
    void showGameOver(String message);

    /**
     * The player tapped an existing room. The UI should show its details
     * (gameManager.getRoomTitle / describeRoom) and offer to sell it
     * (gameManager.getSellValue / getSellBlockReason / sellRoom).
     */
    void showRoomDetails(com.example.hotelsimulation.model.room.Room room);

    /**
     * The player tapped an empty cell. The UI should show a menu so the
     * player can pick what to build there. The picked option should be
     * sent back via gameManager.tryBuild(option, floor, col).
     */
    void showBuildMenu(int floor, int col, List<BuildOption> options);
}
