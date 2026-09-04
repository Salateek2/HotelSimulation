package com.example.hotelsimulation.event.restaurantrelated;

import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.room.Bedroom;

/**
 * Posted when a hungry guest eats a meal at the hotel restaurant (the moment
 * GuestNeedsService feeds them). RestaurantService turns this into revenue;
 * the price lives there, not here. {@code room} is the guest's bedroom, used
 * to anchor the "+$X" floater.
 */
public class MealOrderedEvent {

    public final Guest guest;
    public final Bedroom room;

    public MealOrderedEvent(Guest guest, Bedroom room) {
        this.guest = guest;
        this.room = room;
    }
}
