package com.example.hotelsimulation.event.system;

/**
 * Posted once when the run ends (currently: the bank forecloses on an
 * unpayable debt). Carries a player-facing message and how many in-game days
 * the hotel survived, so any listener — the UI, a future high-score system —
 * can react.
 */
public class GameOverEvent {

    public final String message;
    public final long daysSurvived;

    public GameOverEvent(String message, long daysSurvived) {
        this.message = message;
        this.daysSurvived = daysSurvived;
    }
}
