package com.example.hotelsimulation.event.system;

/**
 * Posted by GameManager once per game tick. Subscribers (guest needs, wages,
 * maintenance, etc.) listen for this and advance their own state.
 *
 * The {@code tickNumber} starts at 1 and increments every tick. Subscribers
 * that only want to act every N ticks can do {@code if (event.tickNumber % N == 0)}.
 */
public class TickEvent {

    public final long tickNumber;

    public TickEvent(long tickNumber) {
        this.tickNumber = tickNumber;
    }
}
