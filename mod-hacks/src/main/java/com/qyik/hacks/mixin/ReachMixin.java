package com.qyik.hacks.mixin;

import com.qyik.hacks.QyikHacks;
import com.qyik.hacks.modules.combat.ReachHack;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Mixin to modify the player's block and entity reach distance.
 * In 1.21.1, reach is on PlayerEntity via getBlockInteractionRange() and getEntityInteractionRange().
 * When the ReachHack module is enabled, extends the reach to the configured value.
 */
@Mixin(PlayerEntity.class)
public class ReachMixin {

    @Inject(method = "getBlockInteractionRange", at = @At("RETURN"), cancellable = true, require = 0)
    private void onGetBlockInteractionRange(CallbackInfoReturnable<Double> cir) {
        if (QyikHacks.getInstance() != null && QyikHacks.getInstance().isTermsAccepted()) {
            ReachHack reach = QyikHacks.getInstance().getModuleManager().getModule(ReachHack.class);
            if (reach != null && reach.isEnabled()) {
                cir.setReturnValue(reach.getReachDistance());
            }
        }
    }

    @Inject(method = "getEntityInteractionRange", at = @At("RETURN"), cancellable = true, require = 0)
    private void onGetEntityInteractionRange(CallbackInfoReturnable<Double> cir) {
        if (QyikHacks.getInstance() != null && QyikHacks.getInstance().isTermsAccepted()) {
            ReachHack reach = QyikHacks.getInstance().getModuleManager().getModule(ReachHack.class);
            if (reach != null && reach.isEnabled()) {
                cir.setReturnValue(reach.getReachDistance());
            }
        }
    }
}
