package com.example.hotelsimulation.model.room;

import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.enums.RoomType;

/**
 * A place guests will (later) hang out / spend money at.
 * For now: just a placeable tile with a cost.
 */
public class Bar extends Room {

    public Bar(int roomId, int floor, int startX, int width, int buildCost) {
        this.roomId = roomId;
        this.floor = floor;
        this.startX = startX;
        this.width = width;
        this.buildCost = buildCost;
        this.type = RoomType.BAR;
        this.status = RoomStatus.VACANT;
    }
}
