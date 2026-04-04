package com.qyik.hacks.event;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a method as an event handler for the QyikHacks event system.
 * Methods annotated with this must accept exactly one parameter: the event type.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface EventHandler {

    /**
     * Priority of this handler. Lower values run first.
     * Default priority is NORMAL (50).
     */
    int priority() default 50;

    /** Predefined priority constants. */
    int HIGHEST = 0;
    int HIGH = 25;
    int NORMAL = 50;
    int LOW = 75;
    int LOWEST = 100;
}
