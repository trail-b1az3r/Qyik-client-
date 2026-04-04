package com.qyik.hacks.mixin;

import com.qyik.hacks.QyikHacks;
import com.qyik.hacks.modules.render.XRayHack;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Mixin for Block to support XRay rendering.
 * When XRay is active, non-selected blocks report full transparency
 * so they are not rendered, revealing ores behind them.
 */
@Mixin(Block.class)
public class BlockRenderMixin {

    @Inject(method = "shouldDrawSide", at = @At("HEAD"), cancellable = true, require = 0)
    private static void onShouldDrawSide(BlockState state, BlockView world, BlockPos pos,
                                          Direction side, BlockPos otherPos,
                                          CallbackInfoReturnable<Boolean> cir) {
        if (QyikHacks.getInstance() != null && QyikHacks.getInstance().isTermsAccepted()) {
            XRayHack xray = QyikHacks.getInstance().getModuleManager().getModule(XRayHack.class);
            if (xray != null && xray.isEnabled()) {
                Block block = state.getBlock();
                if (xray.isBlockVisible(block)) {
                    // Always draw sides of visible (ore) blocks
                    cir.setReturnValue(true);
                } else {
                    // Never draw sides of hidden blocks
                    cir.setReturnValue(false);
                }
            }
        }
    }
}
