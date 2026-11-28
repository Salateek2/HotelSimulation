package com.example.hotelsimulation.event;

import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.room.Bedroom;

/**
 * Posted when a guest is so unhappy (satisfaction bottomed out) that they
 * walk out before their booked stay is over. GameManager handles the money
 * and room side-effects; GuestService takes a word-of-mouth reputation hit
 * so future arrivals dip for a while.
 */
public class GuestLeftEarlyEvent {

    public final Guest guest;
    public final Bedroom room;

    public GuestLeftEarlyEvent(Guest guest, Bedroom room) {
        this.guest = guest;
        this.room = room;
    }
}
