package com.qyik.hacks.event.events;

/**
 * Fired once per client tick (approximately 20 times per second).
 */
public class TickEvent {

    /** The current tick count since the client started. */
    private final long tickCount;

    public TickEvent(long tickCount) {
        this.tickCount = tickCount;
    }

    public long getTickCount() {
        return tickCount;
    }
}
