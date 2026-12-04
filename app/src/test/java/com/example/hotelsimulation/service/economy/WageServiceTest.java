package com.example.hotelsimulation.service.economy;

import com.example.hotelsimulation.EventRecorder;
import com.example.hotelsimulation.event.financerelated.WagesPaidEvent;
import com.example.hotelsimulation.event.system.TickEvent;
import com.example.hotelsimulation.model.Finance;
import com.example.hotelsimulation.service.staff.StaffService;

import org.greenrobot.eventbus.EventBus;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class WageServiceTest {

    private static final float EPS = 0.001f;

    private Finance finance;
    private StaffService staff;
    private WageService wages;
    private EventRecorder recorder;

    @Before
    public void setUp() {
        finance = new Finance(1000f);
        staff = new StaffService();
        wages = new WageService(finance, staff);
        recorder = EventRecorder.start();
    }

    @After
    public void tearDown() {
        wages.shutdown();
        recorder.stop();
    }

    @Test
    public void paysEachCleanerOncePerDay() {
        staff.setCleanerCount(0, 2);
        staff.setCleanerCount(3, 1);
        for (long t = 1; t <= 24; t++) EventBus.getDefault().post(new TickEvent(t));

        float expected = 3 * WageService.DAILY_WAGE_PER_CLEANER;
        assertEquals(1000f - expected, finance.getBalance(), EPS);

        List<WagesPaidEvent> paid = recorder.of(WagesPaidEvent.class);
        assertEquals(1, paid.size());
        assertEquals(expected, paid.get(0).totalAmount, EPS);
        assertEquals(3, paid.get(0).headcount);
    }

    @Test
    public void noStaffNoWagesNoEvent() {
        EventBus.getDefault().post(new TickEvent(24));
        assertEquals(1000f, finance.getBalance(), EPS);
        assertTrue(recorder.of(WagesPaidEvent.class).isEmpty());
    }

    @Test
    public void unpaidWagesRollIntoDebt() {
        finance.restore(0f, 0f, 0f, 0f);
        staff.setCleanerCount(0, 1);
        EventBus.getDefault().post(new TickEvent(48));
        assertEquals(0f, finance.getBalance(), EPS);
        assertEquals(WageService.DAILY_WAGE_PER_CLEANER, finance.getDebt(), EPS);
    }
}
