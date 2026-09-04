package com.example.hotelsimulation.event.restaurantrelated;

/**
 * Posted (once per over-capacity spell) when the hotel's restaurants are full
 * and hungry guests couldn't be seated this tick. GuestNeedsService builds the
 * message and latches it so it doesn't spam every tick; GameManager shows it to
 * nudge the player to build more dining space.
 */
public class RestaurantFullEvent {

    public final int unserved;
    public final String message;

    public RestaurantFullEvent(int unserved, String message) {
        this.unserved = unserved;
        this.message = message;
    }
}
