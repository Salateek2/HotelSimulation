package com.example.hotelsimulation.service.economy;

import com.example.hotelsimulation.event.financerelated.WagesPaidEvent;
import com.example.hotelsimulation.event.system.TickEvent;
import com.example.hotelsimulation.model.Finance;
import com.example.hotelsimulation.service.staff.StaffService;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

/**
 * Pays staff wages every {@link #WAGES_EVERY_N_TICKS} ticks.
 *
 * Time mapping: 1 tick = 1 in-game hour. Wages are charged hourly so a
 * cleaner costs $20/hour = $480/in-game-day. The charge can take the
 * balance negative (no bankruptcy system yet).
 */
public class WageService {

    /** How many ticks between wage cycles. 1 = every hour. */
    private static final int WAGES_EVERY_N_TICKS = 1;
    /** Per-cleaner wage charged at each cycle. */
    private static final float WAGE_PER_CLEANER = 20f;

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

        float total = headcount * WAGE_PER_CLEANER;
        finance.addExpense(total);    // can dip negative; that's deliberate
        EventBus.getDefault().post(new WagesPaidEvent(total, headcount));
    }
}
