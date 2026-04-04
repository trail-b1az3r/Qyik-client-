package com.qyik.hacks.mixin;

import com.qyik.hacks.QyikHacks;
import com.qyik.hacks.modules.render.XRayHack;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Mixin for GameRenderer to support XRay and other render modifications.
 * Modifies block culling behavior when XRay is active.
 */
@Mixin(GameRenderer.class)
public class GameRendererMixin {

    // XRay support is primarily handled through the block rendering mixin
    // and the chunk rebuild triggered by XRayHack.onEnable/onDisable.
    // This mixin provides additional render pipeline hooks if needed.
}
