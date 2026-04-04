package com.qyik.hacks.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Simple annotation-based event bus for QyikHacks.
 * Supports priority ordering and thread-safe registration.
 */
public class EventBus {

    private static final Logger LOGGER = LoggerFactory.getLogger("QyikHacks/EventBus");

    /** Map from event class -> sorted list of handler entries. */
    private final Map<Class<?>, CopyOnWriteArrayList<HandlerEntry>> handlers = new ConcurrentHashMap<>();

    /** Set of registered listener objects for duplicate prevention. */
    private final Set<Object> registeredListeners = Collections.newSetFromMap(new ConcurrentHashMap<>());

    /**
     * Register all @EventHandler methods on the given listener object.
     */
    public void register(Object listener) {
        if (listener == null || registeredListeners.contains(listener)) {
            return;
        }
        registeredListeners.add(listener);

        for (Method method : listener.getClass().getDeclaredMethods()) {
            EventHandler annotation = method.getAnnotation(EventHandler.class);
            if (annotation == null) {
                continue;
            }

            if (method.getParameterCount() != 1) {
                LOGGER.warn("@EventHandler method {} must have exactly 1 parameter, skipping",
                        method.getName());
                continue;
            }

            Class<?> eventType = method.getParameterTypes()[0];
            method.setAccessible(true);

            HandlerEntry entry = new HandlerEntry(listener, method, annotation.priority());
            handlers.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>()).add(entry);

            // Re-sort by priority after adding
            CopyOnWriteArrayList<HandlerEntry> list = handlers.get(eventType);
            List<HandlerEntry> sorted = new ArrayList<>(list);
            sorted.sort(Comparator.comparingInt(e -> e.priority));
            list.clear();
            list.addAll(sorted);
        }
    }

    /**
     * Unregister all handlers belonging to the given listener.
     */
    public void unregister(Object listener) {
        if (listener == null || !registeredListeners.remove(listener)) {
            return;
        }

        for (CopyOnWriteArrayList<HandlerEntry> list : handlers.values()) {
            list.removeIf(entry -> entry.listener == listener);
        }
    }

    /**
     * Post an event to all registered handlers.
     *
     * @return the event (allows checking cancellation state)
     */
    public <T> T post(T event) {
        CopyOnWriteArrayList<HandlerEntry> list = handlers.get(event.getClass());
        if (list == null || list.isEmpty()) {
            return event;
        }

        for (HandlerEntry entry : list) {
            try {
                entry.method.invoke(entry.listener, event);
            } catch (Exception e) {
                LOGGER.error("Error dispatching event {} to {}.{}",
                        event.getClass().getSimpleName(),
                        entry.listener.getClass().getSimpleName(),
                        entry.method.getName(), e);
            }

            // If the event is cancellable and was cancelled, stop propagation
            if (event instanceof Cancellable && ((Cancellable) event).isCancelled()) {
                break;
            }
        }

        return event;
    }

    /**
     * Remove all handlers.
     */
    public void clear() {
        handlers.clear();
        registeredListeners.clear();
    }

    /**
     * Interface for events that can be cancelled.
     */
    public interface Cancellable {
        boolean isCancelled();
        void setCancelled(boolean cancelled);
    }

    /**
     * Internal record for a registered handler method.
     */
    private static class HandlerEntry {
        final Object listener;
        final Method method;
        final int priority;

        HandlerEntry(Object listener, Method method, int priority) {
            this.listener = listener;
            this.method = method;
            this.priority = priority;
        }
    }
}
