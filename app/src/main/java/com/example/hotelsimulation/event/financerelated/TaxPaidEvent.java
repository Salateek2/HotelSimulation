package com.example.hotelsimulation.event.financerelated;

/**
 * Posted once per day when the city collects arnona (property tax). Carries the
 * amount billed and the taxable area (number of built cells) so the UI can show
 * or explain the growing bill.
 */
public class TaxPaidEvent {

    public final float amount;
    public final int area;

    public TaxPaidEvent(float amount, int area) {
        this.amount = amount;
        this.area = area;
    }
}
