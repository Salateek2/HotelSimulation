package com.example.hotelsimulation.model;

public class Finance {
    private float balance;
    private float totalRevenue;
    private float totalExpenses;

    public Finance(float startingBalance) {
        this.balance = startingBalance;
        this.totalRevenue = 0;
        this.totalExpenses = 0;
    }

    // balance
    public float getBalance() { return balance; }

    // revenue
    public float getTotalRevenue() { return totalRevenue; }

    // expenses
    public float getTotalExpenses() { return totalExpenses; }

    // core operations
    public void addRevenue(float amount) {
        balance += amount;
        totalRevenue += amount;
    }

    public void addExpense(float amount) {
        balance -= amount;
        totalExpenses += amount;
    }

    public boolean canAfford(float amount) {
        return balance >= amount;
    }
}
