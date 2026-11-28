package com.example.hotelsimulation.service.guest;

import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Room;
import com.example.hotelsimulation.service.core.CheckInService;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Decides whether a new guest shows up this tick, generates a randomized
 * guest profile, picks the best vacant bedroom they can afford, and hands
 * them off to {@link CheckInService} to actually be seated.
 *
 * "Best room they can afford" = the most expensive vacant bedroom whose
 * price is &lt;= their daily budget. That maximises hotel revenue while
 * still respecting what the guest is willing to pay.
 */
public class GuestService {

    // --- Tunables ---
    /** Chance per tick that a guest tries to arrive. */
    private static final float ARRIVAL_CHANCE_PER_TICK = 0.25f;
    /**
     * Nightly budget range for regular guests, inclusive. The roll is skewed
     * toward the low end (see generateRandomGuest): most guests want a standard
     * room, roughly half can stretch to a 2-cell room and about a quarter to a
     * 3-cell suite, so every bedroom size has real customers.
     */
    private static final int MIN_BUDGET = 100;
    private static final int MAX_BUDGET = 1000;
    /** VIPs are big spenders: their budget always covers a suite at normal demand. */
    private static final int VIP_MIN_BUDGET = 700;
    private static final int VIP_MAX_BUDGET = 1200;
    /**
     * Stay length is generated in whole nights. With 24 ticks = 1 day, a
     * "night" is 24 ticks. Stays span 1–3 nights.
     */
    private static final int MIN_NIGHTS = 1;
    private static final int MAX_NIGHTS = 3;
    private static final int TICKS_PER_NIGHT = 24;
    /** Chance any given arrival is a VIP. */
    private static final float VIP_CHANCE = 0.05f;

    // --- Reputation / word-of-mouth ---
    /** How much each unhappy early departure knocks the arrival rate down. */
    private static final float UNHAPPY_DEPARTURE_PENALTY = 0.15f;
    /** How much reputation recovers each tick back toward full. */
    private static final float REPUTATION_RECOVERY_PER_TICK = 0.01f;
    /** Reputation can't sink below this, so a hotel is never fully starved. */
    private static final float ARRIVAL_MULT_FLOOR = 0.4f;

    private final CheckInService checkInService;
    private final Random random;

    /**
     * Multiplies the base arrival chance. 1.0 = full reputation. Each unhappy
     * departure drops it; it drifts back up over time.
     */
    private float arrivalMultiplier = 1.0f;

    public GuestService(CheckInService checkInService) {
        this(checkInService, new Random());
    }

    /** Test-friendly constructor: pass a seeded Random for deterministic output. */
    public GuestService(CheckInService checkInService, Random random) {
        this.checkInService = checkInService;
        this.random = random;
    }

    /**
     * Tick-driven entry point. Rolls the arrival dice and, if a guest shows up,
     * tries to seat them. Returns true iff a guest was successfully checked in.
     *
     * @param guestId  unique id for the new guest (the caller owns the counter)
     * @param rooms    all rooms in the hotel; we'll filter to vacant bedrooms
     */
    public boolean tryArrival(int guestId, List<Room> rooms) {
        // Reputation heals a little every tick, whether or not a guest shows up.
        arrivalMultiplier = Math.min(1.0f, arrivalMultiplier + REPUTATION_RECOVERY_PER_TICK);

        float effectiveChance = ARRIVAL_CHANCE_PER_TICK * arrivalMultiplier;
        if (random.nextFloat() >= effectiveChance) return false;

        // 1. Generate a prospective guest with random budget/stay/VIP-ness.
        Guest guest = generateRandomGuest(guestId);

        // 2. Find a bedroom they can afford. If nothing fits, they walk away.
        Bedroom chosen = pickRoomFor(guest, rooms);
        if (chosen == null) return false;

        // 3. Delegate the actual seating + GuestArrivedEvent posting.
        return checkInService.checkIn(guest, chosen);
    }

    /**
     * Register a word-of-mouth hit: an unhappy guest just walked out, so new
     * guests are a bit less likely to show up until reputation recovers.
     */
    public void registerUnhappyDeparture() {
        arrivalMultiplier = Math.max(ARRIVAL_MULT_FLOOR,
                arrivalMultiplier - UNHAPPY_DEPARTURE_PENALTY);
    }

    /**
     * Give reputation a bump — e.g. a passed inspection or a happy VIP. Caps at
     * full (1.0); mainly this speeds recovery from earlier dips.
     */
    public void boostReputation() {
        arrivalMultiplier = Math.min(1.0f,
                arrivalMultiplier + UNHAPPY_DEPARTURE_PENALTY);
    }

    /** Current reputation multiplier (1.0 = full). Handy for a UI readout. */
    public float getArrivalMultiplier() { return arrivalMultiplier; }

    /** Restore reputation from a save, kept inside its legal range. */
    public void setArrivalMultiplier(float value) {
        arrivalMultiplier = Math.max(ARRIVAL_MULT_FLOOR, Math.min(1.0f, value));
    }

    /** Build a fresh guest with randomized budget, stay length, and VIP status. */
    public Guest generateRandomGuest(int guestId) {
        boolean vip  = random.nextFloat() < VIP_CHANCE;
        int budget;
        if (vip) {
            budget = VIP_MIN_BUDGET + random.nextInt(VIP_MAX_BUDGET - VIP_MIN_BUDGET + 1);
        } else {
            // Lower of two rolls: budgets cluster near the bottom of the range,
            // with a thinning tail of guests who can afford the bigger rooms.
            int span = MAX_BUDGET - MIN_BUDGET + 1;
            budget = MIN_BUDGET + Math.min(random.nextInt(span), random.nextInt(span));
        }
        int nights   = MIN_NIGHTS + random.nextInt(MAX_NIGHTS - MIN_NIGHTS + 1);
        int stay     = nights * TICKS_PER_NIGHT;   // always a whole number of nights
        String name  = (vip ? "VIP #" : "Guest #") + guestId;
        return new Guest(name, stay, budget, vip);
    }

    /**
     * Pick the most expensive vacant bedroom the guest can afford. Returns null
     * if there are no bedrooms, none are vacant, or all vacant ones are too
     * pricey for this guest.
     */
    public Bedroom pickRoomFor(Guest guest, List<Room> rooms) {
        List<Bedroom> affordable = new ArrayList<>();
        for (Room room : rooms) {
            if (!(room instanceof Bedroom)) continue;
            Bedroom bedroom = (Bedroom) room;
            // Must be truly available: VACANT means no guest AND already cleaned.
            // A CLEANING room has no current guest but isn't rentable yet.
            if (bedroom.getStatus() != RoomStatus.VACANT) continue;
            if (bedroom.getPricePerNight() > guest.getDailyBudget()) continue;
            affordable.add(bedroom);
        }
        if (affordable.isEmpty()) return null;

        Bedroom best = affordable.get(0);
        for (Bedroom b : affordable) {
            if (b.getPricePerNight() > best.getPricePerNight()) best = b;
        }
        return best;
    }
}
