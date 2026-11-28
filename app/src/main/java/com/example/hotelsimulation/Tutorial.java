package com.example.hotelsimulation;

/**
 * The new-player guide: a short chain of goals, narrated by Rosa the
 * receptionist, that walks the player through the core loop
 * (build a room -> staff it -> host guests -> feed them -> get paid -> grow).
 *
 * Pure state. GameManager decides when a goal is met (see
 * GameManager#checkTutorial) and the UI shows {@link #current()}.
 */
public class Tutorial {

    /** Where the UI should point the player for a goal. */
    public enum Pointer { NONE, EMPTY_CELL_NEXT_TO_LOBBY, STAFF_BUTTON, DINING_SPOT, ELEVATOR_SPOT }

    public enum Step {
        BUILD_BEDROOM(
                "Build a bedroom",
                "Guests need somewhere to sleep! Tap the glowing spot next to the "
                        + "lobby and pick a Bedroom. Bigger rooms cost more but earn more per night.",
                "Our first room! Now we need someone to clean it.",
                Pointer.EMPTY_CELL_NEXT_TO_LOBBY),
        HIRE_CLEANER(
                "Hire a cleaner",
                "When a guest checks out, their room is dirty and can't be rented again "
                        + "until it's cleaned. Guests also get grumpy in a messy hotel.\n\n"
                        + "Tap Staff (bottom-left) and press + next to Floor 0. "
                        + "Cleaners cost $" + (int) com.example.hotelsimulation.service.economy.WageService.DAILY_WAGE_PER_CLEANER
                        + " a day.",
                "Great, the cleaner starts right away.",
                Pointer.STAFF_BUTTON),
        FIRST_GUEST(
                "Wait for your first guest",
                "Guests walk in on their own and I check them into the best room they can "
                        + "afford. Time runs fast: 1 second is 1 hour, and stays last 1–3 nights.",
                "Our first guest! Welcome!",
                Pointer.NONE),
        BUILD_DINING(
                "Build a Bar or Restaurant",
                "Guests get hungry after about half a day. With nowhere to eat they get "
                        + "unhappy and may walk out without paying the rest of their stay.\n\n"
                        + "Build a Bar ($1200) or a Restaurant ($1500) on the ground floor. "
                        + "They also earn money from every meal and drink.",
                "Yum! Hungry guests will head there by themselves.",
                Pointer.DINING_SPOT),
        FIRST_PAYMENT(
                "Collect your first payment",
                "Guests pay for their whole stay when they check out — watch for the "
                        + "green +$ over their room. Meanwhile, more bedrooms mean more guests.",
                "Ka-ching! That's how the hotel makes money.",
                Pointer.NONE),
        BUILD_UP(
                "Build an elevator and go up",
                "The ground floor fills up fast. Elevators go in the rightmost column — "
                        + "build one on the ground floor, then one on Floor 1, and you can "
                        + "build rooms up there too.",
                "Look at us, a real hotel tower!",
                Pointer.ELEVATOR_SPOT),
        DONE(
                "Grow your hotel",
                "You know the basics! Keep rooms clean, keep guests fed, and keep "
                        + "building. Tap me any time for tips.",
                "",
                Pointer.NONE);

        public final String title;
        public final String explanation;
        /** Rosa's line when this goal is completed. */
        public final String praise;
        public final Pointer pointer;

        Step(String title, String explanation, String praise, Pointer pointer) {
            this.title = title;
            this.explanation = explanation;
            this.praise = praise;
            this.pointer = pointer;
        }
    }

    /** General rules, shown in the help panel. */
    public static final String HOW_TO_PLAY =
            "• Your goal: grow a busy, profitable hotel without going broke.\n\n"
            + "• Tap any empty spot (the faint +) to build there. Rooms must touch "
            + "something already built.\n\n"
            + "• Guests arrive on their own and pay when they check out.\n\n"
            + "• Dirty rooms (after checkout) can't be rented until a cleaner on that "
            + "floor cleans them. Hire cleaners with the Staff button.\n\n"
            + "• Hungry guests need a Bar or Restaurant, or they get unhappy and leave early.\n\n"
            + "• Upper floors need an elevator in the rightmost column first.\n\n"
            + "• Every day you pay cleaner wages and city tax. If money runs out the "
            + "bank lends to you — but if debt passes $3000, it's game over.\n\n"
            + "• Tap any room to see what's going on inside, or to sell it.\n\n"
            + "• Pinch to zoom, drag to look around.";

    private Step step = Step.BUILD_BEDROOM;

    public Step current() { return step; }

    public boolean isDone() { return step == Step.DONE; }

    /** Move to the next goal; returns the goal that was just completed. */
    Step advance() {
        Step finished = step;
        if (step != Step.DONE) step = Step.values()[step.ordinal() + 1];
        return finished;
    }

    void restore(int ordinal) {
        Step[] all = Step.values();
        step = (ordinal >= 0 && ordinal < all.length) ? all[ordinal] : Step.DONE;
    }

    void skipAll() { step = Step.DONE; }
}
