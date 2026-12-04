package com.example.hotelsimulation.service.economy;

import com.example.hotelsimulation.EventRecorder;
import com.example.hotelsimulation.event.financerelated.TaxPaidEvent;
import com.example.hotelsimulation.event.system.TickEvent;
import com.example.hotelsimulation.model.Finance;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Lobby;
import com.example.hotelsimulation.model.room.Room;

import org.greenrobot.eventbus.EventBus;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class TaxServiceTest {

    private static final float EPS = 0.001f;

    private Finance finance;
    private List<Room> rooms;
    private TaxService tax;
    private EventRecorder recorder;

    @Before
    public void setUp() {
        finance = new Finance(1000f);
        rooms = new ArrayList<>();
        tax = new TaxService(finance, rooms);
        recorder = EventRecorder.start();
    }

    @After
    public void tearDown() {
        tax.shutdown();
        recorder.stop();
    }

    private void addLobbyAndUpperBedroom() {
        Lobby lobby = new Lobby();          // width 2, floor 0
        rooms.add(lobby);
        rooms.add(new Bedroom(1, 2, 0, 1, 100, 500));   // 1 cell on floor 2
    }

    @Test
    public void groundFloorCellCostsBaseRate() {
        Lobby lobby = new Lobby();
        assertEquals(20f, tax.dailyTaxFor(lobby), EPS);
    }

    @Test
    public void upperFloorsCarryHeightPremium() {
        // floor 2: 10 * (1 + 0.15 * 2) = 13
        assertEquals(13f, tax.dailyTaxFor(new Bedroom(1, 2, 0, 1, 100, 500)), EPS);
    }

    @Test
    public void dailyTaxSumsAllRooms() {
        addLobbyAndUpperBedroom();
        assertEquals(33f, tax.computeDailyTax(), EPS);
        assertEquals(3, tax.totalArea());
    }

    @Test
    public void chargesOnlyOnceADay() {
        addLobbyAndUpperBedroom();
        for (long t = 1; t < 24; t++) EventBus.getDefault().post(new TickEvent(t));
        assertEquals(1000f, finance.getBalance(), EPS);

        EventBus.getDefault().post(new TickEvent(24));
        assertEquals(967f, finance.getBalance(), EPS);

        List<TaxPaidEvent> paid = recorder.of(TaxPaidEvent.class);
        assertEquals(1, paid.size());
        assertEquals(33f, paid.get(0).amount, EPS);
        assertEquals(3, paid.get(0).area);
    }

    @Test
    public void noTaxOnTickZeroOrEmptyHotel() {
        EventBus.getDefault().post(new TickEvent(0));
        EventBus.getDefault().post(new TickEvent(24));
        assertEquals(1000f, finance.getBalance(), EPS);
        assertTrue(recorder.of(TaxPaidEvent.class).isEmpty());
    }

    @Test
    public void unaffordableTaxBecomesDebt() {
        finance.restore(10f, 0f, 0f, 0f);
        addLobbyAndUpperBedroom();
        EventBus.getDefault().post(new TickEvent(24));
        assertEquals(0f, finance.getBalance(), EPS);
        assertEquals(23f, finance.getDebt(), EPS);
    }
}
