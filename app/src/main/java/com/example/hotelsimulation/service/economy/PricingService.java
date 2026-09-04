package com.example.hotelsimulation.service.economy;

import com.example.hotelsimulation.event.system.TickEvent;
import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Room;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.List;

/**
 * Demand-based nightly pricing. Each tick it reads occupancy (occupied
 * bedrooms / total bedrooms) into a single demand multiplier that swings from
 * {@link #MIN_MULTIPLIER}× (empty hotel — discount to lure guests) to
 * {@link #MAX_MULTIPLIER}× (full — surge).
 *
 * That multiplier is applied to each room's OWN size-based base price, so a
 * 3-cell suite always costs more than a 1-cell single while both still move
 * with demand. Only VACANT bedrooms are repriced — an OCCUPIED guest keeps the
 * rate they booked at until checkout (GameManager charges
 * bedroom.getPricePerNight() then, and we never touch occupied rooms).
 * CLEANING rooms aren't bookable, so they're skipped too.
 *
 * {@code basePrice} passed in is the reference (standard 1-cell) base — used
 * only for the "rooms from $X" UI readout, not for repricing. Registers itself
 * on the EventBus; call {@link #shutdown()} to detach.
 */
public class PricingService {

    /** Rate floor as a fraction of base (empty hotel). */
    private static final float MIN_MULTIPLIER = 0.75f;
    /** Rate ceiling as a fraction of base (full hotel). */
    private static final float MAX_MULTIPLIER = 1.5f;

    private final List<Room> rooms;
    private final int basePrice;
    private int currentRate;

    public PricingService(List<Room> rooms, int basePrice) {
        this.rooms = rooms;
        this.basePrice = basePrice;
        this.currentRate = basePrice;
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
        recomputeAndApply();
    }

    /** The nightly rate demand is currently asking for. Handy for a UI readout. */
    public int getCurrentRate() {
        return currentRate;
    }

    private void recomputeAndApply() {
        int total = 0;
        int occupied = 0;
        for (Room room : rooms) {
            if (!(room instanceof Bedroom)) continue;
            total++;
            if (room.getStatus() == RoomStatus.OCCUPIED) occupied++;
        }

        if (total == 0) {
            currentRate = basePrice;   // no rooms yet — show the base rate
            return;
        }

        float occupancy = occupied / (float) total;
        float multiplier = MIN_MULTIPLIER + (MAX_MULTIPLIER - MIN_MULTIPLIER) * occupancy;
        // Reference rate for the UI: what a standard (base-priced) room costs now.
        currentRate = Math.round(basePrice * multiplier);

        // Each vacant room is repriced from its OWN size-based base, so a suite
        // always costs more than a single. Occupied guests keep the price they
        // booked at (we never touch non-vacant rooms).
        for (Room room : rooms) {
            if (room instanceof Bedroom && room.getStatus() == RoomStatus.VACANT) {
                Bedroom bedroom = (Bedroom) room;
                bedroom.setPricePerNight(Math.round(bedroom.getBasePrice() * multiplier));
            }
        }
    }
}
