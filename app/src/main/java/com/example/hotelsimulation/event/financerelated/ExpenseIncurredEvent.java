package com.example.hotelsimulation.event.financerelated;

public class ExpenseIncurredEvent {
    public final float amount;
    public final String reason;

    public ExpenseIncurredEvent(float amount, String reason) {
        this.amount = amount;
        this.reason = reason;
    }
}