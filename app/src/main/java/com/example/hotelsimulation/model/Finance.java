package com.example.hotelsimulation.model;

public class Finance {
    private float balance;
    private float totalRevenue;
    private float totalExpenses;
    /**
     * Outstanding bank debt. The balance is never allowed to go negative:
     * when an expense would overdraw it, the bank covers the shortfall and it
     * becomes debt instead (see {@link #addExpense}). Debt grows with interest
     * ({@link #accrueInterest}) and is paid down from spare cash
     * ({@link #repayFromBalance}).
     */
    private float debt;

    public Finance(float startingBalance) {
        this.balance = startingBalance;
        this.totalRevenue = 0;
        this.totalExpenses = 0;
        this.debt = 0;
    }

    // balance
    public float getBalance() { return balance; }

    // revenue
    public float getTotalRevenue() { return totalRevenue; }

    // expenses
    public float getTotalExpenses() { return totalExpenses; }

    // debt
    public float getDebt() { return debt; }

    // core operations
    public void addRevenue(float amount) {
        balance += amount;
        totalRevenue += amount;
    }

    /**
     * Charge an expense. If it would take the balance below zero, the bank
     * automatically covers the shortfall: the balance floors at zero and the
     * shortfall is added to {@link #debt}.
     */
    public void addExpense(float amount) {
        balance -= amount;
        totalExpenses += amount;
        if (balance < 0f) {
            debt += -balance;   // bank overdraft covers the gap
            balance = 0f;
        }
    }

    /** Grow the outstanding debt by one day's interest. No-op if debt-free. */
    public void accrueInterest(float dailyRate) {
        if (debt > 0f) {
            debt += debt * dailyRate;
        }
    }

    /**
     * Pay down debt from any cash above {@code buffer}, so the hotel keeps a
     * little operating money. Returns how much was repaid.
     */
    public float repayFromBalance(float buffer) {
        if (debt <= 0f || balance <= buffer) return 0f;
        float available = balance - buffer;
        float pay = Math.min(available, debt);
        balance -= pay;
        debt -= pay;
        return pay;
    }

    /** Overwrite every figure at once — used when loading a saved game. */
    public void restore(float balance, float totalRevenue, float totalExpenses, float debt) {
        this.balance = balance;
        this.totalRevenue = totalRevenue;
        this.totalExpenses = totalExpenses;
        this.debt = debt;
    }

    public boolean canAfford(float amount) {
        return balance >= amount;
    }
}
