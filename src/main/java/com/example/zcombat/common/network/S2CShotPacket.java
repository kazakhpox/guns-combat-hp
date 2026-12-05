package com.example.zcombat.common.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Tells observers that a player fired: tracers, muzzle flash and third-person recoil. */
public record S2CShotPacket(int shooterId, Vec3 muzzle, List<Vec3> ends) {
    public static void encode(S2CShotPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.shooterId);
        writeVec(buf, p.muzzle);
        buf.writeVarInt(p.ends.size());
        p.ends.forEach(v -> writeVec(buf, v));
    }

    public static S2CShotPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        Vec3 muzzle = readVec(buf);
        int n = Math.min(32, buf.readVarInt());
        List<Vec3> ends = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            ends.add(readVec(buf));
        }
        return new S2CShotPacket(id, muzzle, ends);
    }

    public static void handle(S2CShotPacket p, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.example.zcombat.client.ClientPacketHandler.onShot(p));
    }

    private static void writeVec(FriendlyByteBuf buf, Vec3 v) {
        buf.writeFloat((float) v.x);
        buf.writeFloat((float) v.y);
        buf.writeFloat((float) v.z);
    }

    private static Vec3 readVec(FriendlyByteBuf buf) {
        return new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
    }
}
