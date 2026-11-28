package com.example.hotelsimulation.service.staff;

import com.example.hotelsimulation.event.roomrelated.RoomCleanedEvent;
import com.example.hotelsimulation.event.system.TickEvent;
import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Room;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.List;

/**
 * Per-tick cleaning + happiness update for the hotel.
 *
 * Each tick:
 *   1. For every floor, each cleaner does one tick of work on one CLEANING
 *      bedroom (oldest-first by room id). A room needs
 *      {@link #CLEAN_TICKS_PER_CELL} ticks of work per cell of width; once
 *      done it goes back to VACANT and a {@link RoomCleanedEvent} is posted
 *      so other systems (and the UI) can react.
 *   2. Guests on floors that have at least one cleaner get a small
 *      satisfaction nudge upward; guests on floors with no cleaners drift
 *      down. Satisfaction is clamped to [0, 1]; GuestNeedsService turns low
 *      satisfaction into complaints and early departures.
 */
public class CleaningService {

    /** Satisfaction change per tick when a guest's floor has any cleaner. */
    private static final float HAPPINESS_GAIN_PER_TICK = 0.01f;
    /** Satisfaction change per tick when a guest's floor has zero cleaners. */
    private static final float HAPPINESS_DECAY_PER_TICK = 0.02f;

    /** Cleaner-ticks needed to clean a bedroom, per cell of its width. */
    public static final int CLEAN_TICKS_PER_CELL = 4;

    private final StaffService staffService;
    /** Caller-owned room list. We never mutate it; we only read it each tick. */
    private final List<Room> rooms;

    public CleaningService(StaffService staffService, List<Room> rooms) {
        this.staffService = staffService;
        this.rooms = rooms;
        EventBus.getDefault().register(this);
    }

    /** Detach from the EventBus. Call when ending the playthrough. */
    public void shutdown() {
        if (EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().unregister(this);
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onTick(TickEvent event) {
        cleanRooms();
        updateGuestHappiness();
    }

    // -------- Throughput: dirty rooms back to vacant --------

    private void cleanRooms() {
        for (Room room : rooms) {
            if (!(room instanceof Bedroom)) continue;
            Bedroom bedroom = (Bedroom) room;
            if (bedroom.getStatus() != RoomStatus.CLEANING) continue;

            // Capacity check: do we have an unused cleaner on this floor this tick?
            int floor = bedroom.getFloor();
            if (!consumeCleanerSlot(floor)) continue;

            // One cleaner does one tick of work on one room. Bigger rooms
            // take longer, so a busy floor is worth a second cleaner.
            int work = bedroom.getCleaningWork() + 1;
            if (work < bedroom.getWidth() * CLEAN_TICKS_PER_CELL) {
                bedroom.setCleaningWork(work);
                continue;
            }

            bedroom.setCleaningWork(0);
            bedroom.setStatus(RoomStatus.VACANT);
            EventBus.getDefault().post(new RoomCleanedEvent(bedroom));
        }
        // Reset per-tick capacity tracker for next tick.
        usedThisTick.clear();
    }

    /**
     * Treat each cleaner as a "1 room per tick" capacity. Returns true if a
     * cleaner on the given floor still has unused capacity this tick.
     */
    private final java.util.Map<Integer, Integer> usedThisTick = new java.util.HashMap<>();
    private boolean consumeCleanerSlot(int floor) {
        int capacity = staffService.getCleanerCount(floor);
        int used = usedThisTick.getOrDefault(floor, 0);
        if (used >= capacity) return false;
        usedThisTick.put(floor, used + 1);
        return true;
    }

    // -------- Happiness: floor cleaners nudge guest satisfaction --------

    private void updateGuestHappiness() {
        for (Room room : rooms) {
            if (!(room instanceof Bedroom)) continue;
            Bedroom bedroom = (Bedroom) room;
            Guest guest = bedroom.getCurrentGuest();
            if (guest == null) continue;

            float delta = staffService.getCleanerCount(bedroom.getFloor()) > 0
                    ?  HAPPINESS_GAIN_PER_TICK
                    : -HAPPINESS_DECAY_PER_TICK;

            float updated = guest.getSatisfaction() + delta;
            if (updated < 0f) updated = 0f;
            if (updated > 1f) updated = 1f;
            guest.setSatisfaction(updated);
        }
    }
}
