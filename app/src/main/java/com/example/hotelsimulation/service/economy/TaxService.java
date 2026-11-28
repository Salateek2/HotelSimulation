package com.example.hotelsimulation.service.economy;

import com.example.hotelsimulation.event.financerelated.TaxPaidEvent;
import com.example.hotelsimulation.event.system.TickEvent;
import com.example.hotelsimulation.model.Finance;
import com.example.hotelsimulation.model.room.Room;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.List;

/**
 * City property tax — "arnona". Once per in-game day the city bills the hotel
 * for every built cell it occupies, so the fixed cost of running the hotel
 * grows right along with its size. This is the late-game counter-pressure that
 * stops a big, sprawling hotel from coasting on easy profit: every new room
 * you add raises the daily bill, so growth only pays off if the new space
 * actually earns.
 *
 * Per-cell rate has a height premium: a cell on floor f costs
 * {@code BASE_RATE_PER_CELL * (1 + HEIGHT_PREMIUM_PER_FLOOR * f)} — ground
 * floor is cheapest, upper floors are prime (pricier) real estate. Everything
 * with a footprint is taxed, lobby included.
 *
 * The charge goes through {@link Finance#addExpense}, so if the hotel can't
 * cover it the shortfall becomes bank debt (see the bankruptcy system).
 * Registers itself on the EventBus; call {@link #shutdown()} to detach.
 */
public class TaxService {

    /** Ticks between tax bills. 24 = once per in-game day. */
    private static final int TAX_EVERY_N_TICKS = 24;
    /** Daily tax for one ground-floor cell. */
    private static final float BASE_RATE_PER_CELL = 10f;
    /** Extra fraction added to a cell's rate per floor of height. */
    private static final float HEIGHT_PREMIUM_PER_FLOOR = 0.15f;

    private final Finance finance;
    /** Caller-owned room list. Read each billing; never mutated here. */
    private final List<Room> rooms;

    public TaxService(Finance finance, List<Room> rooms) {
        this.finance = finance;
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
        if (event.tickNumber == 0) return;
        if (event.tickNumber % TAX_EVERY_N_TICKS != 0) return;

        int area = totalArea();
        if (area == 0) return;   // nothing built, nothing to tax

        float bill = computeDailyTax();
        finance.addExpense(bill);   // may roll into bank debt if unaffordable
        EventBus.getDefault().post(new TaxPaidEvent(bill, area));
    }

    /** Today's tax bill: every cell, priced by its floor's height premium. */
    public float computeDailyTax() {
        float total = 0f;
        for (Room room : rooms) total += dailyTaxFor(room);
        return total;
    }

    /** One room's share of the daily bill: its cells × its floor's rate. */
    public float dailyTaxFor(Room room) {
        float cellRate = BASE_RATE_PER_CELL
                * (1f + HEIGHT_PREMIUM_PER_FLOOR * room.getFloor());
        return room.getWidth() * cellRate;
    }

    /** Total built cells ("square meters") currently taxable. */
    public int totalArea() {
        int cells = 0;
        for (Room room : rooms) cells += room.getWidth();
        return cells;
    }
}
