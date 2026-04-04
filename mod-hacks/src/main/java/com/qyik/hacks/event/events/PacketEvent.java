package com.qyik.hacks.event.events;

import com.qyik.hacks.event.EventBus;
import net.minecraft.network.packet.Packet;

/**
 * Fired when a packet is sent or received. Can be cancelled to suppress the packet.
 */
public class PacketEvent implements EventBus.Cancellable {

    private final Packet<?> packet;
    private final Direction direction;
    private boolean cancelled;

    public PacketEvent(Packet<?> packet, Direction direction) {
        this.packet = packet;
        this.direction = direction;
        this.cancelled = false;
    }

    public Packet<?> getPacket() {
        return packet;
    }

    public Direction getDirection() {
        return direction;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

    public enum Direction {
        SEND,
        RECEIVE
    }
}
