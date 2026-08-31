package com.example.hotelsimulation.model.room;

import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.enums.RoomType;

public abstract class Room {

    protected int roomId;
    protected RoomStatus status;
    protected RoomType type;
    protected int width;
    protected int floor;
    protected int startX;
    int buildCost;

    // roomId
    public int getRoomId() { return roomId; }
    public void setRoomId(int roomId) { this.roomId = roomId; }

    // status
    public RoomStatus getStatus() { return status; }
    public void setStatus(RoomStatus status) { this.status = status; }

    // type
    public RoomType getType() { return type; }
    public void setType(RoomType type) { this.type = type; }

    // width
    public int getWidth() { return width; }
    public void setWidth(int width) { this.width = width; }

    // floor
    public int getFloor() { return floor; }
    public void setFloor(int floor) { this.floor = floor; }

    // startX
    public int getStartX() { return startX; }
    public void setStartX(int startX) { this.startX = startX; }
    public int getBuildCost() { return buildCost; }
    public void setBuildCost(int buildCost) { this.buildCost = buildCost; }
}
