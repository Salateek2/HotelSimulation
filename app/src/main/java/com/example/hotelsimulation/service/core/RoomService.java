package com.example.hotelsimulation.service.core;



import com.example.hotelsimulation.event.roomrelated.RoomBuiltEvent;
import com.example.hotelsimulation.event.roomrelated.RoomUpgradedEvent;
import com.example.hotelsimulation.model.Finance;
import com.example.hotelsimulation.model.Grid;
import com.example.hotelsimulation.model.enums.RoomStatus;
import com.example.hotelsimulation.model.room.Bedroom;
import com.example.hotelsimulation.model.room.Room;
import com.example.hotelsimulation.service.economy.FinanceService;
import org.greenrobot.eventbus.EventBus;

public class RoomService {

    private final Grid grid;
    private final FinanceService financeService;
    private int nextRoomId = 1;

    public RoomService(Grid grid, FinanceService financeService) {
        this.grid = grid;
        this.financeService = financeService;
    }

    public boolean buildBedroom(int floor, int startX, int width, int pricePerNight, int buildCost) {

        // 1. Create the room
        Bedroom bedroom = new Bedroom(nextRoomId, floor, startX, width, pricePerNight, buildCost);

        // 2. Can we afford it?
        if (!financeService.processExpense(bedroom.getBuildCost(), "Build bedroom")) {
            return false;
        }

        // 3. Can we place it on the grid?
        if (!grid.canPlace(bedroom, floor, startX)) {
            return false;
        }

        // 4. Place it
        grid.place(bedroom, floor, startX);
        nextRoomId++;

        // 5. Announce it
        EventBus.getDefault().post(new RoomBuiltEvent(bedroom));

        return true;
    }

    public boolean upgradeBedroom(Bedroom bedroom, int newPrice) {

        // 1. Safety check
        if (bedroom == null) return false;
        if (bedroom.getStatus() != RoomStatus.VACANT) return false;

        // 2. Upgrade cost = difference in price * 10
        float upgradeCost = (newPrice - bedroom.getPricePerNight()) * 10f;
        if (!financeService.processExpense(upgradeCost, "Upgrade bedroom")) {
            return false;
        }

        // 3. Apply upgrade
        int oldPrice = bedroom.getPricePerNight();
        bedroom.setPricePerNight(newPrice);

        // 4. Announce it
        EventBus.getDefault().post(new RoomUpgradedEvent(bedroom, oldPrice, newPrice));

        return true;
    }
}
