package com.example.zcombat.common.network;

import com.example.zcombat.common.config.WeaponStatsManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Sends the server's weapon JSON definitions so client prediction uses the same numbers. */
public record S2CSyncWeaponStatsPacket(Map<ResourceLocation, String> definitions) {
    public static void encode(S2CSyncWeaponStatsPacket p, FriendlyByteBuf buf) {
        buf.writeMap(p.definitions, FriendlyByteBuf::writeResourceLocation, (b, s) -> b.writeUtf(s, 1 << 16));
    }

    public static S2CSyncWeaponStatsPacket decode(FriendlyByteBuf buf) {
        return new S2CSyncWeaponStatsPacket(buf.readMap(HashMap::new, FriendlyByteBuf::readResourceLocation, b -> b.readUtf(1 << 16)));
    }

    public static void handle(S2CSyncWeaponStatsPacket p, Supplier<NetworkEvent.Context> ctx) {
        WeaponStatsManager.acceptClient(p.definitions);
    }
}
