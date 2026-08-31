package com.example.hotelsimulation.event;


import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.room.Bedroom;

public class GuestCheckedOutEvent {

    public final Guest guest;
    public final Bedroom room;

    public GuestCheckedOutEvent(Guest guest, Bedroom room) {
        this.guest = guest;
        this.room = room;
    }
}
