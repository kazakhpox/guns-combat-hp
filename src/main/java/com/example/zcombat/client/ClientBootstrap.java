package com.example.zcombat.client;

import com.example.zcombat.ZCombatMod;
import com.example.zcombat.client.hud.CombatHud;
import com.example.zcombat.client.input.ModKeys;
import com.example.zcombat.client.model.ClientAssets;
import com.example.zcombat.client.render.ModArmPoses;
import com.example.zcombat.client.render.WeaponClientExtensions;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Client entry point, called from the mod constructor only on the physical client. */
public final class ClientBootstrap {
    private ClientBootstrap() {
    }

    public static void init(IEventBus modBus) {
        ZCombatMod.setClientItemExtensions(() -> WeaponClientExtensions.INSTANCE);
        modBus.addListener(ClientBootstrap::onClientSetup);
        modBus.addListener(ClientBootstrap::onRegisterKeys);
        modBus.addListener(ClientBootstrap::onRegisterOverlays);
        modBus.addListener(ClientBootstrap::onRegisterReloadListeners);
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(ModArmPoses::init);
    }

    private static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(ModKeys.RELOAD);
        event.register(ModKeys.SHOVE);
        event.register(ModKeys.INSPECT);
        event.register(ModKeys.SHOULDER);
    }

    private static void onRegisterOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("combat_hud", CombatHud.INSTANCE);
    }

    private static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(ClientAssets.INSTANCE);
    }
}
