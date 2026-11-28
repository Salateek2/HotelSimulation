package com.example.hotelsimulation.model.room;

import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.enums.RoomType;

/**
 * A place hungry guests will (later) pay to eat at.
 * For now: just a placeable tile with a cost.
 */
public class Restaurant extends Room {

    /** Seats per cell of width. */
    private static final int SEATS_PER_CELL = 2;
    /**
     * How many ticks a guest holds a seat for one meal. With guests eating
     * about once every 17 ticks, a 2-cell restaurant (4 seats) keeps roughly
     * 11 guests fed — a bigger hotel needs more dining space.
     */
    public static final int MEAL_DURATION_TICKS = 6;

    /** How many guests can be seated here at the same time. */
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
