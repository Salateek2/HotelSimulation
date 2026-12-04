package com.example.hotelsimulation;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;

import java.util.ArrayList;
import java.util.List;

/**
 * Test helper: records every event posted on the default EventBus while it is
 * registered. Call {@link #stop()} in the test's teardown.
 */
public class EventRecorder {

    private final List<Object> events = new ArrayList<>();

    public static EventRecorder start() {
        EventRecorder r = new EventRecorder();
        EventBus.getDefault().register(r);
        return r;
    }

    @Subscribe
    public void onAny(Object event) {
        events.add(event);
    }

    public <T> List<T> of(Class<T> type) {
        List<T> out = new ArrayList<>();
        for (Object e : events) if (type.isInstance(e)) out.add(type.cast(e));
        return out;
    }

    public void clear() { events.clear(); }

    public void stop() {
        if (EventBus.getDefault().isRegistered(this)) EventBus.getDefault().unregister(this);
    }
}
