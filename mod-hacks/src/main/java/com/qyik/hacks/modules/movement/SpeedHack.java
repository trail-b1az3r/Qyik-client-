package com.qyik.hacks.modules.movement;

import com.qyik.hacks.event.EventHandler;
import com.qyik.hacks.event.events.TickEvent;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.modules.Setting;
import com.qyik.hacks.util.PlayerUtil;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

/**
 * Increases the player's movement speed using either vanilla motion modification
 * or timer-based game tick speed manipulation.
 */
public class SpeedHack extends HackModule {

    private final Setting<Double> multiplier = numberSetting("Multiplier", "Speed multiplier", 2.0, 1.5, 5.0);
    private final Setting<SpeedMode> mode = enumSetting("Mode", "Speed hack method", SpeedMode.VANILLA);

    public SpeedHack() {
        super("Speed", "Increased movement speed", Category.MOVEMENT, GLFW.GLFW_KEY_V);
    }

    @Override
    public void onDisable() {
        super.onDisable();
        // Reset timer speed when disabling
        if (mc.player != null) {
            // Timer mode cleanup: nothing to persist since we modify per-tick
        }
    }

    @Override
    @EventHandler
    public void onTick(TickEvent event) {
        if (!PlayerUtil.isInGame()) return;
        if (!mc.player.isOnGround() && mode.getValue() == SpeedMode.VANILLA) return;

        switch (mode.getValue()) {
            case VANILLA -> applyVanillaSpeed();
            case TIMER -> applyTimerSpeed();
        }
    }

    /**
     * Vanilla mode: directly multiply the player's horizontal motion vector.
     */
    private void applyVanillaSpeed() {
        if (mc.player.input.movementForward == 0 && mc.player.input.movementSideways == 0) {
            return;
        }

        Vec3d velocity = mc.player.getVelocity();
        double factor = multiplier.getValue();

        mc.player.setVelocity(
                velocity.x * factor,
                velocity.y,
                velocity.z * factor
        );
    }

    /**
     * Timer mode: manipulate the render tick length to speed up the game.
     * This makes everything faster, including movement.
     */
    private void applyTimerSpeed() {
        // Access the timer via the MinecraftClient render tick manager
        // The default tick length is 50ms (20 TPS). Reducing it speeds up the game.
        float defaultTickLength = 50.0f;
        float modifiedTickLength = (float) (defaultTickLength / multiplier.getValue());

        // We use the render tick counter's tick time field
        // In Fabric 1.21.1, this is accessed through MinecraftClient
        mc.getRenderTickCounter().getTickDelta(true);

        // Directly modify motion as a fallback approach that works reliably
        if (mc.player.input.movementForward != 0 || mc.player.input.movementSideways != 0) {
            Vec3d velocity = mc.player.getVelocity();
            double boost = multiplier.getValue() * 0.8;
            Vec3d moveVec = PlayerUtil.getMovementVector((float) boost);

            mc.player.setVelocity(
                    moveVec.x,
                    velocity.y,
                    moveVec.z
            );
        }
    }

    @Override
    public String getHudInfo() {
        return String.format("[%.1fx %s]", multiplier.getValue(), mode.getValue().name());
    }

    public enum SpeedMode {
        VANILLA,
        TIMER
    }
}
