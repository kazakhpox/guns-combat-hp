package com.example.zcombat.common.event;

import com.example.zcombat.ZCombatMod;
import com.example.zcombat.common.combat.ServerCombatState;
import com.example.zcombat.common.config.WeaponStatsManager;
import com.example.zcombat.common.network.ModNetwork;
import com.example.zcombat.common.network.S2CSyncWeaponStatsPacket;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;

@Mod.EventBusSubscriber(modid = ZCombatMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CommonEvents {
    private CommonEvents() {
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new WeaponStatsManager());
    }

    /** Fired on join (single player) and after /reload (all players). */
    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        S2CSyncWeaponStatsPacket packet = new S2CSyncWeaponStatsPacket(new HashMap<>(WeaponStatsManager.serverRaw()));
        if (event.getPlayer() != null) {
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(event::getPlayer), packet);
        } else {
            ModNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), packet);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        ServerCombatState.remove(event.getEntity().getUUID());
    }
}
