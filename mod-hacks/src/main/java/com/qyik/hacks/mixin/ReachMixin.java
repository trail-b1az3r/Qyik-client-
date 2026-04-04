package com.qyik.hacks.mixin;

import com.qyik.hacks.QyikHacks;
import com.qyik.hacks.modules.combat.ReachHack;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Mixin to modify the player's block and entity reach distance.
 * When the ReachHack module is enabled, extends the reach to the configured value.
 */
@Mixin(ClientPlayerInteractionManager.class)
public class ReachMixin {

    @Inject(method = "getReachDistance", at = @At("RETURN"), cancellable = true)
    private void onGetReachDistance(CallbackInfoReturnable<Float> cir) {
        if (QyikHacks.getInstance() != null && QyikHacks.getInstance().isTermsAccepted()) {
            ReachHack reach = QyikHacks.getInstance().getModuleManager().getModule(ReachHack.class);
            if (reach != null && reach.isEnabled()) {
                cir.setReturnValue((float) reach.getReachDistance());
            }
        }
    }

    @Inject(method = "hasExtendedReach", at = @At("RETURN"), cancellable = true)
    private void onHasExtendedReach(CallbackInfoReturnable<Boolean> cir) {
        if (QyikHacks.getInstance() != null && QyikHacks.getInstance().isTermsAccepted()) {
            ReachHack reach = QyikHacks.getInstance().getModuleManager().getModule(ReachHack.class);
            if (reach != null && reach.isEnabled()) {
                cir.setReturnValue(true);
            }
        }
    }
}
