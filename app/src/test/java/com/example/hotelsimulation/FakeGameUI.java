package com.example.hotelsimulation;

import com.example.hotelsimulation.model.room.Room;

import java.util.ArrayList;
import java.util.List;

/** Test double for the screen: remembers the latest values GameManager pushed. */
public class FakeGameUI implements GameUI {

    public int money = Integer.MIN_VALUE;
    public int debt = Integer.MIN_VALUE;
    public int rate = Integer.MIN_VALUE;
    public long time = -1;
    public Tutorial.Step goal;
    public Tutorial.Step justCompleted;
    public int redraws;
    public final List<String> messages = new ArrayList<>();
    public String gameOverMessage;
    public Room detailsRoom;
    public List<BuildOption> buildOptions;
    public int buildMenuFloor = -1;
    public int buildMenuCol = -1;

    @Override public void updateMoney(int newAmount) { money = newAmount; }
    @Override public void updateDebt(int debt) { this.debt = debt; }
    @Override public void updateRate(int ratePerNight) { rate = ratePerNight; }
    @Override public void updateTime(long tickNumber) { time = tickNumber; }

    @Override public void updateGoal(Tutorial.Step current, Tutorial.Step justCompleted) {
        goal = current;
        this.justCompleted = justCompleted;
    }

    @Override public void redraw() { redraws++; }
    @Override public void showMessage(String message) { messages.add(message); }
    @Override public void showGameOver(String message) { gameOverMessage = message; }
    @Override public void showRoomDetails(Room room) { detailsRoom = room; }

    @Override public void showBuildMenu(int floor, int col, List<BuildOption> options) {
        buildMenuFloor = floor;
        buildMenuCol = col;
        buildOptions = options;
    }

    public boolean sawMessageContaining(String text) {
        for (String m : messages) if (m.contains(text)) return true;
        return false;
    }
}
