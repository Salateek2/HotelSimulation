package com.example.hotelsimulation.model.room;

import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.enums.RoomType;

/**
 * A place hungry guests will (later) pay to eat at.
 * For now: just a placeable tile with a cost.
 */
public class Restaurant extends Room {

    /** Meals it can serve per tick, per cell of width. */
    private static final int SEATS_PER_CELL = 3;

    /** How many hungry guests this restaurant can feed in one tick. */
    private final int capacity;

    public Restaurant(int roomId, int floor, int startX, int width, int buildCost) {
        this.roomId = roomId;
        this.floor = floor;
        this.startX = startX;
        this.width = width;
        this.buildCost = buildCost;
        this.type = RoomType.RESTAURANT;
        this.status = RoomStatus.VACANT;
        this.capacity = width * SEATS_PER_CELL;
    }

    public int getCapacity() { return capacity; }
}
