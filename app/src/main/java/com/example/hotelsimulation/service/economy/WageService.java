package com.example.hotelsimulation.service.economy;

import com.example.hotelsimulation.event.financerelated.WagesPaidEvent;
import com.example.hotelsimulation.event.system.TickEvent;
import com.example.hotelsimulation.model.Finance;
import com.example.hotelsimulation.service.staff.StaffService;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

/**
 * Pays staff wages once per in-game day.
 *
 * Time mapping: 1 tick = 1 in-game hour, 24 ticks = 1 day. Wages are charged
 * once a day at {@link #DAILY_WAGE_PER_CLEANER} per cleaner, so the staff
 * panel's "$X/day each" is literally true. A wage charge can push the balance
 * into the red, which the bank now covers as debt (see Finance).
 *
 * {@link #DAILY_WAGE_PER_CLEANER} is the single source of truth for what a
 * cleaner costs — GameManager's hire signing-cost and the staff panel label
 * both read it, so the three can never drift apart.
 */
public class WageService {

    /** How many ticks between wage cycles. 24 = once per in-game day. */
    private static final int WAGES_EVERY_N_TICKS = 24;
    /** What one cleaner costs per in-game day. */
    public static final float DAILY_WAGE_PER_CLEANER = 50f;

    private final Finance finance;
    private final StaffService staffService;

    public WageService(Finance finance, StaffService staffService) {
        this.finance = finance;
        this.staffService = staffService;
        EventBus.getDefault().register(this);
    }

    public void shutdown() {
        if (EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().unregister(this);
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onTick(TickEvent event) {
        if (event.tickNumber == 0) return;
        if (event.tickNumber % WAGES_EVERY_N_TICKS != 0) return;

        int headcount = staffService.getTotalCleaners();
        if (headcount == 0) return;   // no one to pay, no event

        float total = headcount * DAILY_WAGE_PER_CLEANER;
        finance.addExpense(total);    // can dip negative; that's deliberate
        EventBus.getDefault().post(new WagesPaidEvent(total, headcount));
    }
}
