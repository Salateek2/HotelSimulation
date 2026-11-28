package com.example.hotelsimulation.model.room;

import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.enums.RoomType;

public class Bedroom extends Room {

    private Guest currentGuest;
    /** Size-based nightly rate before demand pricing. Fixed for the room's life. */
    private final int basePrice;
    /** Current effective nightly rate — PricingService recomputes it from basePrice. */
    private int pricePerNight;

    public Bedroom(int roomId, int floor, int startX,
                   int width, int basePrice, int buildCost) {
        this.roomId = roomId;
        this.floor = floor;
        this.startX = startX;
        this.width = width;
        this.basePrice = basePrice;
        this.pricePerNight = basePrice;   // starts at base until pricing adjusts it
        this.buildCost = buildCost;
        this.type = RoomType.BEDROOM;
        this.status = RoomStatus.VACANT;
    }

    // currentGuest
    public Guest getCurrentGuest() { return currentGuest; }
    public void setCurrentGuest(Guest currentGuest) { this.currentGuest = currentGuest; }

    // basePrice (size-based, immutable)
    public int getBasePrice() { return basePrice; }

    // pricePerNight (current effective rate)
    public int getPricePerNight() { return pricePerNight; }
    public void setPricePerNight(int pricePerNight) { this.pricePerNight = pricePerNight; }

    /** Cleaner-ticks of work done on this room since it last went dirty. */
    private int cleaningWork;
    public int getCleaningWork() { return cleaningWork; }
    public void setCleaningWork(int cleaningWork) { this.cleaningWork = cleaningWork; }

    public boolean isOccupied() {
        return currentGuest != null;
    }
}
