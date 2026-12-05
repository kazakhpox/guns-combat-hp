package com.example.zcombat.common.network;

import com.example.zcombat.ZCombatMod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class ModNetwork {
    private static final String PROTOCOL = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(ZCombatMod.id("main"),
            () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    private ModNetwork() {
    }

    public static void register() {
        int id = 0;
        CHANNEL.messageBuilder(C2SWeaponActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SWeaponActionPacket::encode).decoder(C2SWeaponActionPacket::decode)
                .consumerMainThread(C2SWeaponActionPacket::handle).add();
        CHANNEL.messageBuilder(S2CShotPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CShotPacket::encode).decoder(S2CShotPacket::decode)
                .consumerMainThread(S2CShotPacket::handle).add();
        CHANNEL.messageBuilder(S2CHitFeedbackPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CHitFeedbackPacket::encode).decoder(S2CHitFeedbackPacket::decode)
                .consumerMainThread(S2CHitFeedbackPacket::handle).add();
        CHANNEL.messageBuilder(S2CSyncWeaponStatsPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CSyncWeaponStatsPacket::encode).decoder(S2CSyncWeaponStatsPacket::decode)
                .consumerMainThread(S2CSyncWeaponStatsPacket::handle).add();
    }
}
