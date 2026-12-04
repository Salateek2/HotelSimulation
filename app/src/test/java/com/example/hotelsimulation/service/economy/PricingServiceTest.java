package com.example.hotelsimulation.service.economy;

import com.example.hotelsimulation.event.system.TickEvent;
import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Lobby;
import com.example.hotelsimulation.model.room.Room;

import org.greenrobot.eventbus.EventBus;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class PricingServiceTest {

    private List<Room> rooms;
    private PricingService pricing;

    @Before
    public void setUp() {
        rooms = new ArrayList<>();
        pricing = new PricingService(rooms, 100);
    }

    @After
    public void tearDown() {
        pricing.shutdown();
    }

    private Bedroom bedroom(int basePrice, RoomStatus status) {
        Bedroom b = new Bedroom(rooms.size(), 0, rooms.size(), 1, basePrice, 500);
        b.setStatus(status);
        rooms.add(b);
        return b;
    }

    private void tick() {
        EventBus.getDefault().post(new TickEvent(1));
    }

    @Test
    public void noBedroomsShowsBaseRate() {
        rooms.add(new Lobby());
        tick();
        assertEquals(100, pricing.getCurrentRate());
    }

    @Test
    public void emptyHotelDiscountsToMinimum() {
        Bedroom a = bedroom(100, RoomStatus.VACANT);
        Bedroom b = bedroom(200, RoomStatus.VACANT);
        tick();
        assertEquals(75, pricing.getCurrentRate());
        assertEquals(75, a.getPricePerNight());
        assertEquals(150, b.getPricePerNight());
    }

    @Test
    public void halfFullScalesLinearly() {
        Bedroom vacant = bedroom(80, RoomStatus.VACANT);
        bedroom(100, RoomStatus.OCCUPIED);
        tick();
        // multiplier = 0.75 + 0.75 * 0.5 = 1.125
        assertEquals(113, pricing.getCurrentRate());
        assertEquals(90, vacant.getPricePerNight());
    }

    @Test
    public void occupiedAndCleaningRoomsKeepTheirPrice() {
        Bedroom occupied = bedroom(100, RoomStatus.OCCUPIED);
        Bedroom cleaning = bedroom(100, RoomStatus.CLEANING);
        occupied.setPricePerNight(123);
        cleaning.setPricePerNight(77);
        tick();
        assertEquals(123, occupied.getPricePerNight());
        assertEquals(77, cleaning.getPricePerNight());
    }

    @Test
    public void suiteAlwaysCostsMoreThanSingle() {
        Bedroom single = bedroom(100, RoomStatus.VACANT);
        Bedroom suite = bedroom(300, RoomStatus.VACANT);
        bedroom(100, RoomStatus.OCCUPIED);
        tick();
        assertTrue(suite.getPricePerNight() > single.getPricePerNight());
    }
}
