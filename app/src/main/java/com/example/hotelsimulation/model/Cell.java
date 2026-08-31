package com.example.hotelsimulation.model;

import com.example.hotelsimulation.model.room.Room;

public class Cell {
    int x;
    int floor;
    Room room;


    public Cell(int floor, int x) {
        this.floor = floor;
        this.x = x;
        this.room = null;
    }

    public boolean isEmpty() {
        return room == null;
    }




}
