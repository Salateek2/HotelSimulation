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

/**
 * Converts rooms (and the guest staying in a bedroom) to and from JSON for the
 * save file. GameManager composes these into the full save.
 */
public final class SaveCodec {

    private static final String KIND_LOBBY      = "LOBBY";
    private static final String KIND_BEDROOM    = "BEDROOM";
    private static final String KIND_RESTAURANT = "RESTAURANT";
    private static final String KIND_BAR        = "BAR";
    private static final String KIND_ELEVATOR   = "ELEVATOR";

    private SaveCodec() {}

    public static JSONObject roomToJson(Room room) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("kind", kindOf(room));
        o.put("id", room.getRoomId());
        o.put("floor", room.getFloor());
        o.put("startX", room.getStartX());
        o.put("width", room.getWidth());
        o.put("buildCost", room.getBuildCost());

        if (room instanceof Bedroom) {
            Bedroom b = (Bedroom) room;
            o.put("basePrice", b.getBasePrice());
            o.put("pricePerNight", b.getPricePerNight());
            o.put("status", b.getStatus().name());
            o.put("cleaningWork", b.getCleaningWork());
            if (b.getCurrentGuest() != null) {
                o.put("guest", guestToJson(b.getCurrentGuest()));
            }
        }
        return o;
    }

    public static Room roomFromJson(JSONObject o) throws JSONException {
        String kind   = o.getString("kind");
        int id        = o.getInt("id");
        int floor     = o.getInt("floor");
        int startX    = o.getInt("startX");
        int width     = o.getInt("width");
        int buildCost = o.getInt("buildCost");

        switch (kind) {
            case KIND_LOBBY: {
                Lobby lobby = new Lobby();
                lobby.setFloor(floor);
                lobby.setStartX(startX);
                return lobby;
            }
            case KIND_BEDROOM: {
                Bedroom b = new Bedroom(id, floor, startX, width,
                        o.getInt("basePrice"), buildCost);
                b.setPricePerNight(o.getInt("pricePerNight"));
                b.setCleaningWork(o.optInt("cleaningWork", 0));
                RoomStatus status;
                try {
                    status = RoomStatus.valueOf(o.getString("status"));
                } catch (IllegalArgumentException e) {
                    throw new JSONException("Unknown room status: " + o.getString("status"));
                }
                if (o.has("guest")) {
                    b.setCurrentGuest(guestFromJson(o.getJSONObject("guest")));
                    status = RoomStatus.OCCUPIED;
                } else if (status == RoomStatus.OCCUPIED) {
                    status = RoomStatus.CLEANING;   // occupied with nobody in it: treat as dirty
                }
                b.setStatus(status);
                return b;
            }
            case KIND_RESTAURANT:
                return new Restaurant(id, floor, startX, width, buildCost);
            case KIND_BAR:
                return new Bar(id, floor, startX, width, buildCost);
            case KIND_ELEVATOR:
                return new Elevator(id, floor, startX, buildCost);
            default:
                throw new JSONException("Unknown room kind: " + kind);
        }
    }

    private static String kindOf(Room room) throws JSONException {
        if (room instanceof Lobby)      return KIND_LOBBY;
        if (room instanceof Bedroom)    return KIND_BEDROOM;
        if (room instanceof Restaurant) return KIND_RESTAURANT;
        if (room instanceof Bar)        return KIND_BAR;
        if (room instanceof Elevator)   return KIND_ELEVATOR;
        throw new JSONException("Can't save room type: " + room.getClass().getSimpleName());
    }

    private static JSONObject guestToJson(Guest g) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("name", g.getName());
        o.put("stayDuration", g.getStayDuration());
        o.put("ticksRemaining", g.getTicksRemaining());
        o.put("satisfaction", g.getSatisfaction());
        o.put("vip", g.isVip());
        o.put("hungry", g.isHungry());
        o.put("hunger", g.getHunger());
        o.put("hasComplained", g.hasComplained());
        o.put("roomId", g.getRoomId());
        o.put("dailyBudget", g.getDailyBudget());
        return o;
    }

    private static Guest guestFromJson(JSONObject o) throws JSONException {
        Guest g = new Guest(
                o.getString("name"),
                o.getInt("stayDuration"),
                (float) o.getDouble("dailyBudget"),
                o.getBoolean("vip"));
        g.setTicksRemaining(o.getInt("ticksRemaining"));
        g.setSatisfaction((float) o.getDouble("satisfaction"));
        g.setHungry(o.getBoolean("hungry"));
        g.setHunger((float) o.getDouble("hunger"));
        g.setHasComplained(o.getBoolean("hasComplained"));
        g.setRoomId(o.getInt("roomId"));
        return g;
    }
}
