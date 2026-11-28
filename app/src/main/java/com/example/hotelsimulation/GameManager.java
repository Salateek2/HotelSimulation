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

import com.example.hotelsimulation.persistence.SaveCodec;

import org.greenrobot.eventbus.EventBus;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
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
    /**
     * Enough to follow the whole tutorial path (bedroom $500 + cleaner $50 +
     * restaurant $1500 = $2050) and still have a little left over for the
     * first day's wages and tax before any guest has paid.
     */
    private static final float STARTING_MONEY = 2500f;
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

    // --- New-player guide ---
    private final Tutorial tutorial = new Tutorial();
    /** Set when a guest has been seated / a stay has been paid (tutorial goals). */
    private boolean sawGuest = false;
    private boolean sawCheckoutPayment = false;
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
        this.randomEventService = new RandomEventService(rooms, finance);
        this.pricingService = new PricingService(rooms, DEFAULT_BEDROOM_PRICE_PER_NIGHT);
        this.taxService = new TaxService(finance, rooms);
    }

    public void startNewGame() {
        rooms.clear();
        tickCount = 0;
        gameOver = false;
        inDebtWarned = false;
        taxIntroduced = false;
        tutorial.restore(0);
        sawGuest = false;
        sawCheckoutPayment = false;

        Lobby lobby = new Lobby();
        grid.place(lobby, 0, 0);
        rooms.add(lobby);

        pushMoney();
        ui.updateTime(tickCount);   // show "Day 1 · 00:00" before first tick
        ui.updateRate(pricingService.getCurrentRate());
        ui.updateGoal(tutorial.current(), null);
        ui.redraw();

        startTicking();
    }

    // -------- Save / load --------

    /** Bump when the save layout changes in a way old saves can't satisfy. */
    private static final int SAVE_VERSION = 1;

    public boolean isGameOver() { return gameOver; }

    /** Snapshot the whole playthrough as JSON. */
    public JSONObject saveState() throws JSONException {
        JSONObject s = new JSONObject();
        s.put("version", SAVE_VERSION);
        s.put("tickCount", tickCount);
        s.put("nextRoomId", nextRoomId);
        s.put("nextGuestId", nextGuestId);
        s.put("inDebtWarned", inDebtWarned);
        s.put("taxIntroduced", taxIntroduced);
        s.put("tutorialStep", tutorial.current().ordinal());

        JSONObject fin = new JSONObject();
        fin.put("balance", finance.getBalance());
        fin.put("totalRevenue", finance.getTotalRevenue());
        fin.put("totalExpenses", finance.getTotalExpenses());
        fin.put("debt", finance.getDebt());
        s.put("finance", fin);

        JSONArray roomArray = new JSONArray();
        for (Room room : rooms) roomArray.put(SaveCodec.roomToJson(room));
        s.put("rooms", roomArray);

        JSONObject cleaners = new JSONObject();
        for (int f = 0; f < grid.getFloors(); f++) {
            int count = staffService.getCleanerCount(f);
            if (count > 0) cleaners.put(String.valueOf(f), count);
        }
        s.put("cleaners", cleaners);

        s.put("reputation", guestService.getArrivalMultiplier());
        s.put("ticksSinceLastEvent", randomEventService.getTicksSinceLastEvent());

        JSONArray seats = new JSONArray();
        for (long t : guestNeedsService.getSeatFreeTicks()) seats.put(t);
        s.put("restaurantSeats", seats);
        return s;
    }

    /**
     * Resume a playthrough from {@link #saveState()} output and start the
     * clock. Call on a FRESH GameManager instead of startNewGame().
     *
     * Throws (JSONException or a RuntimeException) if the save is unreadable
     * or doesn't fit the grid; this manager may then be half-loaded, so the
     * caller must dispose() it and build a new one.
     */
    public void loadGame(JSONObject s) throws JSONException {
        if (s.getInt("version") != SAVE_VERSION) {
            throw new JSONException("Unsupported save version " + s.getInt("version"));
        }

        // Parse everything before touching live state.
        List<Room> loaded = new ArrayList<>();
        JSONArray roomArray = s.getJSONArray("rooms");
        for (int i = 0; i < roomArray.length(); i++) {
            loaded.add(SaveCodec.roomFromJson(roomArray.getJSONObject(i)));
        }
        JSONObject fin = s.getJSONObject("finance");

        rooms.clear();
        for (Room room : loaded) {
            grid.place(room, room.getFloor(), room.getStartX());   // throws if it doesn't fit
            rooms.add(room);
        }

        finance.restore(
                (float) fin.getDouble("balance"),
                (float) fin.getDouble("totalRevenue"),
                (float) fin.getDouble("totalExpenses"),
                (float) fin.getDouble("debt"));

        JSONObject cleaners = s.getJSONObject("cleaners");
        for (int f = 0; f < grid.getFloors(); f++) {
            staffService.setCleanerCount(f, cleaners.optInt(String.valueOf(f), 0));
        }

        guestService.setArrivalMultiplier((float) s.getDouble("reputation"));
        randomEventService.setTicksSinceLastEvent(s.getInt("ticksSinceLastEvent"));

        List<Long> seats = new ArrayList<>();
        JSONArray seatArray = s.getJSONArray("restaurantSeats");
        for (int i = 0; i < seatArray.length(); i++) seats.add(seatArray.getLong(i));
        guestNeedsService.restoreSeatFreeTicks(seats);

        tickCount     = s.getLong("tickCount");
        nextRoomId    = s.getInt("nextRoomId");
        nextGuestId   = s.getInt("nextGuestId");
        inDebtWarned  = s.getBoolean("inDebtWarned");
        taxIntroduced = s.getBoolean("taxIntroduced");
        // Older saves have no guide progress: start it, and checkTutorial()
        // below skips every goal the hotel has already met.
        tutorial.restore(s.optInt("tutorialStep", 0));
        gameOver = false;

        pushMoney();
        ui.updateTime(tickCount);
        ui.updateRate(pricingService.getCurrentRate());
        checkTutorial(false);
        ui.updateGoal(tutorial.current(), null);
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
        checkTutorial(true);
    }

    // -------- New-player guide --------

    public Tutorial getTutorial() { return tutorial; }

    /** Player chose to skip the guide. */
    public void skipTutorial() {
        tutorial.skipAll();
        ui.updateGoal(tutorial.current(), null);
        ui.redraw();
    }

    /**
     * Advance past every goal that's already met. With {@code announce}, the
     * UI is told which goal was just finished so Rosa can cheer.
     */
    private void checkTutorial(boolean announce) {
        Tutorial.Step finished = null;
        while (!tutorial.isDone() && isGoalMet(tutorial.current())) {
            finished = tutorial.advance();
        }
        if (finished != null && announce) {
            ui.updateGoal(tutorial.current(), finished);
            ui.redraw();
        }
    }

    private boolean isGoalMet(Tutorial.Step step) {
        switch (step) {
            case BUILD_BEDROOM:
                return countRooms(Bedroom.class) > 0;
            case HIRE_CLEANER:
                for (int f = 0; f < grid.getFloors(); f++) {
                    if (staffService.getCleanerCount(f) > 0) return true;
                }
                return false;
            case FIRST_GUEST:
                if (sawGuest) return true;
                for (Room r : rooms) {
                    if (r instanceof Bedroom && ((Bedroom) r).getCurrentGuest() != null) return true;
                }
                return false;
            case BUILD_DINING:
                return countRooms(Restaurant.class) + countRooms(Bar.class) > 0;
            case FIRST_PAYMENT:
                return sawCheckoutPayment;
            case BUILD_UP:
                return isElevatorAt(1, grid.getWidth() - 1);
            default:
                return true;
        }
    }

    private int countRooms(Class<? extends Room> type) {
        int n = 0;
        for (Room r : rooms) if (type.isInstance(r)) n++;
        return n;
    }

    /**
     * The board cell the current goal wants the player to tap, as
     * {floor, col, widthInCells}, or null when the goal isn't about a spot on the board.
     */
    public int[] getGoalCell() {
        switch (tutorial.current().pointer) {
            case EMPTY_CELL_NEXT_TO_LOBBY: return firstFreeGroundCell(1);   // {floor, col, width}
            case DINING_SPOT:              return firstFreeGroundCell(2);
            case ELEVATOR_SPOT: {
                int last = grid.getWidth() - 1;
                for (int f = 0; f < Math.min(2, grid.getFloors()); f++) {
                    if (!isElevatorAt(f, last)) {
                        return grid.getRoomAt(f, last) == null ? new int[] { f, last, 1 } : null;
                    }
                }
                return null;
            }
            default: return null;
        }
    }

    /** Leftmost empty ground-floor run of {@code width} cells touching a built room. */
    private int[] firstFreeGroundCell(int width) {
        int cols = grid.getWidth();
        for (int c = 0; c + width <= cols; c++) {
            boolean free = true;
            for (int x = c; x < c + width; x++) {
                if (grid.getRoomAt(0, x) != null) { free = false; break; }
            }
            if (!free) continue;
            boolean touches = grid.isOccupied(0, c - 1) || grid.isOccupied(0, c + width)
                    || grid.isOccupied(1, c);
            if (touches) return new int[] { 0, c, width };
        }
        return null;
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
        sawCheckoutPayment = true;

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
        sawGuest = true;
        checkTutorial(true);
        ui.redraw();
    }

    /**
     * A guest got so unhappy they walked out mid-stay (posted by
     * GuestNeedsService). They pay for every night they started — the rest of
     * the booking is forfeit — the room goes to CLEANING, and the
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
        // Every night they started is billed (rounded up), capped at the booking.
        int nightsBooked = Math.max(1, guest.getStayDuration() / 24);
        int nightsStayed = Math.min(nightsBooked, Math.max(0, (ticksStayed + 23) / 24));
        float revenue    = bedroom.getPricePerNight() * nightsStayed;

        if (revenue > 0f) {
            finance.addRevenue(revenue);
            sawCheckoutPayment = true;
        }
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
        checkTutorial(true);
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
        } else {
            ui.showRoomDetails(room);
        }
    }

    // -------- Room details + selling --------

    /** Fraction of the build cost refunded when a room is sold. */
    private static final float SELL_REFUND = 0.5f;

    /** Short heading for the room panel, e.g. "Bedroom (2 cells) · floor 3". */
    public String getRoomTitle(Room room) {
        String name;
        if (room instanceof Lobby)           name = "Lobby";
        else if (room instanceof Bedroom)    name = "Bedroom (" + room.getWidth()
                                                    + (room.getWidth() == 1 ? " cell)" : " cells)");
        else if (room instanceof Restaurant) name = "Restaurant";
        else if (room instanceof Bar)        name = "Bar";
        else if (room instanceof Elevator)   name = "Elevator";
        else                                 name = "Room";
        return name + " · floor " + room.getFloor();
    }

    /** Multi-line, player-readable snapshot of what's going on in a room. */
    public String describeRoom(Room room) {
        StringBuilder sb = new StringBuilder();
        if (room instanceof Bedroom) {
            Bedroom b = (Bedroom) room;
            Guest g = b.getCurrentGuest();
            if (g != null) {
                int nights = Math.max(1, g.getStayDuration() / 24);
                sb.append(g.getName()).append(g.isVip() ? " (VIP)" : "").append(" is staying here.\n");
                sb.append("Booked ").append(nights).append(nights == 1 ? " night" : " nights")
                  .append(" at $").append(b.getPricePerNight()).append("/night — ")
                  .append(Math.max(0, g.getTicksRemaining())).append("h left.\n");
                sb.append("Mood: ").append(Math.round(g.getSatisfaction() * 100)).append("%");
                if (g.getSatisfaction() < 0.3f) sb.append(" — unhappy, may walk out");
                sb.append("\nHunger: ").append(Math.round(g.getHunger() * 100)).append("%");
                if (g.isHungry()) sb.append(" — hungry, needs a free restaurant seat");
                sb.append("\n");
                if (staffService.getCleanerCount(b.getFloor()) == 0) {
                    sb.append("No cleaner on this floor — the guest's mood is dropping.\n");
                }
            } else if (b.getStatus() == RoomStatus.CLEANING) {
                int needed = b.getWidth() * CleaningService.CLEAN_TICKS_PER_CELL;
                sb.append("Dirty — can't be rented until it's cleaned.\n");
                if (staffService.getCleanerCount(b.getFloor()) == 0) {
                    sb.append("No cleaner on this floor! Hire one from the Staff button.\n");
                } else {
                    sb.append("Cleaning: ").append(b.getCleaningWork()).append(" of ")
                      .append(needed).append("h done.\n");
                }
            } else {
                sb.append("Vacant and ready for a guest.\n");
                sb.append("Current rate: $").append(b.getPricePerNight()).append("/night")
                  .append(" (base $").append(b.getBasePrice()).append(").\n");
            }
        } else if (room instanceof Restaurant) {
            sb.append("Feeds hungry guests for $30 a meal.\n");
            sb.append("Seats: ").append(((Restaurant) room).getCapacity())
              .append(" — each meal holds a seat for ")
              .append(Restaurant.MEAL_DURATION_TICKS).append("h.\n");
        } else if (room instanceof Bar) {
            sb.append("Guests drop in for a $15 drink, which also lifts their mood.\n");
            sb.append("Serves up to ").append(((Bar) room).getCapacity()).append(" drinks an hour.\n");
        } else if (room instanceof Elevator) {
            sb.append("Lets you build on this floor");
            sb.append(room.getFloor() + 1 < grid.getFloors() ? " and extend the shaft upward.\n" : ".\n");
        } else if (room instanceof Lobby) {
            sb.append("The entrance to your hotel. Every guest arrives through here.\n");
        }
        sb.append("City tax: $").append(Math.round(taxService.dailyTaxFor(room))).append("/day.");
        return sb.toString();
    }

    /** What selling this room pays back. */
    public int getSellValue(Room room) {
        return Math.round(room.getBuildCost() * SELL_REFUND);
    }

    /** Null if the room can be sold right now, otherwise a short reason why not. */
    public String getSellBlockReason(Room room) {
        if (room instanceof Lobby) return "The lobby can't be sold.";
        if (room instanceof Bedroom && ((Bedroom) room).getCurrentGuest() != null) {
            return "A guest is staying here.";
        }
        if (room instanceof Elevator) {
            int floor = room.getFloor();
            if (isElevatorAt(floor + 1, room.getStartX())) {
                return "Sell the elevator above it first.";
            }
            if (floor >= 1) {
                for (Room other : rooms) {
                    if (other != room && other.getFloor() == floor) {
                        return "Other rooms on this floor depend on it.";
                    }
                }
            }
        }
        return null;
    }

    /**
     * Demolish a room and refund part of its build cost. Returns null on
     * success, or the reason it couldn't be sold (re-checked here because the
     * room's situation may have changed while the panel was open).
     */
    public String sellRoom(Room room) {
        if (!rooms.contains(room)) return "That room is already gone.";
        String blocked = getSellBlockReason(room);
        if (blocked != null) return blocked;

        grid.remove(room);
        rooms.remove(room);
        finance.addRevenue(getSellValue(room));

        pushMoney();
        ui.redraw();
        return null;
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
        checkTutorial(true);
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
