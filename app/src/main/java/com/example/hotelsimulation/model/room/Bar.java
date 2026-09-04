package com.example.hotelsimulation.model.room;

import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.enums.RoomType;

/**
 * A place guests will (later) hang out / spend money at.
 * For now: just a placeable tile with a cost.
 */
public class Bar extends Room {

    /** Drinks it can serve per tick, per cell of width. */
    private static final int SEATS_PER_CELL = 2;

    /** How many guests this bar can serve a drink in one tick. */
    private final int capacity;

    public Bar(int roomId, int floor, int startX, int width, int buildCost) {
        this.roomId = roomId;
        this.floor = floor;
        this.startX = startX;
        this.width = width;
        this.buildCost = buildCost;
        this.type = RoomType.BAR;
        this.status = RoomStatus.VACANT;
        this.capacity = width * SEATS_PER_CELL;
    }

    public int getCapacity() { return capacity; }
}
