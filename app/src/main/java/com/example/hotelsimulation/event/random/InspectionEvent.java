package com.example.hotelsimulation.event.random;

/**
 * A health/safety inspector visits. RandomEventService decides pass/fail from
 * how clean the hotel is; {@code amount} is the reward (if passed) or the fine
 * (if failed). GameManager applies the money + a reputation nudge and shows
 * the message.
 */
public class InspectionEvent {

    public final boolean passed;
    public final float amount;
    public final String message;

    public InspectionEvent(boolean passed, float amount, String message) {
        this.passed = passed;
        this.amount = amount;
        this.message = message;
    }
}
