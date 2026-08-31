package com.example.hotelsimulation.event.roomrelated;

import com.example.hotelsimulation.model.room.Bedroom;

/**
 * Posted by CleaningService when a bedroom finishes cleaning and is once
 * again available for new guests.
 */
public class RoomCleanedEvent {

    public final Bedroom bedroom;

    public RoomCleanedEvent(Bedroom bedroom) {
        this.bedroom = bedroom;
    }
}
