package com.qyik.hacks.modules.render;

import com.qyik.hacks.event.EventHandler;
import com.qyik.hacks.event.events.TickEvent;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.util.PlayerUtil;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Field;

/**
 * Maximum gamma/brightness allowing the player to see in complete darkness.
 * In 1.21.1, SimpleOption<Double> clamps gamma to [0,1], so we bypass it
 * via reflection to force a higher value and also apply night vision as a backup.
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
        // Bypass the SimpleOption clamp by setting the internal value directly
        setGammaBypass(16.0);
    }

    @Override
    public void onDisable() {
        super.onDisable();
        // Restore gamma via bypass in case clamped value doesn't match
        setGammaBypass(previousGamma);
        // Remove the night vision effect if we added one
        if (mc.player != null) {
            mc.player.removeStatusEffect(StatusEffects.NIGHT_VISION);
        }
    }

    @Override
    @EventHandler
    public void onTick(TickEvent event) {
        if (!PlayerUtil.isInGame()) return;

        // Maintain high gamma via bypass
        setGammaBypass(16.0);

        // Also apply night vision as a backup for areas where gamma alone isn't sufficient
        if (!mc.player.hasStatusEffect(StatusEffects.NIGHT_VISION)) {
            mc.player.addStatusEffect(new StatusEffectInstance(
                    StatusEffects.NIGHT_VISION, 400, 0, false, false, false
            ));
        }
    }

    /**
     * Bypass the SimpleOption<Double> validator/clamp by setting the internal 'value' field
     * directly via reflection. Falls back to normal setValue if reflection fails.
     */
    private void setGammaBypass(double value) {
        try {
            var gammaOption = mc.options.getGamma();
            // SimpleOption stores its value in a field named "value"
            Field valueField = gammaOption.getClass().getDeclaredField("value");
            valueField.setAccessible(true);
            valueField.set(gammaOption, value);
        } catch (Exception e) {
            // Fallback: try normal set (will clamp to [0,1])
            try {
                mc.options.getGamma().setValue(Math.min(1.0, value));
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public String getHudInfo() {
        return "";
    }
}
