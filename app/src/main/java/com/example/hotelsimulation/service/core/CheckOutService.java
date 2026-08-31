package com.example.hotelsimulation.service.core;

import com.example.hotelsimulation.event.GuestCheckedOutEvent;
import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.enums.RoomStatus;
import org.greenrobot.eventbus.EventBus;

public class CheckOutService {

    public boolean checkOut(Bedroom room) {

        // 1. Safety checks first
        if (room == null) return false;
        if (room.getStatus() != RoomStatus.OCCUPIED) return false;
        if (room.getCurrentGuest() == null) return false;

        // 2. Grab guest before clearing
        Guest guest = room.getCurrentGuest();

        // 3. Clear room
        room.setCurrentGuest(null);
        room.setStatus(RoomStatus.CLEANING);  // needs cleaning before next guest
        guest.setRoomId(-1);                  // back to unassigned

        // 4. Announce it happened
        EventBus.getDefault().post(new GuestCheckedOutEvent(guest, room));

        return true;
    }
}