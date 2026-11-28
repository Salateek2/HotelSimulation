package com.example.hotelsimulation.service.staff;

import com.example.hotelsimulation.event.staffrelated.StaffHiredEvent;
import com.example.hotelsimulation.model.enums.StaffRole;

import org.greenrobot.eventbus.EventBus;

import java.util.HashMap;
import java.util.Map;

/**
 * Tracks how many cleaners are assigned to each floor.
 *
 * Cleaners are floor-bound by design — one squad per floor, no shared pool.
 * That means a 6-floor hotel needs up to 6 separate squads, and the player
 * is incentivised to fill a floor before opening the next (otherwise they
 * pay a cleaner for a near-empty floor).
 *
 * State is intentionally a simple {@code Map<floor, count>} — cleaners don't
 * have individual identity (no names, no fatigue) yet. When that changes,
 * swap the value type for a {@code List&lt;Cleaner&gt;}.
 */
public class StaffService {

    private final Map<Integer, Integer> cleanersByFloor = new HashMap<>();

    /** Hire one cleaner for the given floor. Returns the new headcount on that floor. */
    public int hireCleaner(int floor) {
        int current = cleanersByFloor.getOrDefault(floor, 0);
        int next = current + 1;
        cleanersByFloor.put(floor, next);
        EventBus.getDefault().post(new StaffHiredEvent(StaffRole.CLEANER, floor, next));
        return next;
    }

    /**
     * Fire one cleaner from the given floor. Returns the new headcount, or
     * -1 if there were no cleaners to fire.
     */
    public int fireCleaner(int floor) {
        int current = cleanersByFloor.getOrDefault(floor, 0);
        if (current <= 0) return -1;
        int next = current - 1;
        if (next == 0) cleanersByFloor.remove(floor);
        else           cleanersByFloor.put(floor, next);
        return next;
    }

    /** Set a floor's headcount directly (loading a save). No hire event, no cost. */
    public void setCleanerCount(int floor, int count) {
        if (count <= 0) cleanersByFloor.remove(floor);
        else            cleanersByFloor.put(floor, count);
    }

    public int getCleanerCount(int floor) {
        return cleanersByFloor.getOrDefault(floor, 0);
    }

    /** Total cleaners across all floors. */
    public int getTotalCleaners() {
        int total = 0;
        for (int c : cleanersByFloor.values()) total += c;
        return total;
    }
}
