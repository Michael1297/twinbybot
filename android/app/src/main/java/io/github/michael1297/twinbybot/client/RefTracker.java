package io.github.michael1297.twinbybot.client;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The same screen is observed many times and the server answers with the same actions;
 * this remembers which (type, ref) pairs were already handled so each runs once.
 */
public final class RefTracker {

    private final Map<String, Boolean> seen;

    public RefTracker(int capacity) {
        this.seen = new LinkedHashMap<>(capacity, 0.75f, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                return size() > capacity;
            }
        };
    }

    /** True the first time this action is seen; actions without a ref always run. */
    public synchronized boolean firstTime(DeviceAction action) {
        if (action.ref == null) {
            return true;
        }
        return seen.put(action.type + ":" + action.ref, Boolean.TRUE) == null;
    }
}
