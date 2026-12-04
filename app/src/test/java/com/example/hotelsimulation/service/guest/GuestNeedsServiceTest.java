package com.example.hotelsimulation.service.guest;

import com.example.hotelsimulation.EventRecorder;
import com.example.hotelsimulation.event.GuestComplaintEvent;
import com.example.hotelsimulation.event.GuestHungryEvent;
import com.example.hotelsimulation.event.GuestLeftEarlyEvent;
import com.example.hotelsimulation.event.restaurantrelated.MealOrderedEvent;
import com.example.hotelsimulation.event.restaurantrelated.RestaurantFullEvent;
import com.example.hotelsimulation.event.system.TickEvent;
import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Restaurant;
import com.example.hotelsimulation.model.room.Room;

import org.greenrobot.eventbus.EventBus;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class GuestNeedsServiceTest {

    private static final float EPS = 0.0001f;

    private List<Room> rooms;
    private GuestNeedsService needs;
    private EventRecorder recorder;

    @Before
    public void setUp() {
        rooms = new ArrayList<>();
        needs = new GuestNeedsService(rooms);
        recorder = EventRecorder.start();
    }

    @After
    public void tearDown() {
        needs.shutdown();
        recorder.stop();
    }

    private Guest guestInRoom(float hunger, float satisfaction) {
        Bedroom b = new Bedroom(rooms.size(), 0, rooms.size(), 1, 100, 500);
        Guest g = new Guest("Guest" + rooms.size(), 48, 200f, false);
        g.setHunger(hunger);
        g.setSatisfaction(satisfaction);
        g.setRoomId(b.getRoomId());
        b.setCurrentGuest(g);
        b.setStatus(RoomStatus.OCCUPIED);
        rooms.add(b);
        return g;
    }

    private void addRestaurant(int width) {
        rooms.add(new Restaurant(100 + rooms.size(), 0, 9, width, 1000));
    }

    private void tick(long n) {
        EventBus.getDefault().post(new TickEvent(n));
    }

    @Test
    public void hungerRisesEachTick() {
        Guest g = guestInRoom(0f, 1f);
        tick(1);
        assertEquals(0.03f, g.getHunger(), EPS);
        assertFalse(g.isHungry());
    }

    @Test
    public void crossingThresholdWithoutRestaurantFiresHungryOnceAndDrains() {
        Guest g = guestInRoom(0.48f, 1f);
        tick(1);
        assertTrue(g.isHungry());
        assertEquals(0.98f, g.getSatisfaction(), EPS);
        tick(2);
        assertEquals(1, recorder.of(GuestHungryEvent.class).size());
        assertEquals(0.96f, g.getSatisfaction(), EPS);
    }

    @Test
    public void restaurantFeedsHungryGuestAndOrdersMeal() {
        addRestaurant(1);
        Guest g = guestInRoom(0.48f, 0.9f);
        tick(1);
        assertFalse(g.isHungry());
        assertEquals(0.01f, g.getHunger(), EPS);
        assertEquals(0.91f, g.getSatisfaction(), EPS);
        assertEquals(1, recorder.of(MealOrderedEvent.class).size());
        assertEquals(Arrays.asList(1L + Restaurant.MEAL_DURATION_TICKS), needs.getSeatFreeTicks());
    }

    @Test
    public void fullRestaurantTurnsGuestsAwayAndWarnsOnce() {
        addRestaurant(1);                 // 2 seats
        Guest a = guestInRoom(0.6f, 1f);
        Guest b = guestInRoom(0.6f, 1f);
        Guest c = guestInRoom(0.6f, 1f);
        tick(1);

        assertEquals(2, recorder.of(MealOrderedEvent.class).size());
        List<RestaurantFullEvent> full = recorder.of(RestaurantFullEvent.class);
        assertEquals(1, full.size());
        assertEquals(1, full.get(0).unserved);
        assertTrue(c.isHungry());
        assertFalse(a.isHungry());
        assertFalse(b.isHungry());

        tick(2);   // still full, c still unserved: no second warning
        assertEquals(1, recorder.of(RestaurantFullEvent.class).size());
    }

    @Test
    public void seatsFreeUpAfterMealDuration() {
        addRestaurant(1);
        guestInRoom(0.6f, 1f);
        guestInRoom(0.6f, 1f);
        Guest late = guestInRoom(0.6f, 1f);
        tick(1);
        assertTrue(late.isHungry());

        for (long t = 2; t < 1 + Restaurant.MEAL_DURATION_TICKS; t++) tick(t);
        assertTrue("seats still taken", late.isHungry());

        tick(1 + Restaurant.MEAL_DURATION_TICKS);
        assertFalse("fed once a seat frees", late.isHungry());
    }

    @Test
    public void unhappyHungryGuestComplainsOnce() {
        Guest g = guestInRoom(0.6f, 0.31f);
        tick(1);
        tick(2);
        List<GuestComplaintEvent> complaints = recorder.of(GuestComplaintEvent.class);
        assertEquals(1, complaints.size());
        assertEquals("hungry", complaints.get(0).reason);
        assertTrue(g.hasComplained());
    }

    @Test
    public void complaintLatchResetsAfterRecovery() {
        Guest g = guestInRoom(0f, 0.5f);
        g.setHasComplained(true);
        tick(1);
        assertFalse(g.hasComplained());
    }

    @Test
    public void rockBottomGuestLeavesWithoutComplaining() {
        guestInRoom(0.6f, 0.06f);
        tick(1);
        assertEquals(1, recorder.of(GuestLeftEarlyEvent.class).size());
        assertTrue(recorder.of(GuestComplaintEvent.class).isEmpty());
    }

    @Test
    public void emptyBedroomsAreIgnored() {
        rooms.add(new Bedroom(1, 0, 0, 1, 100, 500));
        tick(1);
        assertTrue(recorder.of(Object.class).size() <= 1);   // only the tick itself
    }

    @Test
    public void seatStateRoundTripsForSaving() {
        needs.restoreSeatFreeTicks(Arrays.asList(5L, 7L));
        assertEquals(Arrays.asList(5L, 7L), needs.getSeatFreeTicks());
    }
}
