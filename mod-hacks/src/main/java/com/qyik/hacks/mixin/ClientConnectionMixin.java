package com.qyik.hacks.mixin;

import com.qyik.hacks.QyikHacks;
import com.qyik.hacks.event.events.PacketEvent;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.listener.PacketListener;
import net.minecraft.network.packet.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin to intercept outgoing and incoming packets.
 * Posts PacketEvent to the QyikHacks EventBus, allowing modules to observe or cancel packets.
 */
@Mixin(ClientConnection.class)
public class ClientConnectionMixin {

    @Inject(method = "send(Lnet/minecraft/network/packet/Packet;)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void onSendPacket(Packet<?> packet, CallbackInfo ci) {
        if (QyikHacks.getInstance() != null && QyikHacks.getInstance().getEventBus() != null) {
            PacketEvent event = new PacketEvent(packet, PacketEvent.Direction.SEND);
            QyikHacks.getInstance().getEventBus().post(event);
            if (event.isCancelled()) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "handlePacket", at = @At("HEAD"), cancellable = true, require = 0)
    private static <T extends PacketListener> void onReceivePacket(Packet<T> packet, PacketListener listener, CallbackInfo ci) {
        if (QyikHacks.getInstance() != null && QyikHacks.getInstance().getEventBus() != null) {
            PacketEvent event = new PacketEvent(packet, PacketEvent.Direction.RECEIVE);
            QyikHacks.getInstance().getEventBus().post(event);
            if (event.isCancelled()) {
                ci.cancel();
            }
        }
    }
}
