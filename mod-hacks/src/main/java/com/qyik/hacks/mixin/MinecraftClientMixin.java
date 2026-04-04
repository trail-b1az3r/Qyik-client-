package com.qyik.hacks.mixin;

import com.qyik.hacks.QyikHacks;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin for MinecraftClient to handle save-on-shutdown.
 * Ensures all module states and settings are persisted when the game closes.
 */
@Mixin(MinecraftClient.class)
public class MinecraftClientMixin {

    @Inject(method = "stop", at = @At("HEAD"))
    private void onStop(CallbackInfo ci) {
        if (QyikHacks.getInstance() != null) {
            QyikHacks.getInstance().saveAll();
        }
    }
}
