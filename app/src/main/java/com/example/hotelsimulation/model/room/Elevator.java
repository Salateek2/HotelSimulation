package com.example.hotelsimulation.model.room;

import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.enums.RoomType;

/**
 * A single-cell elevator shaft segment.
 *
 * Elevators can only be built on the rightmost column. To place an elevator
 * on floor F, there must already be one on floor F-1 (or F == 0). To build
 * any non-elevator room on floor F &gt;= 1, an elevator must exist at
 * (F, lastCol) — that's how upper floors stay reachable.
 *
 * The placement rules themselves live in GameManager so they can be applied
 * uniformly from the build menu and any future programmatic placement.
 */
public class Elevator extends Room {

    public Elevator(int roomId, int floor, int startX, int buildCost) {
        this.roomId = roomId;
        this.floor = floor;
        this.startX = startX;
        this.width = 1;
        this.buildCost = buildCost;
        this.type = RoomType.ELEVATOR;
        this.status = RoomStatus.VACANT;
    }
}
