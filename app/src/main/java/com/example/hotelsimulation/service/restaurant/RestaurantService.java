package com.example.hotelsimulation.service.restaurant;

import com.example.hotelsimulation.event.financerelated.PaymentReceivedEvent;
import com.example.hotelsimulation.event.restaurantrelated.MealOrderedEvent;
import com.example.hotelsimulation.event.system.TickEvent;
import com.example.hotelsimulation.model.Finance;
import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.room.Bar;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Room;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.List;
import java.util.Random;

/**
 * Turns dining venues into income. Two independent revenue streams:
 *
 *   RESTAURANT — hunger-driven. When GuestNeedsService feeds a hungry guest
 *   it posts a {@link MealOrderedEvent}; we bank {@link #RESTAURANT_MEAL_PRICE}
 *   for it. (GuestNeedsService only feeds when a Restaurant exists, so a
 *   MealOrderedEvent already implies one is present.)
 *
 *   BAR — leisure-driven, independent of hunger. Each tick, up to the bars'
 *   combined capacity, checked-in guests have a small chance to pop down for a
 *   drink: they spend {@link #BAR_DRINK_PRICE} and gain a little satisfaction
 *   ({@link #BAR_HAPPINESS_BONUS}), so a bar both earns money and keeps guests
 *   happy.
 *
 * Both streams add to {@link Finance} directly (same pattern as WageService)
 * and post a {@link PaymentReceivedEvent} so the money readout refreshes and
 * a "+$X" floater appears over the guest's room. Registers itself on the
 * EventBus; call {@link #shutdown()} to detach.
 */
public class RestaurantService {

    /** Flat price a guest pays for a restaurant meal. */
    private static final float RESTAURANT_MEAL_PRICE = 30f;
    /** Flat price a guest pays for a bar drink. */
    private static final float BAR_DRINK_PRICE = 15f;
    /** Per-guest, per-tick chance of visiting the bar (when one exists). */
    private static final float BAR_VISIT_CHANCE = 0.05f;
    /** Satisfaction a guest gains from a bar visit (leisure keeps them happy). */
    private static final float BAR_HAPPINESS_BONUS = 0.05f;

    private final Finance finance;
    /** Caller-owned room list. Read each tick; never mutated here. */
    private final List<Room> rooms;
    private final Random random;

    public RestaurantService(Finance finance, List<Room> rooms) {
        this(finance, rooms, new Random());
    }

    /** Test-friendly constructor: pass a seeded Random for deterministic output. */
    public RestaurantService(Finance finance, List<Room> rooms, Random random) {
        this.finance = finance;
        this.rooms = rooms;
        this.random = random;
        EventBus.getDefault().register(this);
    }

    /** Detach from the EventBus. Call when ending the playthrough. */
    public void shutdown() {
        if (EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().unregister(this);
        }
    }

    // -------- Restaurant: charge for a meal a guest just ate --------

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onMealOrdered(MealOrderedEvent event) {
        bank(event.guest, event.room, RESTAURANT_MEAL_PRICE);
    }

    // -------- Bar: occupied guests occasionally buy a drink --------

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onTick(TickEvent event) {
        int barCapacity = totalBarCapacity();
        if (barCapacity <= 0) return;

        // Sell up to the bars' combined capacity of drinks this tick; guests
        // who'd have bought once it's full simply don't get served.
        int drinksSold = 0;
        for (Room room : rooms) {
            if (drinksSold >= barCapacity) break;
            if (!(room instanceof Bedroom)) continue;
            Bedroom bedroom = (Bedroom) room;
            Guest guest = bedroom.getCurrentGuest();
            if (guest == null) continue;
            if (random.nextFloat() < BAR_VISIT_CHANCE) {
                bank(guest, bedroom, BAR_DRINK_PRICE);
                // A drink also lifts the guest's mood (capped at fully happy).
                guest.setSatisfaction(Math.min(1f, guest.getSatisfaction() + BAR_HAPPINESS_BONUS));
                drinksSold++;
            }
        }
    }

    // -------- Shared money path --------

    private void bank(Guest guest, Bedroom room, float amount) {
        finance.addRevenue(amount);
        EventBus.getDefault().post(new PaymentReceivedEvent(guest, amount, room));
    }

    /** Combined per-tick drink capacity of all bars (0 if none). */
    private int totalBarCapacity() {
        int total = 0;
        for (Room room : rooms) {
            if (room instanceof Bar) total += ((Bar) room).getCapacity();
        }
        return total;
    }
}
