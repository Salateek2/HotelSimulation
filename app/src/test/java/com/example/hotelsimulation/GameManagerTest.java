package com.example.hotelsimulation;

import com.example.hotelsimulation.event.GuestLeftEarlyEvent;
import com.example.hotelsimulation.event.financerelated.PaymentReceivedEvent;
import com.example.hotelsimulation.event.random.EmergencyEvent;
import com.example.hotelsimulation.event.random.InspectionEvent;
import com.example.hotelsimulation.event.random.VipArrivedEvent;
import com.example.hotelsimulation.event.system.TickEvent;
import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.enums.RoomType;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Elevator;
import com.example.hotelsimulation.model.room.Lobby;
import com.example.hotelsimulation.model.room.Room;

import org.greenrobot.eventbus.EventBus;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Tests GameManager through its public API, with a fake UI. The real game
 * clock (an Android Handler) is a no-op here, so ticks are posted by hand.
 * Ticks are only posted where the random services can't fire: random events
 * need a day of cooldown, and guests only arrive when a bedroom is VACANT.
 */
public class GameManagerTest {

    private static final int START_MONEY = 2500;
    private static final int LAST_COL = 9;   // grid is 6 floors x 10 columns

    private FakeGameUI ui;
    private GameManager gm;
    private final List<GameManager> extraManagers = new ArrayList<>();
    private EventRecorder recorder;

    @Before
    public void setUp() {
        ui = new FakeGameUI();
        gm = new GameManager(ui);
        gm.startNewGame();
        recorder = EventRecorder.start();
    }

    @After
    public void tearDown() {
        gm.dispose();
        for (GameManager other : extraManagers) other.dispose();
        recorder.stop();
    }

    // ---- helpers ----

    /** The real build catalog, fetched the way the UI gets it: by tapping an empty cell. */
    private BuildOption option(RoomType type, int width) {
        gm.handleTap(5, 0);
        for (BuildOption o : ui.buildOptions) {
            if (o.type == type && o.width == width) return o;
        }
        throw new AssertionError("No build option " + type + " x" + width);
    }

    private BuildOption bedroom1() { return option(RoomType.BEDROOM, 1); }
    private BuildOption elevator() { return option(RoomType.ELEVATOR, 1); }

    private Bedroom buildBedroomAt(int floor, int col) {
        assertTrue(gm.getLastBuildError(), gm.tryBuild(bedroom1(), floor, col));
        return (Bedroom) gm.getGrid().getRoomAt(floor, col);
    }

    private void tick(long n) {
        EventBus.getDefault().post(new TickEvent(n));
    }

    // ---- new game ----

    @Test
    public void newGameStartsWithLobbyAndStartingMoney() {
        assertEquals(1, gm.getRooms().size());
        assertTrue(gm.getRooms().get(0) instanceof Lobby);
        assertTrue(gm.getGrid().getRoomAt(0, 0) instanceof Lobby);
        assertTrue(gm.getGrid().getRoomAt(0, 1) instanceof Lobby);
        assertEquals(START_MONEY, gm.getMoney());
        assertEquals(START_MONEY, ui.money);
        assertEquals(0, ui.debt);
        assertEquals(Tutorial.Step.BUILD_BEDROOM, ui.goal);
        assertTrue(gm.isTicking());
        assertFalse(gm.isGameOver());
    }

    // ---- taps ----

    @Test
    public void tappingEmptyCellOpensBuildMenu() {
        gm.handleTap(0, 4);
        assertEquals(0, ui.buildMenuFloor);
        assertEquals(4, ui.buildMenuCol);
        assertEquals(6, ui.buildOptions.size());
    }

    @Test
    public void tappingRoomShowsDetails() {
        gm.handleTap(0, 1);
        assertTrue(ui.detailsRoom instanceof Lobby);
    }

    @Test
    public void tappingOffGridDoesNothing() {
        gm.handleTap(-1, 0);
        gm.handleTap(0, 10);
        assertNull(ui.buildOptions);
        assertNull(ui.detailsRoom);
    }

    // ---- building ----

    @Test
    public void buildingNextToLobbyChargesAndPlaces() {
        Bedroom b = buildBedroomAt(0, 2);
        assertNotNull(b);
        assertEquals(2, gm.getRooms().size());
        assertEquals(START_MONEY - 500, gm.getMoney());
        assertEquals(START_MONEY - 500, ui.money);
        assertNull(gm.getLastBuildError());
    }

    @Test
    public void roomIdsIncrease() {
        Bedroom a = buildBedroomAt(0, 2);
        Bedroom b = buildBedroomAt(0, 3);
        assertEquals(a.getRoomId() + 1, b.getRoomId());
    }

    @Test
    public void cannotBuildWithGap() {
        assertFalse(gm.tryBuild(bedroom1(), 0, 5));
        assertEquals("Must touch an existing room — no gaps allowed.", gm.getLastBuildError());
        assertEquals(START_MONEY, gm.getMoney());
    }

    @Test
    public void cannotBuildOverExistingRoom() {
        assertFalse(gm.tryBuild(bedroom1(), 0, 1));
        assertEquals("Doesn't fit here.", gm.getLastBuildError());
    }

    @Test
    public void wideRoomCannotOverflowGrid() {
        assertTrue(gm.tryBuild(elevator(), 0, LAST_COL));
        assertFalse(gm.tryBuild(option(RoomType.BEDROOM, 2), 0, LAST_COL));
    }

    @Test
    public void upperFloorNeedsElevator() {
        assertFalse(gm.tryBuild(bedroom1(), 1, 0));
        assertEquals("No elevator reaches this floor — build the shaft first.", gm.getLastBuildError());
    }

    @Test
    public void elevatorsOnlyOnRightmostColumn() {
        assertFalse(gm.tryBuild(elevator(), 0, 2));
        assertEquals("Elevators can only go on the rightmost column.", gm.getLastBuildError());
    }

    @Test
    public void elevatorNeedsShaftBelow() {
        assertFalse(gm.tryBuild(elevator(), 1, LAST_COL));
        assertEquals("Need an elevator on the floor below first.", gm.getLastBuildError());
    }

    @Test
    public void groundElevatorIsExemptFromAdjacency() {
        // Column 9 touches nothing on a new hotel, but elevators are anchors.
        assertTrue(gm.tryBuild(elevator(), 0, LAST_COL));
        assertTrue(gm.tryBuild(elevator(), 1, LAST_COL));
        // Floor 1 is now reachable; a room touching the shaft can go there.
        assertTrue(gm.getLastBuildError(), gm.tryBuild(bedroom1(), 1, LAST_COL - 1));
        assertEquals(START_MONEY - 300 - 300 - 500, gm.getMoney());
    }

    @Test
    public void cannotBuildWithoutMoney() {
        assertTrue(gm.tryBuild(option(RoomType.BEDROOM, 3), 0, 2));   // 1300
        assertTrue(gm.tryBuild(option(RoomType.BEDROOM, 2), 0, 5));   // 900 -> 300 left
        assertFalse(gm.tryBuild(bedroom1(), 0, 7));                    // 500
        assertEquals("Not enough money.", gm.getLastBuildError());
        assertEquals(300, gm.getMoney());
        assertNull(gm.getGrid().getRoomAt(0, 7));
    }

    @Test
    public void failedBuildDoesNotConsumeRoomId() {
        assertFalse(gm.tryBuild(bedroom1(), 0, 5));
        Bedroom first = buildBedroomAt(0, 2);
        assertEquals(1, first.getRoomId());
    }

    // ---- staff ----

    @Test
    public void hiringCleanerCostsOneDaysWage() {
        assertTrue(gm.hireCleaner(0));
        assertEquals(START_MONEY - 50, gm.getMoney());
        assertEquals(1, gm.getStaffService().getCleanerCount(0));
    }

    @Test
    public void cannotHireOnMissingFloor() {
        assertFalse(gm.hireCleaner(-1));
        assertFalse(gm.hireCleaner(6));
        assertEquals(START_MONEY, gm.getMoney());
    }

    @Test
    public void cannotHireWhenBroke() {
        EventBus.getDefault().post(new EmergencyEvent(START_MONEY - 10, "test"));
        assertFalse(gm.hireCleaner(0));
        assertEquals("Not enough money to hire.", gm.getLastBuildError());
    }

    @Test
    public void firingWithNoCleanersFails() {
        assertFalse(gm.fireCleaner(0));
        gm.hireCleaner(0);
        assertTrue(gm.fireCleaner(0));
        assertEquals(0, gm.getStaffService().getCleanerCount(0));
    }

    // ---- selling ----

    @Test
    public void lobbyCannotBeSold() {
        Room lobby = gm.getRooms().get(0);
        assertEquals("The lobby can't be sold.", gm.sellRoom(lobby));
        assertEquals(1, gm.getRooms().size());
    }

    @Test
    public void sellingRefundsHalfAndFreesCells() {
        Bedroom b = buildBedroomAt(0, 2);
        assertEquals(250, gm.getSellValue(b));
        assertNull(gm.sellRoom(b));
        assertEquals(START_MONEY - 500 + 250, gm.getMoney());
        assertNull(gm.getGrid().getRoomAt(0, 2));
        assertFalse(gm.getRooms().contains(b));
        assertEquals("That room is already gone.", gm.sellRoom(b));
    }

    @Test
    public void occupiedBedroomCannotBeSold() {
        Bedroom b = buildBedroomAt(0, 2);
        assertTrue(gm.tryCheckInGuest());
        assertEquals("A guest is staying here.", gm.sellRoom(b));
    }

    @Test
    public void elevatorWithShaftAboveCannotBeSold() {
        gm.tryBuild(elevator(), 0, LAST_COL);
        gm.tryBuild(elevator(), 1, LAST_COL);
        Room ground = gm.getGrid().getRoomAt(0, LAST_COL);
        assertEquals("Sell the elevator above it first.", gm.getSellBlockReason(ground));
    }

    @Test
    public void elevatorServingRoomsCannotBeSold() {
        gm.tryBuild(elevator(), 0, LAST_COL);
        gm.tryBuild(elevator(), 1, LAST_COL);
        buildBedroomAt(1, LAST_COL - 1);
        Room upper = gm.getGrid().getRoomAt(1, LAST_COL);
        assertEquals("Other rooms on this floor depend on it.", gm.getSellBlockReason(upper));
    }

    @Test
    public void topElevatorAloneCanBeSold() {
        gm.tryBuild(elevator(), 0, LAST_COL);
        gm.tryBuild(elevator(), 1, LAST_COL);
        Room upper = gm.getGrid().getRoomAt(1, LAST_COL);
        assertNull(gm.sellRoom(upper));
        assertNull(gm.getGrid().getRoomAt(1, LAST_COL));
    }

    // ---- guests ----

    @Test
    public void manualCheckInOnlyUsesVacantRooms() {
        assertFalse(gm.tryCheckInGuest());   // no bedrooms
        Bedroom b = buildBedroomAt(0, 2);
        b.setStatus(RoomStatus.CLEANING);
        assertFalse(gm.tryCheckInGuest());
        b.setStatus(RoomStatus.VACANT);
        assertTrue(gm.tryCheckInGuest());
        assertEquals(RoomStatus.OCCUPIED, b.getStatus());
        assertNotNull(b.getCurrentGuest());
    }

    @Test
    public void guestChecksOutWhenStayEndsAndPays() {
        Bedroom b = buildBedroomAt(0, 2);
        int price = b.getPricePerNight();
        assertTrue(gm.tryCheckInGuest());   // stay of 1 tick
        Guest guest = b.getCurrentGuest();

        tick(1);

        assertNull(b.getCurrentGuest());
        assertEquals(RoomStatus.CLEANING, b.getStatus());
        assertEquals(START_MONEY - 500 + price, gm.getMoney());
        List<PaymentReceivedEvent> paid = recorder.of(PaymentReceivedEvent.class);
        assertEquals(1, paid.size());
        assertSame(guest, paid.get(0).guest);
        assertEquals(price, paid.get(0).amount, 0.001f);
    }

    @Test
    public void multiNightStayChargesEveryNight() {
        Bedroom b = buildBedroomAt(0, 2);
        Guest g = new Guest("Long", 72, 1000f, false);   // 3 nights
        g.setTicksRemaining(1);
        b.setCurrentGuest(g);
        b.setStatus(RoomStatus.OCCUPIED);
        int price = b.getPricePerNight();

        tick(1);

        assertEquals(START_MONEY - 500 + 3 * price, gm.getMoney());
    }

    @Test
    public void guestLeavingEarlyPaysStartedNightsAndHurtsReputation() throws JSONException {
        Bedroom b = buildBedroomAt(0, 2);
        Guest g = new Guest("Grumpy", 48, 1000f, false);   // 2 nights booked
        g.setTicksRemaining(48 - 30);                       // 30h in = 2 nights started
        b.setCurrentGuest(g);
        b.setStatus(RoomStatus.OCCUPIED);
        int price = b.getPricePerNight();

        EventBus.getDefault().post(new GuestLeftEarlyEvent(g, b));

        assertEquals(START_MONEY - 500 + 2 * price, gm.getMoney());
        assertNull(b.getCurrentGuest());
        assertEquals(RoomStatus.CLEANING, b.getStatus());
        assertEquals(0.85, gm.saveState().getDouble("reputation"), 0.001);

        // A duplicate event for the same guest must not pay twice.
        EventBus.getDefault().post(new GuestLeftEarlyEvent(g, b));
        assertEquals(START_MONEY - 500 + 2 * price, gm.getMoney());
    }

    @Test
    public void guestLeavingBeforeFirstHourPaysNothing() {
        Bedroom b = buildBedroomAt(0, 2);
        Guest g = new Guest("Quick", 24, 1000f, false);
        b.setCurrentGuest(g);
        b.setStatus(RoomStatus.OCCUPIED);

        EventBus.getDefault().post(new GuestLeftEarlyEvent(g, b));

        assertEquals(START_MONEY - 500, gm.getMoney());
        assertTrue(recorder.of(PaymentReceivedEvent.class).isEmpty());
    }

    @Test
    public void vipChecksIntoVacantRoom() {
        Bedroom b = buildBedroomAt(0, 2);
        EventBus.getDefault().post(new VipArrivedEvent(1000f));
        assertNotNull(b.getCurrentGuest());
        assertTrue(b.getCurrentGuest().isVip());
        assertTrue(ui.sawMessageContaining("VIP just checked in"));
    }

    @Test
    public void vipWalksAwayWithoutRoom() {
        EventBus.getDefault().post(new VipArrivedEvent(1000f));
        assertTrue(ui.sawMessageContaining("no room for them"));
    }

    // ---- random events ----

    @Test
    public void passedInspectionPaysOut() {
        EventBus.getDefault().post(new InspectionEvent(true, 200f, "Passed"));
        assertEquals(START_MONEY + 200, gm.getMoney());
        assertTrue(ui.messages.contains("Passed"));
    }

    @Test
    public void failedInspectionFinesAndHurtsReputation() throws JSONException {
        EventBus.getDefault().post(new InspectionEvent(false, 200f, "Failed"));
        assertEquals(START_MONEY - 200, gm.getMoney());
        assertEquals(0.85, gm.saveState().getDouble("reputation"), 0.001);
    }

    // ---- bank / bankruptcy ----

    @Test
    public void overspendingBecomesDebtAndWarnsOnce() {
        EventBus.getDefault().post(new EmergencyEvent(START_MONEY + 100, "Pipe burst"));
        assertEquals(0, ui.money);
        assertEquals(100, ui.debt);
        assertTrue(ui.sawMessageContaining("You're in the red"));

        EventBus.getDefault().post(new EmergencyEvent(10, "Another"));
        int warnings = 0;
        for (String m : ui.messages) if (m.contains("You're in the red")) warnings++;
        assertEquals(1, warnings);
    }

    @Test
    public void debtOnlyChangesOnDayBoundary() {
        EventBus.getDefault().post(new EmergencyEvent(START_MONEY + 100, "Pipe burst"));
        tick(23);
        assertEquals(100, ui.debt);

        tick(24);   // interest (+10%) and the lobby's $20 city tax, in some order
        assertTrue("debt was " + ui.debt, ui.debt >= 128 && ui.debt <= 132);
        assertFalse(gm.isGameOver());
    }

    @Test
    public void debtPastCeilingEndsTheGame() {
        EventBus.getDefault().post(new EmergencyEvent(START_MONEY + 3500, "Disaster"));
        assertFalse(gm.isGameOver());   // only checked once a day

        tick(24);

        assertTrue(gm.isGameOver());
        assertFalse(gm.isTicking());
        assertNotNull(ui.gameOverMessage);
        assertTrue(ui.gameOverMessage.startsWith("Bankrupt!"));
    }

    @Test
    public void ticksAreIgnoredAfterGameOver() {
        EventBus.getDefault().post(new EmergencyEvent(START_MONEY + 3500, "Disaster"));
        tick(24);
        long shownTime = ui.time;
        tick(25);
        assertEquals(shownTime, ui.time);
    }

    // ---- tutorial ----

    @Test
    public void tutorialAdvancesThroughBuildingAndHiring() {
        buildBedroomAt(0, 2);
        assertEquals(Tutorial.Step.HIRE_CLEANER, ui.goal);
        assertEquals(Tutorial.Step.BUILD_BEDROOM, ui.justCompleted);

        gm.hireCleaner(0);
        assertEquals(Tutorial.Step.FIRST_GUEST, ui.goal);
    }

    @Test
    public void goalCellPointsNextToLobby() {
        assertArrayEquals(new int[] { 0, 2, 1 }, gm.getGoalCell());
    }

    @Test
    public void skippingTutorialFinishesIt() {
        gm.skipTutorial();
        assertEquals(Tutorial.Step.DONE, ui.goal);
        assertTrue(gm.getTutorial().isDone());
        assertNull(gm.getGoalCell());
    }

    // ---- room descriptions ----

    @Test
    public void roomTitlesAndDescriptions() {
        assertTrue(gm.tryBuild(option(RoomType.BEDROOM, 2), 0, 2));
        Room b = gm.getGrid().getRoomAt(0, 2);
        assertEquals("Bedroom (2 cells) · floor 0", gm.getRoomTitle(b));
        String text = gm.describeRoom(b);
        assertTrue(text, text.contains("Vacant and ready for a guest."));
        assertTrue(text, text.endsWith("City tax: $20/day."));

        assertEquals("Lobby · floor 0", gm.getRoomTitle(gm.getRooms().get(0)));
    }

    @Test
    public void dirtyRoomWithoutCleanerSaysSo() {
        Bedroom b = buildBedroomAt(0, 2);
        b.setStatus(RoomStatus.CLEANING);
        assertTrue(gm.describeRoom(b).contains("No cleaner on this floor!"));
    }

    // ---- save / load ----

    @Test
    public void saveAndLoadRestoresTheHotel() throws JSONException {
        buildBedroomAt(0, 2);
        gm.tryBuild(elevator(), 0, LAST_COL);
        gm.hireCleaner(0);
        gm.tryCheckInGuest();
        JSONObject save = gm.saveState();
        int money = gm.getMoney();

        FakeGameUI ui2 = new FakeGameUI();
        GameManager loaded = new GameManager(ui2);
        extraManagers.add(loaded);
        gm.dispose();   // only one live game on the bus at a time, like the app
        loaded.loadGame(new JSONObject(save.toString()));

        assertEquals(3, loaded.getRooms().size());
        assertEquals(money, loaded.getMoney());
        assertEquals(money, ui2.money);
        assertEquals(1, loaded.getStaffService().getCleanerCount(0));
        assertTrue(loaded.getGrid().getRoomAt(0, LAST_COL) instanceof Elevator);
        Bedroom b = (Bedroom) loaded.getGrid().getRoomAt(0, 2);
        assertNotNull(b.getCurrentGuest());
        assertEquals(RoomStatus.OCCUPIED, b.getStatus());
        assertEquals(Tutorial.Step.BUILD_DINING, loaded.getTutorial().current());
        assertTrue(loaded.isTicking());
    }

    @Test
    public void loadedGameKeepsRoomIdCounter() throws JSONException {
        buildBedroomAt(0, 2);
        JSONObject save = gm.saveState();

        GameManager loaded = new GameManager(new FakeGameUI());
        extraManagers.add(loaded);
        gm.dispose();
        loaded.loadGame(save);

        assertTrue(loaded.tryBuild(bedroom1(), 0, 3));
        assertEquals(2, loaded.getGrid().getRoomAt(0, 3).getRoomId());
    }

    @Test(expected = JSONException.class)
    public void loadRejectsUnknownSaveVersion() throws JSONException {
        JSONObject save = gm.saveState();
        save.put("version", 99);
        GameManager loaded = new GameManager(new FakeGameUI());
        extraManagers.add(loaded);
        loaded.loadGame(save);
    }
}
