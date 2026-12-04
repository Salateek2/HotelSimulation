package com.example.hotelsimulation.persistence;

import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.room.Bar;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Elevator;
import com.example.hotelsimulation.model.room.Lobby;
import com.example.hotelsimulation.model.room.Restaurant;
import com.example.hotelsimulation.model.room.Room;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

public class SaveCodecTest {

    private static final float EPS = 0.0001f;

    private static Room roundTrip(Room room) throws JSONException {
        // Go through a string so we test what actually lands on disk.
        String json = SaveCodec.roomToJson(room).toString();
        return SaveCodec.roomFromJson(new JSONObject(json));
    }

    @Test
    public void bedroomWithGuestRoundTrips() throws JSONException {
        Bedroom b = new Bedroom(7, 2, 3, 2, 150, 900);
        b.setPricePerNight(170);
        b.setCleaningWork(4);
        Guest g = new Guest("Ada", 36, 250f, true);
        g.setTicksRemaining(12);
        g.setSatisfaction(0.42f);
        g.setHunger(0.6f);
        g.setHungry(true);
        g.setHasComplained(true);
        g.setRoomId(7);
        b.setCurrentGuest(g);
        b.setStatus(RoomStatus.OCCUPIED);

        Bedroom out = (Bedroom) roundTrip(b);
        assertEquals(7, out.getRoomId());
        assertEquals(2, out.getFloor());
        assertEquals(3, out.getStartX());
        assertEquals(2, out.getWidth());
        assertEquals(150, out.getBasePrice());
        assertEquals(170, out.getPricePerNight());
        assertEquals(900, out.getBuildCost());
        assertEquals(4, out.getCleaningWork());
        assertEquals(RoomStatus.OCCUPIED, out.getStatus());

        Guest og = out.getCurrentGuest();
        assertNotNull(og);
        assertEquals("Ada", og.getName());
        assertEquals(36, og.getStayDuration());
        assertEquals(12, og.getTicksRemaining());
        assertEquals(0.42f, og.getSatisfaction(), EPS);
        assertEquals(0.6f, og.getHunger(), EPS);
        assertTrue(og.isHungry());
        assertTrue(og.isVip());
        assertTrue(og.hasComplained());
        assertEquals(7, og.getRoomId());
        assertEquals(250f, og.getDailyBudget(), EPS);
    }

    @Test
    public void occupiedBedroomWithoutGuestLoadsAsCleaning() throws JSONException {
        Bedroom b = new Bedroom(1, 0, 0, 1, 100, 500);
        b.setStatus(RoomStatus.OCCUPIED);   // inconsistent: no guest
        Bedroom out = (Bedroom) roundTrip(b);
        assertEquals(RoomStatus.CLEANING, out.getStatus());
        assertNull(out.getCurrentGuest());
    }

    @Test
    public void vacantBedroomStaysVacant() throws JSONException {
        Bedroom out = (Bedroom) roundTrip(new Bedroom(1, 0, 0, 1, 100, 500));
        assertEquals(RoomStatus.VACANT, out.getStatus());
    }

    @Test
    public void otherRoomKindsRoundTrip() throws JSONException {
        Restaurant r = (Restaurant) roundTrip(new Restaurant(2, 1, 4, 3, 1200));
        assertEquals(3, r.getWidth());
        assertEquals(6, r.getCapacity());
        assertEquals(1200, r.getBuildCost());

        Bar bar = (Bar) roundTrip(new Bar(3, 1, 0, 2, 800));
        assertEquals(4, bar.getCapacity());

        Elevator e = (Elevator) roundTrip(new Elevator(4, 3, 9, 300));
        assertEquals(3, e.getFloor());
        assertEquals(9, e.getStartX());
        assertEquals(1, e.getWidth());
    }

    @Test
    public void lobbyRoundTrips() throws JSONException {
        Lobby lobby = new Lobby();
        lobby.setFloor(0);
        lobby.setStartX(0);
        Room out = roundTrip(lobby);
        assertTrue(out instanceof Lobby);
        assertEquals(2, out.getWidth());
    }

    @Test(expected = JSONException.class)
    public void unknownKindIsRejected() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("kind", "CASINO");
        o.put("id", 1);
        o.put("floor", 0);
        o.put("startX", 0);
        o.put("width", 1);
        o.put("buildCost", 0);
        SaveCodec.roomFromJson(o);
    }

    @Test(expected = JSONException.class)
    public void unknownStatusIsRejected() throws JSONException {
        JSONObject o = SaveCodec.roomToJson(new Bedroom(1, 0, 0, 1, 100, 500));
        o.put("status", "ON_FIRE");
        SaveCodec.roomFromJson(o);
    }
}
