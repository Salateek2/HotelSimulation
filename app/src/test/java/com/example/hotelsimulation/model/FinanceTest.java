package com.example.hotelsimulation.model;

import org.junit.Test;

import static org.junit.Assert.*;

public class FinanceTest {

    private static final float EPS = 0.001f;

    @Test
    public void startsWithBalanceAndNoTotals() {
        Finance f = new Finance(1000f);
        assertEquals(1000f, f.getBalance(), EPS);
        assertEquals(0f, f.getTotalRevenue(), EPS);
        assertEquals(0f, f.getTotalExpenses(), EPS);
        assertEquals(0f, f.getDebt(), EPS);
    }

    @Test
    public void revenueRaisesBalanceAndTotal() {
        Finance f = new Finance(100f);
        f.addRevenue(50f);
        assertEquals(150f, f.getBalance(), EPS);
        assertEquals(50f, f.getTotalRevenue(), EPS);
    }

    @Test
    public void affordableExpenseLowersBalanceWithoutDebt() {
        Finance f = new Finance(100f);
        f.addExpense(40f);
        assertEquals(60f, f.getBalance(), EPS);
        assertEquals(40f, f.getTotalExpenses(), EPS);
        assertEquals(0f, f.getDebt(), EPS);
    }

    @Test
    public void overdraftFloorsBalanceAtZeroAndBecomesDebt() {
        Finance f = new Finance(100f);
        f.addExpense(250f);
        assertEquals(0f, f.getBalance(), EPS);
        assertEquals(150f, f.getDebt(), EPS);
        assertEquals(250f, f.getTotalExpenses(), EPS);
    }

    @Test
    public void interestGrowsDebt() {
        Finance f = new Finance(0f);
        f.addExpense(100f);
        f.accrueInterest(0.1f);
        assertEquals(110f, f.getDebt(), EPS);
    }

    @Test
    public void interestIsNoOpWhenDebtFree() {
        Finance f = new Finance(500f);
        f.accrueInterest(0.5f);
        assertEquals(0f, f.getDebt(), EPS);
        assertEquals(500f, f.getBalance(), EPS);
    }

    @Test
    public void repayUsesOnlyCashAboveBuffer() {
        Finance f = new Finance(0f);
        f.addExpense(100f);          // debt 100
        f.addRevenue(130f);          // balance 130
        float paid = f.repayFromBalance(50f);
        assertEquals(80f, paid, EPS);
        assertEquals(50f, f.getBalance(), EPS);
        assertEquals(20f, f.getDebt(), EPS);
    }

    @Test
    public void repayNeverPaysMoreThanDebt() {
        Finance f = new Finance(0f);
        f.addExpense(30f);
        f.addRevenue(500f);
        float paid = f.repayFromBalance(0f);
        assertEquals(30f, paid, EPS);
        assertEquals(0f, f.getDebt(), EPS);
        assertEquals(470f, f.getBalance(), EPS);
    }

    @Test
    public void repayDoesNothingAtOrBelowBuffer() {
        Finance f = new Finance(0f);
        f.addExpense(30f);
        f.addRevenue(50f);
        assertEquals(0f, f.repayFromBalance(50f), EPS);
        assertEquals(30f, f.getDebt(), EPS);
    }

    @Test
    public void canAffordComparesAgainstBalance() {
        Finance f = new Finance(100f);
        assertTrue(f.canAfford(100f));
        assertFalse(f.canAfford(100.01f));
    }

    @Test
    public void restoreOverwritesEverything() {
        Finance f = new Finance(1f);
        f.restore(10f, 20f, 30f, 40f);
        assertEquals(10f, f.getBalance(), EPS);
        assertEquals(20f, f.getTotalRevenue(), EPS);
        assertEquals(30f, f.getTotalExpenses(), EPS);
        assertEquals(40f, f.getDebt(), EPS);
    }
}
