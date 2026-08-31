package com.example.hotelsimulation.event.roomrelated;

import com.example.hotelsimulation.model.room.Bedroom;

public class RoomBuiltEvent {
    public final Bedroom room;

    public RoomBuiltEvent(Bedroom room) {
        this.room = room;
    }
}
