package com.example.hotelsimulation.model;

public class Guest {
    private String name;
    private int stayDuration;        // in ticks
    private int ticksRemaining;
    private float satisfaction;      // 0.0 - 1.0
    private boolean isVip;
    private boolean isHungry;
    private float hunger;            // 0.0 = just ate, 1.0 = starving
    private boolean hasComplained;   // latch so we only complain once per unhappy spell
    private int roomId;
    private float dailyBudget;

    public Guest(String name, int stayDuration, float dailyBudget, boolean isVip) {
        this.name = name;
        this.stayDuration = stayDuration;
        this.ticksRemaining = stayDuration;  // starts full
        this.dailyBudget = dailyBudget;
        this.isVip = isVip;
        this.satisfaction = 1.0f;            // starts happy
        this.isHungry = false;
        this.hunger = 0f;                    // arrives well-fed
        this.hasComplained = false;
        this.roomId = -1;                    // -1 means not checked in yet
    }

    // name
    public String getName() { return name; }

    // stayDuration
    public int getStayDuration() { return stayDuration; }

    // ticksRemaining
    public int getTicksRemaining() { return ticksRemaining; }
    public void setTicksRemaining(int ticksRemaining) { this.ticksRemaining = ticksRemaining; }

    // satisfaction
    public float getSatisfaction() { return satisfaction; }
    public void setSatisfaction(float satisfaction) { this.satisfaction = satisfaction; }

    // isVip
    public boolean isVip() { return isVip; }

    // isHungry
    public boolean isHungry() { return isHungry; }
    public void setHungry(boolean hungry) { this.isHungry = hungry; }

    // hunger (continuous 0..1)
    public float getHunger() { return hunger; }
    public void setHunger(float hunger) { this.hunger = hunger; }

    // hasComplained
    public boolean hasComplained() { return hasComplained; }
    public void setHasComplained(boolean hasComplained) { this.hasComplained = hasComplained; }

    // roomId
    public int getRoomId() { return roomId; }
    public void setRoomId(int roomId) { this.roomId = roomId; }

    // dailyBudget
    public float getDailyBudget() { return dailyBudget; }

    // convenience
    public boolean isCheckedIn() { return roomId != -1; }

}