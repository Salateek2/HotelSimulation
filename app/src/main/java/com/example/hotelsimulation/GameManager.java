package com.example.hotelsimulation;

import android.os.Handler;
import android.os.Looper;

import com.example.hotelsimulation.event.GuestArrivedEvent;
import com.example.hotelsimulation.event.GuestCheckedOutEvent;
import com.example.hotelsimulation.event.GuestLeftEarlyEvent;
import com.example.hotelsimulation.event.financerelated.PaymentReceivedEvent;
import com.example.hotelsimulation.event.random.EmergencyEvent;
import com.example.hotelsimulation.event.random.InspectionEvent;
import com.example.hotelsimulation.event.random.VipArrivedEvent;
import com.example.hotelsimulation.event.financerelated.TaxPaidEvent;
import com.example.hotelsimulation.event.financerelated.WagesPaidEvent;
import com.example.hotelsimulation.event.restaurantrelated.RestaurantFullEvent;
import com.example.hotelsimulation.event.roomrelated.RoomCleanedEvent;
import com.example.hotelsimulation.event.system.GameOverEvent;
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
import com.example.hotelsimulation.service.economy.PricingService;
import com.example.hotelsimulation.service.economy.TaxService;
import com.example.hotelsimulation.service.guest.GuestNeedsService;
import com.example.hotelsimulation.service.guest.GuestService;
import com.example.hotelsimulation.service.random.RandomEventService;
import com.example.hotelsimulation.service.restaurant.RestaurantService;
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
    /**
     * Nightly base of a standard (1-cell) bedroom. Per-size bases live in
     * BUILD_OPTIONS; this one is the reference PricingService scales for the
     * "rooms from $X" readout (bigger rooms scale from their own higher base).
     */
    private static final int DEFAULT_BEDROOM_PRICE_PER_NIGHT = 200;
    /** How often the game clock advances. 1000ms = 1 real second per tick. */
    private static final long TICK_INTERVAL_MS = 1000L;

    // --- Bank / bankruptcy (balanced tuning) ---
    /** Interest added to outstanding debt once per in-game day. */
    private static final float DAILY_INTEREST = 0.10f;
    /** Debt above this and the bank forecloses — game over. */
    private static final float DEBT_CEILING = 3000f;
    /** Cash left untouched by daily debt repayment so the hotel keeps running. */
    private static final float OPERATING_BUFFER = 200f;

    /** Catalog of everything a player can build. UI uses this to populate menus. */
    private static final List<BuildOption> BUILD_OPTIONS = Collections.unmodifiableList(Arrays.asList(
            //               name                  type                w  buildCost  nightlyBase
            new BuildOption("Bedroom (1 cell)",  RoomType.BEDROOM,    1, 500,       200),
            new BuildOption("Bedroom (2 cells)", RoomType.BEDROOM,    2, 900,       450),
            new BuildOption("Bedroom (3 cells)", RoomType.BEDROOM,    3, 1300,      750),
            new BuildOption("Restaurant",        RoomType.RESTAURANT, 2, 1500,      0),
            new BuildOption("Bar",               RoomType.BAR,        2, 1200,      0),
            new BuildOption("Elevator",          RoomType.ELEVATOR,   1, 300,       0)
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
    // Raises guest hunger, drains satisfaction for unmet needs, and posts
    // complaint / early-departure events. Subscribes to TickEvent itself.
    private final GuestNeedsService guestNeedsService;
    // Turns Restaurant meals + Bar visits into revenue. Subscribes itself.
    private final RestaurantService restaurantService;
    // Occasionally fires emergencies / inspections / VIP arrivals. Subscribes itself.
    private final RandomEventService randomEventService;
    // Sets demand-based nightly rates on vacant bedrooms. Subscribes itself.
    private final PricingService pricingService;
    // Charges daily city tax (arnona), scaled by built area + height. Subscribes itself.
    private final TaxService taxService;

    // --- Game clock ---
    private final Handler tickHandler = new Handler(Looper.getMainLooper());
    private long tickCount = 0;
    private boolean ticking = false;
    private boolean gameOver = false;
    /** Latch so the "you're in the red" warning shows once per debt spell. */
    private boolean inDebtWarned = false;
    /** Latch so the arnona explainer shows only on the first tax bill. */
    private boolean taxIntroduced = false;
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
        this.guestNeedsService = new GuestNeedsService(rooms);
        this.restaurantService = new RestaurantService(finance, rooms);
        this.randomEventService = new RandomEventService(rooms);
        this.pricingService = new PricingService(rooms, DEFAULT_BEDROOM_PRICE_PER_NIGHT);
        this.taxService = new TaxService(finance, rooms);
    }

    public void startNewGame() {
        rooms.clear();
        tickCount = 0;
        gameOver = false;
        inDebtWarned = false;
        taxIntroduced = false;

        Lobby lobby = new Lobby();
        grid.place(lobby, 0, 0);
        rooms.add(lobby);

        pushMoney();
        ui.updateTime(tickCount);   // show "Day 1 · 00:00" before first tick
        ui.updateRate(pricingService.getCurrentRate());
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
        if (gameOver) return;
        ui.updateTime(event.tickNumber);
        ageStaysAndAutoCheckOut();
        guestService.tryArrival(nextGuestId, rooms);
        // nextGuestId is bumped in onGuestArrived so we only consume an id
        // when a guest actually got seated.
        handleBankDay(event.tickNumber);
        pushMoney();   // reflect any debt taken on by wages/emergencies this tick
        ui.updateRate(pricingService.getCurrentRate());
    }

    /**
     * Once per in-game day, if the hotel is in debt: charge interest, then let
     * the bank auto-repay from any spare cash. If the debt spirals past the
     * ceiling, the bank forecloses and the run ends.
     */
    private void handleBankDay(long tickNumber) {
        if (gameOver) return;
        if (tickNumber == 0 || tickNumber % 24 != 0) return;   // once per day
        if (finance.getDebt() <= 0f) return;

        finance.accrueInterest(DAILY_INTEREST);
        finance.repayFromBalance(OPERATING_BUFFER);

        if (finance.getDebt() > DEBT_CEILING) {
            triggerGameOver();
        }
    }

    /** End the run: stop the clock, detach every service, announce game over. */
    private void triggerGameOver() {
        if (gameOver) return;
        gameOver = true;

        long days = tickCount / 24;
        stopTicking();          // stops future TickEvents, unregisters this
        shutdownServices();     // detach tick services so a restart won't double up

        String msg = "Bankrupt! The bank foreclosed on your debt. "
                + "You survived " + days + (days == 1 ? " day." : " days.");
        EventBus.getDefault().post(new GameOverEvent(msg, days));
        ui.showGameOver(msg);
    }

    /** Unregister every EventBus-subscribed service from the bus. */
    private void shutdownServices() {
        cleaningService.shutdown();
        wageService.shutdown();
        guestNeedsService.shutdown();
        restaurantService.shutdown();
        randomEventService.shutdown();
        pricingService.shutdown();
        taxService.shutdown();
    }

    /**
     * Final teardown for this playthrough. Stops the clock and detaches this
     * manager and every service from the (singleton) EventBus.
     *
     * Call from {@code Activity.onDestroy()}. On a configuration change (e.g.
     * screen rotation) Android destroys and recreates the Activity, building a
     * fresh GameManager + services; without this the OLD services stay
     * registered on the bus forever — doubling every tick reaction and leaking
     * the whole old game. It must be onDestroy, NOT onPause/onStop: services
     * only register in their constructor and have no re-register path, so a
     * paused-then-resumed game must keep them attached.
     *
     * Idempotent: safe after triggerGameOver() already ran, and safe to call
     * more than once (each shutdown() checks isRegistered first).
     */
    public void dispose() {
        stopTicking();       // stops the Handler + unregisters this manager
        shutdownServices();  // unregisters the tick services
    }

    /** Push both money and debt to the UI, warning once when debt first appears. */
    private void pushMoney() {
        ui.updateMoney((int) finance.getBalance());
        int debt = (int) finance.getDebt();
        ui.updateDebt(debt);
        if (debt > 0 && !inDebtWarned) {
            inDebtWarned = true;
            ui.showMessage("You're in the red — the bank is covering you. "
                    + "Clear the debt before it passes $" + (int) DEBT_CEILING
                    + " or it's game over!");
        } else if (debt <= 0) {
            inDebtWarned = false;
        }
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

        pushMoney();
        ui.redraw();

        EventBus.getDefault().post(new PaymentReceivedEvent(guest, revenue, bedroom));
        EventBus.getDefault().post(new GuestCheckedOutEvent(guest, bedroom));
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

    /**
     * A guest got so unhappy they walked out mid-stay (posted by
     * GuestNeedsService). They only pay for whole nights already completed —
     * the rest of the booking is forfeit — the room goes to CLEANING, and the
     * hotel takes a word-of-mouth reputation hit that dampens future arrivals.
     */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onGuestLeftEarly(GuestLeftEarlyEvent event) {
        Bedroom bedroom = event.room;
        Guest guest = event.guest;
        if (bedroom == null || guest == null) return;
        // Guard against a double-fire: if the room was already freed, bail.
        if (bedroom.getCurrentGuest() != guest) return;

        int ticksStayed  = guest.getStayDuration() - guest.getTicksRemaining();
        int nightsStayed = Math.max(0, ticksStayed / 24);
        float revenue    = bedroom.getPricePerNight() * nightsStayed;

        if (revenue > 0f) finance.addRevenue(revenue);
        bedroom.setCurrentGuest(null);
        bedroom.setStatus(RoomStatus.CLEANING);

        // Word-of-mouth: future arrivals dip until reputation recovers.
        guestService.registerUnhappyDeparture();

        pushMoney();
        ui.redraw();

        // Show the partial payment (if any) as the usual green floater.
        if (revenue > 0f) {
            EventBus.getDefault().post(new PaymentReceivedEvent(guest, revenue, bedroom));
        }
    }

    /** Refresh money + UI when wages are paid by WageService. */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onWagesPaid(WagesPaidEvent event) {
        pushMoney();
    }

    /** City tax billed by TaxService. Refresh money; explain arnona the first time. */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onTaxPaid(TaxPaidEvent event) {
        pushMoney();
        if (!taxIntroduced) {
            taxIntroduced = true;
            ui.showMessage("City tax (arnona): -$" + (int) event.amount + "/day for "
                    + event.area + " m². It grows as you build bigger and higher.");
        }
    }

    /**
     * Any revenue landing on the EventBus (room checkout, restaurant meal, bar
     * drink) refreshes the money readout. RestaurantService adds to Finance and
     * posts these, so this is how dining income shows up on screen.
     */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onPaymentReceived(PaymentReceivedEvent event) {
        pushMoney();
    }

    /** Restaurants are over capacity — tell the player to build more dining space. */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onRestaurantFull(RestaurantFullEvent event) {
        ui.showMessage(event.message);
    }

    // -------- Random events (posted by RandomEventService) --------

    /** A surprise repair bill. Balance can dip below zero — that's the risk. */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onEmergency(EmergencyEvent event) {
        finance.addExpense(event.cost);
        pushMoney();
        ui.showMessage(event.message);
    }

    /** Inspector visited: reward + reputation if clean, fine + rep hit if not. */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onInspection(InspectionEvent event) {
        if (event.passed) {
            finance.addRevenue(event.amount);
            guestService.boostReputation();
        } else {
            finance.addExpense(event.amount);
            guestService.registerUnhappyDeparture();
        }
        pushMoney();
        ui.showMessage(event.message);
    }

    /**
     * A VIP shows up with a big budget. If a vacant bedroom fits them they check
     * in (more room + meal revenue) and reputation ticks up; otherwise they walk
     * and the player just gets a heads-up.
     */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onVipArrived(VipArrivedEvent event) {
        Guest vip = new Guest("VIP #" + nextGuestId, 48, event.budget, true);
        Bedroom room = guestService.pickRoomFor(vip, rooms);
        if (room != null && checkInService.checkIn(vip, room)) {
            // checkIn posts GuestArrivedEvent -> onGuestArrived bumps the id + redraws.
            guestService.boostReputation();
            ui.showMessage("A VIP just checked in — treat them well!");
        } else {
            ui.showMessage("A VIP stopped by, but you had no room for them.");
        }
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
        // the timing by hiring just before a wage cycle and getting a day free.
        float signingCost = WageService.DAILY_WAGE_PER_CLEANER;
        if (!finance.canAfford(signingCost)) {
            lastBuildError = "Not enough money to hire.";
            return false;
        }
        finance.addExpense(signingCost);
        staffService.hireCleaner(floor);
        pushMoney();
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

        pushMoney();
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
                        option.width, option.nightlyBase, option.buildCost);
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
