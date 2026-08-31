package com.example.hotelsimulation.model.room;

import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.enums.RoomType;

public class Bedroom extends Room {

    private Guest currentGuest;
    private int pricePerNight;

    public Bedroom(int roomId, int floor, int startX,
                   int width, int pricePerNight, int buildCost) {
        this.roomId = roomId;
        this.floor = floor;
        this.startX = startX;
        this.width = width;
        this.pricePerNight = pricePerNight;
        this.buildCost = buildCost;
        this.type = RoomType.BEDROOM;
        this.status = RoomStatus.VACANT;
    }

    // currentGuest
    public Guest getCurrentGuest() { return currentGuest; }
    public void setCurrentGuest(Guest currentGuest) { this.currentGuest = currentGuest; }

    // pricePerNight
    public int getPricePerNight() { return pricePerNight; }
    public void setPricePerNight(int pricePerNight) { this.pricePerNight = pricePerNight; }

    public boolean isOccupied() {
        return currentGuest != null;
    }
}
