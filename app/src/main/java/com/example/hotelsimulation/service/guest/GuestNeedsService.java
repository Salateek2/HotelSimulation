package com.example.hotelsimulation.service.guest;

import com.example.hotelsimulation.event.GuestComplaintEvent;
import com.example.hotelsimulation.event.GuestHungryEvent;
import com.example.hotelsimulation.event.GuestLeftEarlyEvent;
import com.example.hotelsimulation.event.restaurantrelated.MealOrderedEvent;
import com.example.hotelsimulation.event.restaurantrelated.RestaurantFullEvent;
import com.example.hotelsimulation.event.system.TickEvent;
import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Restaurant;
import com.example.hotelsimulation.model.room.Room;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-tick guest-needs + satisfaction consequences.
 *
 * Each tick, for every checked-in guest:
 *   1. Hunger rises. Crossing {@link #HUNGER_THRESHOLD} flips them to hungry
 *      and fires a one-shot {@link GuestHungryEvent}.
 *   2. If the hotel has anywhere to eat (any Restaurant or Bar), hungry
 *      guests are fed: hunger falls back toward zero and, once below the
 *      threshold, the hungry flag clears.
 *   3. A hungry, unfed guest bleeds extra satisfaction on top of whatever
 *      {@link com.example.hotelsimulation.service.staff.CleaningService} is
 *      already doing for cleanliness.
 *   4. Dropping below {@link #COMPLAINT_THRESHOLD} fires a one-shot
 *      {@link GuestComplaintEvent} — a warning the player can act on.
 *   5. Hitting rock bottom ({@link #LEAVE_THRESHOLD}) makes them walk out:
 *      we post {@link GuestLeftEarlyEvent} and let GameManager settle up.
 *
 * Mutations that change the room list (freeing the room, clearing the guest)
 * are NOT done here — we only flag leavers and post events after the loop, so
 * GameManager owns money + room state exactly like the normal checkout path.
 */
public class GuestNeedsService {

    // --- Hunger ---
    /** How much hunger builds each tick (0..1). ~0.03 ≈ hungry in ~17 ticks. */
    private static final float HUNGER_RISE_PER_TICK = 0.03f;
    /** At/above this, the guest is "hungry". */
    private static final float HUNGER_THRESHOLD = 0.5f;
    /** How fast a dining venue clears hunger once the guest is eating. */
    private static final float FEED_RATE_PER_TICK = 0.5f;

    // --- Satisfaction ---
    /** Extra satisfaction lost each tick while hungry and unfed. */
    private static final float HUNGRY_SATISFACTION_DRAIN = 0.02f;
    /** Small satisfaction bump on a tick where the guest is being fed. */
    private static final float FED_SATISFACTION_GAIN = 0.01f;
    /** Below this, the guest complains (once). */
    private static final float COMPLAINT_THRESHOLD = 0.3f;
    /** At/below this, the guest leaves early. */
    private static final float LEAVE_THRESHOLD = 0.05f;

    /** Caller-owned room list. We read it every tick; we never add/remove. */
    private final List<Room> rooms;
    /** Latch so the "restaurant full" warning fires once per over-capacity spell. */
    private boolean restaurantWasFull = false;
    /**
     * One entry per seat currently taken: the tick at which that diner finishes
     * and the seat frees up. Oldest first (every meal lasts the same time).
     */
    private final java.util.ArrayDeque<Long> seatFreeAtTick = new java.util.ArrayDeque<>();

    public GuestNeedsService(List<Room> rooms) {
        this.rooms = rooms;
        EventBus.getDefault().register(this);
    }

    /** Ticks at which the currently taken restaurant seats free up (for saving). */
    public List<Long> getSeatFreeTicks() {
        return new ArrayList<>(seatFreeAtTick);
    }

    /** Replace the taken-seat list (loading a save). Must be oldest first. */
    public void restoreSeatFreeTicks(List<Long> ticks) {
        seatFreeAtTick.clear();
        seatFreeAtTick.addAll(ticks);
    }

    /** Detach from the EventBus. Call when ending the playthrough. */
    public void shutdown() {
        if (EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().unregister(this);
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onTick(TickEvent event) {
        // Only Restaurants clear hunger, and only while a seat is free: each
        // meal holds its seat for Restaurant.MEAL_DURATION_TICKS. Bars are
        // leisure income (RestaurantService).
        while (!seatFreeAtTick.isEmpty() && seatFreeAtTick.peek() <= event.tickNumber) {
            seatFreeAtTick.poll();   // that diner finished; seat is free again
        }
        int restaurantCapacity = totalRestaurantCapacity();
        int freeSeats = Math.max(0, restaurantCapacity - seatFreeAtTick.size());
        int fedThisTick = 0;
        int unserved = 0;   // hungry guests turned away because restaurants were full

        // Collected during the loop, acted on after it, so we never mutate the
        // room list (or a guest's room) while iterating.
        List<GuestHungryEvent>   nowHungry  = null;
        List<GuestComplaintEvent> complaints = null;
        List<GuestLeftEarlyEvent> leavers    = null;
        List<MealOrderedEvent>    meals      = null;

        for (Room room : rooms) {
            if (!(room instanceof Bedroom)) continue;
            Bedroom bedroom = (Bedroom) room;
            Guest guest = bedroom.getCurrentGuest();
            if (guest == null) continue;

            // 1. Hunger rises.
            float hunger = clamp01(guest.getHunger() + HUNGER_RISE_PER_TICK);

            // 2. Feeding: a hungry guest eats only if a restaurant has a free
            //    seat this tick. Eating is a paid order — RestaurantService
            //    banks it. If every restaurant is full, the guest stays hungry.
            boolean beingFed = false;
            if (hunger >= HUNGER_THRESHOLD && restaurantCapacity > 0) {
                if (fedThisTick < freeSeats) {
                    beingFed = true;
                    fedThisTick++;
                    seatFreeAtTick.add(event.tickNumber + Restaurant.MEAL_DURATION_TICKS);
                    hunger = clamp01(hunger - FEED_RATE_PER_TICK);
                    if (meals == null) meals = new ArrayList<>();
                    meals.add(new MealOrderedEvent(guest, bedroom));
                } else {
                    unserved++;   // restaurants full — no seat for this guest
                }
            }
            guest.setHunger(hunger);

            // Latch the hungry flag; fire the event only on the fed→hungry edge.
            boolean hungryNow = hunger >= HUNGER_THRESHOLD;
            if (hungryNow && !guest.isHungry()) {
                guest.setHungry(true);
                if (nowHungry == null) nowHungry = new ArrayList<>();
                nowHungry.add(new GuestHungryEvent(guest, bedroom));
            } else if (!hungryNow && guest.isHungry()) {
                guest.setHungry(false);
            }

            // 3. Satisfaction: drain while hungry, small gain while eating.
            if (guest.isHungry() && !beingFed) {
                guest.setSatisfaction(clamp01(guest.getSatisfaction() - HUNGRY_SATISFACTION_DRAIN));
            } else if (beingFed) {
                guest.setSatisfaction(clamp01(guest.getSatisfaction() + FED_SATISFACTION_GAIN));
            }

            float sat = guest.getSatisfaction();

            // 5. Rock bottom -> leave early (checked before complaint so a
            //    leaver doesn't also get queued as a lingering complainer).
            if (sat <= LEAVE_THRESHOLD) {
                if (leavers == null) leavers = new ArrayList<>();
                leavers.add(new GuestLeftEarlyEvent(guest, bedroom));
                continue;
            }

            // 4. Unhappy -> complain once.
            if (sat < COMPLAINT_THRESHOLD && !guest.hasComplained()) {
                guest.setHasComplained(true);
                String reason = guest.isHungry() ? "hungry" : "unhappy";
                if (complaints == null) complaints = new ArrayList<>();
                complaints.add(new GuestComplaintEvent(guest, bedroom, reason));
            } else if (sat >= COMPLAINT_THRESHOLD && guest.hasComplained()) {
                // Recovered above the line — allow a fresh complaint later.
                guest.setHasComplained(false);
            }
        }

        // Post after the loop. GameManager reacts to leavers (money/room), the
        // UI reacts to hungry/complaint events for feedback.
        if (meals != null)      for (MealOrderedEvent e : meals)        EventBus.getDefault().post(e);
        if (nowHungry != null)  for (GuestHungryEvent e : nowHungry)    EventBus.getDefault().post(e);
        if (complaints != null) for (GuestComplaintEvent e : complaints) EventBus.getDefault().post(e);
        if (leavers != null)    for (GuestLeftEarlyEvent e : leavers)    EventBus.getDefault().post(e);

        // Restaurant-full warning: fire once when we start turning guests away,
        // reset when capacity catches up so it can warn again later.
        if (unserved > 0 && !restaurantWasFull) {
            restaurantWasFull = true;
            String msg = "Your restaurant is full — " + unserved
                    + (unserved == 1 ? " guest" : " guests")
                    + " went hungry. Build more dining space!";
            EventBus.getDefault().post(new RestaurantFullEvent(unserved, msg));
        } else if (unserved == 0) {
            restaurantWasFull = false;
        }
    }

    /** Combined seat count of all restaurants (0 if none). */
    private int totalRestaurantCapacity() {
        int total = 0;
        for (Room room : rooms) {
            if (room instanceof Restaurant) total += ((Restaurant) room).getCapacity();
        }
        return total;
    }

    private static float clamp01(float v) {
        if (v < 0f) return 0f;
        if (v > 1f) return 1f;
        return v;
    }
}
