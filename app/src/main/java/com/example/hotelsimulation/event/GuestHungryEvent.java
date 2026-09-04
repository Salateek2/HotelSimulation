package com.example.hotelsimulation.event;

import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.room.Bedroom;

/**
 * Posted the moment a guest crosses the hunger threshold (goes from fed to
 * hungry). Fired once per hungry spell — not every tick they stay hungry.
 * Systems can react by showing an indicator or, later, routing them to a
 * restaurant.
 */
public class GuestHungryEvent {

    public final Guest guest;
    public final Bedroom room;

    public GuestHungryEvent(Guest guest, Bedroom room) {
        this.guest = guest;
        this.room = room;
    }
}
