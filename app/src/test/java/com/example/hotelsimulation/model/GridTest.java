package com.example.hotelsimulation.model;

import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Lobby;
import com.example.hotelsimulation.model.room.Room;

import org.junit.Test;

import static org.junit.Assert.*;

public class GridTest {

    private static Room bedroom(int width) {
        return new Bedroom(1, 0, 0, width, 100, 500);
    }

    @Test
    public void placeCoversEveryCellOfWideRoom() {
        Grid g = new Grid(3, 10);
        Room lobby = new Lobby();
        g.place(lobby, 0, 0);
        assertSame(lobby, g.getRoomAt(0, 0));
        assertSame(lobby, g.getRoomAt(0, 1));
        assertNull(g.getRoomAt(0, 2));
        assertEquals(0, lobby.getFloor());
        assertEquals(0, lobby.getStartX());
    }

    @Test
    public void placeUpdatesRoomPosition() {
        Grid g = new Grid(3, 10);
        Room r = bedroom(2);
        g.place(r, 2, 5);
        assertEquals(2, r.getFloor());
        assertEquals(5, r.getStartX());
        assertTrue(g.isOccupied(2, 6));
    }

    @Test
    public void cannotPlaceOverlapping() {
        Grid g = new Grid(3, 10);
        g.place(bedroom(3), 1, 2);
        assertFalse(g.canPlace(bedroom(1), 1, 4));
        assertFalse(g.canPlace(bedroom(2), 1, 1));
        assertTrue(g.canPlace(bedroom(2), 1, 5));
    }

    @Test
    public void cannotPlaceOffGrid() {
        Grid g = new Grid(3, 10);
        assertFalse(g.canPlace(bedroom(1), -1, 0));
        assertFalse(g.canPlace(bedroom(1), 3, 0));
        assertFalse(g.canPlace(bedroom(1), 0, -1));
        assertFalse(g.canPlace(bedroom(2), 0, 9));   // would overflow right edge
        assertTrue(g.canPlace(bedroom(1), 0, 9));
    }

    @Test(expected = IllegalStateException.class)
    public void placeThrowsWhenItDoesNotFit() {
        Grid g = new Grid(3, 10);
        g.place(bedroom(1), 0, 0);
        g.place(bedroom(1), 0, 0);
    }

    @Test
    public void removeFreesAllCells() {
        Grid g = new Grid(3, 10);
        Room r = bedroom(3);
        g.place(r, 1, 0);
        g.remove(r);
        for (int x = 0; x < 3; x++) assertFalse(g.isOccupied(1, x));
        assertTrue(g.canPlace(bedroom(3), 1, 0));
    }

    @Test
    public void lookupsOutsideGridAreSafe() {
        Grid g = new Grid(3, 10);
        assertFalse(g.isInside(3, 0));
        assertFalse(g.isOccupied(-1, 0));
        assertNull(g.getRoomAt(0, 10));
    }
}
