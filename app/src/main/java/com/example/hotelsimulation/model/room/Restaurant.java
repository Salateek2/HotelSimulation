package com.example.hotelsimulation.model.room;

import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.enums.RoomType;

/**
 * A place hungry guests will (later) pay to eat at.
 * For now: just a placeable tile with a cost.
 */
public class Restaurant extends Room {

    public Restaurant(int roomId, int floor, int startX, int width, int buildCost) {
        this.roomId = roomId;
        this.floor = floor;
        this.startX = startX;
        this.width = width;
        this.buildCost = buildCost;
        this.type = RoomType.RESTAURANT;
        this.status = RoomStatus.VACANT;
    }
}
