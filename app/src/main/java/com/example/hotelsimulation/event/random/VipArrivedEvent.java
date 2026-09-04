package com.example.hotelsimulation.event.random;

/**
 * A big-spender VIP shows up at the door with the given daily budget.
 * GameManager tries to seat them in a vacant bedroom they can afford; whether
 * that succeeds decides the message the player sees, so the message is built
 * there rather than here.
 */
public class VipArrivedEvent {

    public final float budget;

    public VipArrivedEvent(float budget) {
        this.budget = budget;
    }
}
