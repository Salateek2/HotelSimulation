package com.example.hotelsimulation.service.core;


import com.example.hotelsimulation.event.GuestArrivedEvent;
import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.enums.RoomStatus;
import org.greenrobot.eventbus.EventBus;

public class CheckInService {

    public boolean checkIn(Guest guest, Bedroom room) {

        // 1. Safety checks first
        if (guest == null || room == null) return false;
        if (room.getStatus() != RoomStatus.VACANT) return false;

        // 2. Assign guest to room
        room.setCurrentGuest(guest);
        room.setStatus(RoomStatus.OCCUPIED);
        guest.setRoomId(room.getRoomId());

        // 3. Announce it happened
        EventBus.getDefault().post(new GuestArrivedEvent(guest, room));

        return true;
    }
}
