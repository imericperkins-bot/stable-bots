package com.stablebots.bot;

import com.stablebots.mixin.ClientConnectionAccessor;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.packet.Packet;
import net.minecraft.text.Text;

/** A network connection that goes nowhere, so a ServerPlayerEntity can exist without a real client. */
public class FakeConnection extends ClientConnection {
    public FakeConnection() {
        super(NetworkSide.SERVERBOUND);
        ((ClientConnectionAccessor) this).stablebots$setChannel(new EmbeddedChannel());
    }
    @Override public void send(Packet<?> packet) {}
    @Override public void send(Packet<?> packet, ChannelFutureListener listener) {}
    @Override public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) {}
    @Override public void tick() {}
    @Override public void disconnect(Text reason) {}
    @Override public void handleDisconnection() {}
}
