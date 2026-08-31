package com.example.hotelsimulation;

import android.os.Handler;
import android.os.Looper;

import com.example.hotelsimulation.event.GuestArrivedEvent;
import com.example.hotelsimulation.event.financerelated.PaymentReceivedEvent;
import com.example.hotelsimulation.event.financerelated.WagesPaidEvent;
import com.example.hotelsimulation.event.roomrelated.RoomCleanedEvent;
import com.example.hotelsimulation.event.system.TickEvent;
import com.example.hotelsimulation.model.Finance;
import com.example.hotelsimulation.model.Grid;
import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.enums.RoomType;
import com.example.hotelsimulation.model.room.Bar;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Elevator;
import com.example.hotelsimulation.model.room.Lobby;
import com.example.hotelsimulation.model.room.Restaurant;
import com.example.hotelsimulation.model.room.Room;
import com.example.hotelsimulation.service.core.CheckInService;
import com.example.hotelsimulation.service.economy.WageService;
import com.example.hotelsimulation.service.guest.GuestService;
import com.example.hotelsimulation.service.staff.CleaningService;
import com.example.hotelsimulation.service.staff.StaffService;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The brain of a single playthrough.
 * Owns all live game state. Talks to the screen only via the GameUI interface.
 */
public class GameManager {

    // --- Tunable constants ---
    private static final float STARTING_MONEY = 2000f;
    private static final int DEFAULT_BEDROOM_PRICE_PER_NIGHT = 200;
    /** How often the game clock advances. 1000ms = 1 real second per tick. */
    private static final long TICK_INTERVAL_MS = 1000L;

    /** Catalog of everything a player can build. UI uses this to populate menus. */
    private static final List<BuildOption> BUILD_OPTIONS = Collections.unmodifiableList(Arrays.asList(
            new BuildOption("Bedroom (1 cell)",  RoomType.BEDROOM,    1, 500),
            new BuildOption("Bedroom (2 cells)", RoomType.BEDROOM,    2, 900),
            new BuildOption("Bedroom (3 cells)", RoomType.BEDROOM,    3, 1300),
            new BuildOption("Restaurant",        RoomType.RESTAURANT, 2, 1500),
            new BuildOption("Bar",               RoomType.BAR,        2, 1200),
            new BuildOption("Elevator",          RoomType.ELEVATOR,   1, 300)
    ));

    // --- State ---
    private final Grid grid;
    private final Finance finance;
    private final List<Room> rooms = new ArrayList<>();
    private int nextRoomId = 1;
    private int nextGuestId = 1;

    // --- UI link ---
    private final GameUI ui;

    // --- Services ---
    private final CheckInService checkInService = new CheckInService();
    private final GuestService guestService = new GuestService(checkInService);
    private final StaffService staffService = new StaffService();
    // CleaningService and WageService both subscribe to TickEvent. While
    // ticks are paused (activity backgrounded) no events fire, so they sit
    // idle without needing explicit start/stop. shutdown() is only for a
    // final dispose (e.g. game over).
    private final CleaningService cleaningService;
    private final WageService wageService;

    // --- Game clock ---
    private final Handler tickHandler = new Handler(Looper.getMainLooper());
    private long tickCount = 0;
    private boolean ticking = false;
    private final Runnable tickRunnable = new Runnable() {
        @Override public void run() {
            tickCount++;
            EventBus.getDefault().post(new TickEvent(tickCount));
            // Schedule the next tick. If stopTicking() was called from a
            // subscriber during this dispatch, ticking will be false here.
            if (ticking) {
                tickHandler.postDelayed(this, TICK_INTERVAL_MS);
            }
        }
    };

    public GameManager(GameUI ui) {
        this.ui = ui;
        this.grid = new Grid(6, 10);
        this.finance = new Finance(STARTING_MONEY);
        this.cleaningService = new CleaningService(staffService, rooms);
        this.wageService = new WageService(finance, staffService);
    }

    public void startNewGame() {
        rooms.clear();
        tickCount = 0;

        Lobby lobby = new Lobby();
        grid.place(lobby, 0, 0);
        rooms.add(lobby);

        ui.updateMoney((int) finance.getBalance());
        ui.updateTime(tickCount);   // show "Day 1 · 00:00" before first tick
        ui.redraw();

        startTicking();
    }

    // -------- Game clock control --------

    /** Begin firing TickEvents on the EventBus every TICK_INTERVAL_MS. */
    public void startTicking() {
        if (ticking) return;
        ticking = true;
        if (!EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().register(this);
        }
        tickHandler.postDelayed(tickRunnable, TICK_INTERVAL_MS);
    }

    /** Stop the tick loop. Safe to call multiple times. */
    public void stopTicking() {
        ticking = false;
        tickHandler.removeCallbacks(tickRunnable);
        if (EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().unregister(this);
        }
    }

    // -------- Tick reactions --------

    /**
     * Runs every game tick. Right now: ask the guest service if a new guest
     * shows up. As more systems come online (needs decay, wages, maintenance)
     * each gets a similar branch here or its own subscriber.
     */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onTick(TickEvent event) {
        ui.updateTime(event.tickNumber);
        ageStaysAndAutoCheckOut();
        guestService.tryArrival(nextGuestId, rooms);
        // nextGuestId is bumped in onGuestArrived so we only consume an id
        // when a guest actually got seated.
    }

    /**
     * Each tick, every occupied bedroom advances its guest's clock by one
     * hour. When a guest's remaining time hits zero, they auto-check-out:
     * revenue is collected for the full stay (price/night × nights) and the
     * room transitions to CLEANING.
     *
     * Posts {@link PaymentReceivedEvent} so the UI can show floating "+$X"
     * feedback over the room.
     */
    private void ageStaysAndAutoCheckOut() {
        // We may flip room status while iterating; collect first to be safe.
        List<Bedroom> expired = null;
        for (Room room : rooms) {
            if (!(room instanceof Bedroom)) continue;
            Bedroom bedroom = (Bedroom) room;
            Guest guest = bedroom.getCurrentGuest();
            if (guest == null) continue;

            int remaining = guest.getTicksRemaining() - 1;
            guest.setTicksRemaining(remaining);
            if (remaining <= 0) {
                if (expired == null) expired = new ArrayList<>();
                expired.add(bedroom);
            }
        }
        if (expired == null) return;
        for (Bedroom bedroom : expired) {
            autoCheckOut(bedroom);
        }
    }

    /** Charge full stay, free the room into CLEANING, broadcast for animations. */
    private void autoCheckOut(Bedroom bedroom) {
        Guest guest = bedroom.getCurrentGuest();
        if (guest == null) return;

        int nights = Math.max(1, guest.getStayDuration() / 24);
        float revenue = bedroom.getPricePerNight() * nights;

        finance.addRevenue(revenue);
        bedroom.setCurrentGuest(null);
        bedroom.setStatus(RoomStatus.CLEANING);

        ui.updateMoney((int) finance.getBalance());
        ui.redraw();

        EventBus.getDefault().post(new PaymentReceivedEvent(guest, revenue, bedroom));
    }

    /**
     * Posted by CheckInService whenever a guest is seated — whether triggered
     * by tick or by some future code path. Centralising the bookkeeping here
     * means we never miss an id-bump or a redraw.
     */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onGuestArrived(GuestArrivedEvent event) {
        nextGuestId++;
        ui.redraw();
    }

    /** Refresh money + UI when wages are paid by WageService. */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onWagesPaid(WagesPaidEvent event) {
        ui.updateMoney((int) finance.getBalance());
    }

    /** Repaint when a room transitions out of CLEANING — the colour changes. */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onRoomCleaned(RoomCleanedEvent event) {
        ui.redraw();
    }

    // -------- Staff hiring --------

    /** Hire one cleaner for the given floor. Charges immediate signing cost. */
    public boolean hireCleaner(int floor) {
        if (floor < 0 || floor >= grid.getFloors()) return false;
        // Up-front signing cost = one day's wages, so the player can't game
        // the timing by hiring at tick 59 and getting day 1 free.
        float signingCost = 20f;
        if (!finance.canAfford(signingCost)) {
            lastBuildError = "Not enough money to hire.";
            return false;
        }
        finance.addExpense(signingCost);
        staffService.hireCleaner(floor);
        ui.updateMoney((int) finance.getBalance());
        ui.redraw();
        return true;
    }

    /** Fire one cleaner from the given floor. No refund. */
    public boolean fireCleaner(int floor) {
        int after = staffService.fireCleaner(floor);
        if (after < 0) return false;
        ui.redraw();
        return true;
    }

    public StaffService getStaffService() { return staffService; }

    public boolean isTicking() { return ticking; }
    public long getTickCount() { return tickCount; }

    // -------- Public actions --------

    /**
     * Single entry point for ALL taps on the game board.
     *   - empty cell  -> ask UI to show the build menu
     *   - any room -> no action (stays are time-driven; tapping an occupied
     *                bedroom no longer evicts the guest)
     */
    public void handleTap(int floor, int col) {
        if (!grid.isInside(floor, col)) return;

        Room room = grid.getRoomAt(floor, col);

        if (room == null) {
            ui.showBuildMenu(floor, col, BUILD_OPTIONS);
        }
        // Otherwise: tapping rooms does nothing for now. Could become a
        // "guest details" popup later.
    }

    /**
     * Player picked an option from the build menu. Try to build it
     * at (floor, col). Returns false if it doesn't fit, we can't afford it,
     * or the elevator rule isn't satisfied. The most recent failure reason
     * is recorded in {@link #lastBuildError} so the UI can show a specific
     * message.
     */
    public boolean tryBuild(BuildOption option, int floor, int col) {
        Room room = createRoom(option, floor, col);

        // 1. Elevator rule. Check this before canPlace so a more specific
        //    "needs an elevator" message wins over the generic "doesn't fit".
        String elevatorBlock = elevatorRuleBlocking(option, floor, col);
        if (elevatorBlock != null) {
            lastBuildError = elevatorBlock;
            return false;
        }

        // 2. Geometry: in bounds + cells empty.
        if (!grid.canPlace(room, floor, col)) {
            lastBuildError = "Doesn't fit here.";
            return false;
        }

        // 3. Adjacency: every non-elevator room must touch something already
        //    built, so the player can't drop floating rooms with empty gaps.
        //    Elevators are exempt — they're the vertical anchors that climb
        //    the rightmost column from the ground floor up.
        if (option.type != RoomType.ELEVATOR
                && !isAdjacentToOccupied(room, floor, col)) {
            lastBuildError = "Must touch an existing room — no gaps allowed.";
            return false;
        }

        // 4. Affordability.
        if (!finance.canAfford(option.buildCost)) {
            lastBuildError = "Not enough money.";
            return false;
        }

        finance.addExpense(option.buildCost);
        grid.place(room, floor, col);
        rooms.add(room);
        nextRoomId++;
        lastBuildError = null;

        ui.updateMoney((int) finance.getBalance());
        ui.redraw();
        return true;
    }

    /** Reason the most recent tryBuild() call returned false, or null. */
    private String lastBuildError;
    public String getLastBuildError() { return lastBuildError; }

    /**
     * Returns null if the elevator rule allows building at (floor, col),
     * otherwise a short human-readable reason.
     *
     * Rules:
     *  - Elevators must go on the rightmost column. Floor 0 is always fine;
     *    higher floors require an elevator on the floor below.
     *  - Any non-elevator room on floor &gt;= 1 requires an elevator on the
     *    same floor's rightmost column.
     *  - Floor 0 has no elevator preconditions (the lobby itself is the
     *    entrance).
     */
    private String elevatorRuleBlocking(BuildOption option, int floor, int col) {
        int lastCol = grid.getWidth() - 1;

        if (option.type == RoomType.ELEVATOR) {
            if (col != lastCol) {
                return "Elevators can only go on the rightmost column.";
            }
            if (floor > 0 && !isElevatorAt(floor - 1, lastCol)) {
                return "Need an elevator on the floor below first.";
            }
            return null;
        }

        // Non-elevator rooms.
        if (floor >= 1 && !isElevatorAt(floor, lastCol)) {
            return "No elevator reaches this floor — build the shaft first.";
        }
        return null;
    }

    private boolean isElevatorAt(int floor, int col) {
        Room r = grid.getRoomAt(floor, col);
        return r != null && r.getType() == RoomType.ELEVATOR;
    }

    /**
     * True if any cell that {@code room} would cover has an orthogonal
     * neighbour (above/below/left/right) that's already occupied. Out-of-grid
     * neighbours are ignored thanks to {@link Grid#isOccupied} returning
     * false for off-grid coords.
     */
    private boolean isAdjacentToOccupied(Room room, int floor, int startX) {
        for (int x = startX; x < startX + room.getWidth(); x++) {
            if (grid.isOccupied(floor + 1, x)) return true;
            if (grid.isOccupied(floor - 1, x)) return true;
            if (grid.isOccupied(floor, x - 1)) return true;
            if (grid.isOccupied(floor, x + 1)) return true;
        }
        return false;
    }

    /** Try to seat one new guest in the first vacant bedroom we find. */
    public boolean tryCheckInGuest() {
        for (Room room : rooms) {
            if (!(room instanceof Bedroom)) continue;
            Bedroom bedroom = (Bedroom) room;
            // VACANT — not just unoccupied. A CLEANING bedroom has no guest
            // but isn't rentable until a cleaner finishes with it.
            if (bedroom.getStatus() != RoomStatus.VACANT) continue;

            Guest guest = new Guest(
                    "Guest #" + nextGuestId,
                    1,
                    bedroom.getPricePerNight(),
                    false
            );
            guest.setRoomId(bedroom.getRoomId());
            bedroom.setCurrentGuest(guest);
            bedroom.setStatus(RoomStatus.OCCUPIED);
            nextGuestId++;

            ui.redraw();
            return true;
        }
        return false;
    }

    // -------- Internals --------

    /** Factory: turns a build menu choice into the right Room subclass. */
    private Room createRoom(BuildOption option, int floor, int col) {
        switch (option.type) {
            case BEDROOM:
                return new Bedroom(nextRoomId, floor, col,
                        option.width, DEFAULT_BEDROOM_PRICE_PER_NIGHT, option.buildCost);
            case RESTAURANT:
                return new Restaurant(nextRoomId, floor, col,
                        option.width, option.buildCost);
            case BAR:
                return new Bar(nextRoomId, floor, col,
                        option.width, option.buildCost);
            case ELEVATOR:
                return new Elevator(nextRoomId, floor, col, option.buildCost);
            default:
                throw new IllegalArgumentException("No factory for room type: " + option.type);
        }
    }

    // -------- Read-only access for the View --------

    public Grid getGrid() { return grid; }
    public List<Room> getRooms() { return rooms; }
    public int getMoney() { return (int) finance.getBalance(); }
}
