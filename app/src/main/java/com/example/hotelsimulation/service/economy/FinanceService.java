package com.example.hotelsimulation.service.economy;


import com.example.hotelsimulation.event.GuestCheckedOutEvent;
import com.example.hotelsimulation.event.financerelated.ExpenseIncurredEvent;
import com.example.hotelsimulation.event.financerelated.PaymentReceivedEvent;
import com.example.hotelsimulation.model.Finance;
import com.example.hotelsimulation.model.Guest;
import com.example.hotelsimulation.model.room.Bedroom;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;

public class FinanceService {

    private final Finance finance;

    public FinanceService(Finance finance) {
        this.finance = finance;
        EventBus.getDefault().register(this);
    }

    // automatically called when guest checks out
    @Subscribe
    public void onGuestCheckedOut(GuestCheckedOutEvent event) {
        Guest guest = event.guest;
        Bedroom room = event.room;

        float amount = room.getPricePerNight() * guest.getStayDuration();
        finance.addRevenue(amount);

        EventBus.getDefault().post(new PaymentReceivedEvent(guest, amount, room));
    }

    // called manually when expense occurs (staff wages, building, etc.)
    public boolean processExpense(float amount, String reason) {
        if (!finance.canAfford(amount)) return false;

        finance.addExpense(amount);
        EventBus.getDefault().post(new ExpenseIncurredEvent(amount, reason));

        return true;
    }

    public float getBalance() { return finance.getBalance(); }
}
