package com.example.hotelsimulation;

import com.example.hotelsimulation.model.enums.RoomType;

/**
 * A single entry in the "what can I build here?" menu.
 * Pure data — no behavior. GameManager owns the catalog;
 * the UI uses it to populate the build dialog.
 */
public class BuildOption {

    public final String name;
    public final RoomType type;
    public final int width;
    public final int buildCost;
    /** Base nightly rate before demand pricing. Bedrooms only; 0 for other rooms. */
    public final int nightlyBase;

    public BuildOption(String name, RoomType type, int width, int buildCost, int nightlyBase) {
        this.name = name;
        this.type = type;
        this.width = width;
        this.buildCost = buildCost;
        this.nightlyBase = nightlyBase;
    }
}
