package com.example.zcombat.common.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Confirms a hit to the attacker (hit marker, headshot ding, kill confirm). */
public record S2CHitFeedbackPacket(byte type) {
    public static final byte HIT = 0;
    public static final byte HEADSHOT = 1;
    public static final byte KILL = 2;

    public static void encode(S2CHitFeedbackPacket p, FriendlyByteBuf buf) {
        buf.writeByte(p.type);
    }

    public static S2CHitFeedbackPacket decode(FriendlyByteBuf buf) {
        return new S2CHitFeedbackPacket(buf.readByte());
    }

    public static void handle(S2CHitFeedbackPacket p, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.example.zcombat.client.ClientPacketHandler.onHitFeedback(p));
    }
}
