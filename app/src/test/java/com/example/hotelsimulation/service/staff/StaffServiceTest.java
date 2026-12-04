package com.example.hotelsimulation.service.staff;

import com.example.hotelsimulation.EventRecorder;
import com.example.hotelsimulation.event.staffrelated.StaffHiredEvent;
import com.example.hotelsimulation.model.enums.StaffRole;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class StaffServiceTest {

    private StaffService staff;
    private EventRecorder recorder;

    @Before
    public void setUp() {
        staff = new StaffService();
        recorder = EventRecorder.start();
    }

    @After
    public void tearDown() {
        recorder.stop();
    }

    @Test
    public void hiringCountsPerFloorAndPostsEvent() {
        assertEquals(1, staff.hireCleaner(2));
        assertEquals(2, staff.hireCleaner(2));
        assertEquals(1, staff.hireCleaner(0));

        assertEquals(2, staff.getCleanerCount(2));
        assertEquals(3, staff.getTotalCleaners());

        List<StaffHiredEvent> hired = recorder.of(StaffHiredEvent.class);
        assertEquals(3, hired.size());
        assertEquals(StaffRole.CLEANER, hired.get(1).role);
        assertEquals(2, hired.get(1).floor);
        assertEquals(2, hired.get(1).totalOnFloor);
    }

    @Test
    public void firingFromEmptyFloorReturnsMinusOne() {
        assertEquals(-1, staff.fireCleaner(4));
    }

    @Test
    public void firingDecrementsAndClearsFloor() {
        staff.hireCleaner(1);
        staff.hireCleaner(1);
        assertEquals(1, staff.fireCleaner(1));
        assertEquals(0, staff.fireCleaner(1));
        assertEquals(0, staff.getCleanerCount(1));
        assertEquals(0, staff.getTotalCleaners());
    }

    @Test
    public void setCleanerCountIsSilentAndClampsAtZero() {
        staff.setCleanerCount(3, 4);
        assertEquals(4, staff.getCleanerCount(3));
        staff.setCleanerCount(3, -2);
        assertEquals(0, staff.getCleanerCount(3));
        assertTrue(recorder.of(StaffHiredEvent.class).isEmpty());
    }
}
