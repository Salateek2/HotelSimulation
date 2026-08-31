package com.example.hotelsimulation.event.financerelated;

/**
 * Posted at the end of each pay cycle (every 60 ticks). {@code totalAmount}
 * is what was actually charged from the hotel's balance; {@code headcount}
 * is how many staff that covered.
 */
public class WagesPaidEvent {

    public final float totalAmount;
    public final int headcount;

    public WagesPaidEvent(float totalAmount, int headcount) {
        this.totalAmount = totalAmount;
        this.headcount = headcount;
    }
}
