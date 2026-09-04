package com.example.hotelsimulation.event.random;

/**
 * A random emergency (burst pipe, electrical fault, ...) that hits the hotel
 * with a surprise repair bill. RandomEventService picks the flavor text and
 * the cost; GameManager charges it and shows the message.
 */
public class EmergencyEvent {

    public final float cost;
    public final String message;

    public EmergencyEvent(float cost, String message) {
        this.cost = cost;
        this.message = message;
    }
}
