package com.example.hotelsimulation.event.roomrelated;

import com.example.hotelsimulation.model.room.Bedroom;

public class RoomUpgradedEvent {
    public final Bedroom room;
    public final int oldPrice;
    public final int newPrice;

    public RoomUpgradedEvent(Bedroom room, int oldPrice, int newPrice) {
        this.room = room;
        this.oldPrice = oldPrice;
        this.newPrice = newPrice;
    }
}
