package com.example.hotelsimulation.event;

import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.room.Bedroom;

/**
 * Posted once when a guest's satisfaction drops below the complaint
 * threshold. A warning shot before they leave early — the UI can surface it
 * so the player has a chance to fix things (hire a cleaner, build a
 * restaurant).
 */
public class GuestComplaintEvent {

    public final Guest guest;
    public final Bedroom room;
    public final String reason;

    public GuestComplaintEvent(Guest guest, Bedroom room, String reason) {
        this.guest = guest;
        this.room = room;
        this.reason = reason;
    }
}
