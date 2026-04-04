package com.qyik.hacks.event.events;

/**
 * Fired when a key is pressed, released, or repeated.
 */
public class KeyEvent {

    private final int key;
    private final int scancode;
    private final int action;
    private final int modifiers;

    /** GLFW action constants. */
    public static final int ACTION_RELEASE = 0;
    public static final int ACTION_PRESS = 1;
    public static final int ACTION_REPEAT = 2;

    public KeyEvent(int key, int scancode, int action, int modifiers) {
        this.key = key;
        this.scancode = scancode;
        this.action = action;
        this.modifiers = modifiers;
    }

    public int getKey() {
        return key;
    }

    public int getScancode() {
        return scancode;
    }

    public int getAction() {
        return action;
    }

    public int getModifiers() {
        return modifiers;
    }

    public boolean isPress() {
        return action == ACTION_PRESS;
    }

    public boolean isRelease() {
        return action == ACTION_RELEASE;
    }

    public boolean hasShift() {
        return (modifiers & 1) != 0;
    }

    public boolean hasControl() {
        return (modifiers & 2) != 0;
    }

    public boolean hasAlt() {
        return (modifiers & 4) != 0;
    }
}
