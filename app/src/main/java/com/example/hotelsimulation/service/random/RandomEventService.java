package com.example.hotelsimulation.service.random;

import com.example.hotelsimulation.event.random.EmergencyEvent;
import com.example.hotelsimulation.event.random.InspectionEvent;
import com.example.hotelsimulation.event.random.VipArrivedEvent;
import com.example.hotelsimulation.event.system.TickEvent;
import com.example.hotelsimulation.model.Finance;
import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Room;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.List;
import java.util.Random;

/**
 * Fires the occasional random event to keep a run lively. Tuned "rare":
 * a mandatory {@link #MIN_GAP_TICKS}-tick cooldown after each event, then a
 * per-tick {@link #EVENT_CHANCE_PER_TICK} roll — so events land roughly every
 * 2–3 in-game days (24 ticks = 1 day).
 *
 * It only DECIDES what happens (and computes outcomes/amounts that depend on
 * hotel state, like whether an inspection passes). GameManager subscribes to
 * the posted event and applies the money / reputation / seating effects and
 * shows the player a message — same division of labour as the other systems.
 *
 * Nothing fires until the hotel has at least one bedroom, and the costly
 * events (emergencies, inspections) are held back until the hotel has earned
 * its first money — a brand-new player who just spent their starting cash on
 * the tutorial isn't pushed into debt before any guest has paid. Until then a
 * roll that lands always brings a VIP instead.
 */
public class RandomEventService {

    /** Minimum ticks between events (1 in-game day). */
    private static final int MIN_GAP_TICKS = 24;
    /** Per-tick chance of an event once the cooldown has passed. */
    private static final float EVENT_CHANCE_PER_TICK = 0.03f;

    // Balanced money stakes.
    private static final int EMERGENCY_MIN_COST = 150;
    private static final int EMERGENCY_MAX_COST = 400;
    private static final float INSPECTION_STAKE = 200f;
    /** At most this many dirty (CLEANING) bedrooms still passes an inspection. */
    private static final int INSPECTION_DIRTY_ALLOWANCE = 1;
    private static final int VIP_MIN_BUDGET = 500;
    private static final int VIP_MAX_BUDGET = 1000;

    private static final String[] EMERGENCY_FLAVORS = {
            "A pipe burst on an upper floor!",
            "An electrical fault tripped the whole wing!",
            "The elevator jammed and needed an emergency callout!",
            "A guest flooded a bathroom!"
    };

    private final List<Room> rooms;
    /** Read-only: tells us whether the hotel has earned anything yet. */
    private final Finance finance;
    private final Random random;

    private int ticksSinceLastEvent = 0;

    public RandomEventService(List<Room> rooms, Finance finance) {
        this(rooms, finance, new Random());
    }

    /** Test-friendly constructor: pass a seeded Random for deterministic output. */
    public RandomEventService(List<Room> rooms, Finance finance, Random random) {
        this.rooms = rooms;
        this.finance = finance;
        this.random = random;
        EventBus.getDefault().register(this);
    }

    // Cooldown progress, exposed so a saved game resumes mid-cooldown.
    public int getTicksSinceLastEvent() { return ticksSinceLastEvent; }
    public void setTicksSinceLastEvent(int ticks) { ticksSinceLastEvent = Math.max(0, ticks); }

    /** Detach from the EventBus. Call when ending the playthrough. */
    public void shutdown() {
        if (EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().unregister(this);
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onTick(TickEvent event) {
        // No events until the hotel is actually a hotel.
        if (!hasBedroom()) return;

        ticksSinceLastEvent++;
        if (ticksSinceLastEvent < MIN_GAP_TICKS) return;
        if (random.nextFloat() >= EVENT_CHANCE_PER_TICK) return;

        ticksSinceLastEvent = 0;
        fireRandomEvent();
    }

    private void fireRandomEvent() {
        // No bills or fines before the first income — only the friendly event.
        if (finance.getTotalRevenue() <= 0f) {
            fireVip();
            return;
        }
        switch (random.nextInt(3)) {
            case 0:  fireEmergency();  break;
            case 1:  fireInspection(); break;
            default: fireVip();        break;
        }
    }

    private void fireEmergency() {
        int cost = EMERGENCY_MIN_COST
                + random.nextInt(EMERGENCY_MAX_COST - EMERGENCY_MIN_COST + 1);
        String flavor = EMERGENCY_FLAVORS[random.nextInt(EMERGENCY_FLAVORS.length)];
        String message = "Emergency! " + flavor + " Repairs cost $" + cost + ".";
        EventBus.getDefault().post(new EmergencyEvent(cost, message));
    }

    private void fireInspection() {
        int dirty = countDirtyBedrooms();
        // Cleaning takes time, so a big hotel always has a few rooms mid-clean:
        // allow up to a quarter of the bedrooms (never fewer than the base allowance).
        int allowance = Math.max(INSPECTION_DIRTY_ALLOWANCE, countBedrooms() / 4);
        boolean passed = dirty <= allowance;
        String message = passed
                ? "Health inspection passed — the place is spotless! Bonus $"
                        + (int) INSPECTION_STAKE + "."
                : "Health inspection FAILED — " + dirty
                        + " dirty rooms. Fined $" + (int) INSPECTION_STAKE + ".";
        EventBus.getDefault().post(new InspectionEvent(passed, INSPECTION_STAKE, message));
    }

    private void fireVip() {
        int budget = VIP_MIN_BUDGET
                + random.nextInt(VIP_MAX_BUDGET - VIP_MIN_BUDGET + 1);
        EventBus.getDefault().post(new VipArrivedEvent(budget));
    }

    // -------- helpers --------

    private int countDirtyBedrooms() {
        int dirty = 0;
        for (Room room : rooms) {
            if (room instanceof Bedroom && room.getStatus() == RoomStatus.CLEANING) {
                dirty++;
            }
        }
        return dirty;
    }

    private int countBedrooms() {
        int count = 0;
        for (Room room : rooms) {
            if (room instanceof Bedroom) count++;
        }
        return count;
    }

    private boolean hasBedroom() {
        for (Room room : rooms) {
            if (room instanceof Bedroom) return true;
        }
        return false;
    }
}
