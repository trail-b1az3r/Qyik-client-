package com.qyik.hacks.modules.combat;

import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.modules.Setting;
import org.lwjgl.glfw.GLFW;

/**
 * Extends the player's attack and interact reach distance.
 * The actual reach modification is done via mixin (ReachMixin).
 * This module just holds the configuration and enabled state.
 */
public class ReachHack extends HackModule {

    private final Setting<Double> reachDistance = numberSetting("Reach", "Attack/interact reach in blocks", 4.5, 3.0, 6.0);

    public ReachHack() {
        super("Reach", "Extended attack/interact reach", Category.COMBAT, GLFW.GLFW_KEY_R);
    }

    /**
     * Get the configured reach distance. Called by ReachMixin.
     */
    public double getReachDistance() {
        return reachDistance.getValue();
    }

    @Override
    public String getHudInfo() {
        return String.format("[%.1f]", reachDistance.getValue());
    }
}
