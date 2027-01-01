package tabstats.event;

import net.minecraft.network.Packet;

/** Received ones come on a thread of the network; sent ones on whichever thread sends them. */
public abstract class PacketEvent extends CancellableEvent {
    private final Packet<?> packet;

    PacketEvent(Packet<?> packet) {
        this.packet = packet;
    }

    public Packet<?> getPacket() {
        return this.packet;
    }

    public static final class Send extends PacketEvent {
        public Send(Packet<?> packet) {
            super(packet);
        }
    }

    public static final class Receive extends PacketEvent {
        public Receive(Packet<?> packet) {
            super(packet);
        }
    }
}
