package com.example.hotelsimulation.event.staffrelated;

import com.example.hotelsimulation.model.enums.StaffRole;

/**
 * Posted whenever a new staff member is hired. The {@code floor} field is
 * meaningful for floor-bound roles like CLEANER (since cleaners can't move
 * between floors); other roles can ignore it.
 */
public class StaffHiredEvent {

    public final StaffRole role;
    public final int floor;
    public final int totalOnFloor;

    public StaffHiredEvent(StaffRole role, int floor, int totalOnFloor) {
        this.role = role;
        this.floor = floor;
        this.totalOnFloor = totalOnFloor;
    }
}
