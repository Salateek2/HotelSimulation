package com.example.hotelsimulation.event.financerelated;

import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.room.Bedroom;

/**
 * Posted when revenue lands in the hotel's account because of a guest.
 *
 * {@code room} is the bedroom the payment was for — used by the UI to
 * anchor a floating "+$X" feedback animation. May be null if a future
 * payment source doesn't tie to a specific room.
 */
public class PaymentReceivedEvent {
    public final Guest guest;
    public final float amount;
    public final Bedroom room;

    public PaymentReceivedEvent(Guest guest, float amount, Bedroom room) {
        this.guest = guest;
        this.amount = amount;
        this.room = room;
    }
}
