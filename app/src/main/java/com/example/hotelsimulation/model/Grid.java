package com.example.hotelsimulation.model;

import com.example.hotelsimulation.model.room.Room;

/**
 * The hotel as a 2D grid of cells.
 *
 *   floor 5  [ . . . . . . . . . . ]   <- top floor
 *   floor 4  [ . . . . . . . . . . ]
 *   floor 3  [ . . . . . . . . . . ]
 *   floor 2  [ . . . . . . . . . . ]
 *   floor 1  [ . . . . . . . . . . ]
 *   floor 0  [ L L . . . . . . . . ]   <- ground floor (Lobby spans 2 cells)
 *             col0 col1 ...     col9
 *
 * Each Cell holds a reference to the Room occupying it, or null if empty.
 * A wide room (like a 2-cell Lobby) is referenced by every cell it covers,
 * so multiple cells can point to the same Room object.
 */
public class Grid {

    private final int floors;
    private final int width;
    private final Cell[][] cells;

    public Grid(int floors, int width) {
        this.floors = floors;
        this.width = width;
        this.cells = new Cell[floors][width];

        for (int f = 0; f < floors; f++) {
            for (int x = 0; x < width; x++) {
                cells[f][x] = new Cell(f, x);
            }
        }
    }

    /**
     * Could `room` be placed starting at (floor, startX) without overflowing
     * the grid or colliding with another room?
     */
    public boolean canPlace(Room room, int floor, int startX) {
        // 1. floor must exist
        if (floor < 0 || floor >= floors) return false;

        // 2. room must fit horizontally
        if (startX < 0 || startX + room.getWidth() > width) return false;

        // 3. all the cells it would cover must be empty
        for (int x = startX; x < startX + room.getWidth(); x++) {
            if (cells[floor][x].room != null) return false;
        }
        return true;
    }

    /**
     * Place `room` starting at (floor, startX). Throws if it doesn't fit.
     * Callers should usually check canPlace() first.
     */
    public void place(Room room, int floor, int startX) {
        if (!canPlace(room, floor, startX)) {
            throw new IllegalStateException(
                    "Cannot place room at floor=" + floor + ", startX=" + startX);
        }
        for (int x = startX; x < startX + room.getWidth(); x++) {
            cells[floor][x].room = room;
        }
        room.setFloor(floor);
        room.setStartX(startX);
    }

    /** Clear every cell that `room` covers. No-op if it isn't on the grid. */
    public void remove(Room room) {
        for (int f = 0; f < floors; f++) {
            for (int x = 0; x < width; x++) {
                if (cells[f][x].room == room) cells[f][x].room = null;
            }
        }
    }

    /** Is (floor, col) a real cell that exists on this grid? */
    public boolean isInside(int floor, int col) {
        return floor >= 0 && floor < floors
                && col >= 0 && col < width;
    }

    /** Is the cell at (floor, col) currently occupied by a room? */
    public boolean isOccupied(int floor, int col) {
        if (!isInside(floor, col)) return false;
        return cells[floor][col].room != null;
    }

    /** What room is at (floor, col)? Null if empty or off-grid. */
    public Room getRoomAt(int floor, int col) {
        if (!isInside(floor, col)) return null;
        return cells[floor][col].room;
    }

    public int getFloors() { return floors; }
    public int getWidth() { return width; }
}
