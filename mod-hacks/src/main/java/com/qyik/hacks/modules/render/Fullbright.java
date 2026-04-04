package com.qyik.hacks.modules.render;

import com.qyik.hacks.event.EventHandler;
import com.qyik.hacks.event.events.TickEvent;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.util.PlayerUtil;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import org.lwjgl.glfw.GLFW;

/**
 * Maximum gamma/brightness allowing the player to see in complete darkness.
 * Applies a night vision effect that is client-side only.
 */
public class Fullbright extends HackModule {

    private double previousGamma = 1.0;

    public Fullbright() {
        super("Fullbright", "See in complete darkness", Category.RENDER, GLFW.GLFW_KEY_F);
    }

    @Override
    public void onEnable() {
        super.onEnable();
        // Save current gamma
        previousGamma = mc.options.getGamma().getValue();
        // Set gamma to maximum (16.0 is effectively fullbright)
        mc.options.getGamma().setValue(16.0);
    }

    @Override
    public void onDisable() {
        super.onDisable();
        // Restore gamma
        mc.options.getGamma().setValue(previousGamma);
        // Remove the night vision effect if we added one
        if (mc.player != null) {
            mc.player.removeStatusEffect(StatusEffects.NIGHT_VISION);
        }
    }

    @Override
    @EventHandler
    public void onTick(TickEvent event) {
        if (!PlayerUtil.isInGame()) return;

        // Maintain high gamma in case something else resets it
        mc.options.getGamma().setValue(16.0);

        // Also apply night vision as a backup for areas where gamma alone isn't sufficient
        if (!mc.player.hasStatusEffect(StatusEffects.NIGHT_VISION)) {
            mc.player.addStatusEffect(new StatusEffectInstance(
                    StatusEffects.NIGHT_VISION, 400, 0, false, false, false
            ));
        }
    }

    @Override
    public String getHudInfo() {
        return "";
    }
}
