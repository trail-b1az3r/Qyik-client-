package com.qyik.hacks.mixin;

import com.qyik.hacks.QyikHacks;
import com.qyik.hacks.event.events.KeyEvent;
import net.minecraft.client.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin to intercept raw keyboard events and post them to QyikHacks EventBus.
 * This allows module keybinds to work independently of Fabric's keybinding system.
 */
@Mixin(Keyboard.class)
public class KeyboardMixin {

    @Inject(method = "onKey", at = @At("HEAD"))
    private void onKeyPress(long window, int key, int scancode, int action, int modifiers, CallbackInfo ci) {
        if (QyikHacks.getInstance() != null && QyikHacks.getInstance().getEventBus() != null) {
            QyikHacks.getInstance().getEventBus().post(new KeyEvent(key, scancode, action, modifiers));
        }
    }
}
