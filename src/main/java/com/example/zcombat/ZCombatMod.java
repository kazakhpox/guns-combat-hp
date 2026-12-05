package com.example.zcombat;

import com.example.zcombat.common.config.ZCombatClientConfig;
import com.example.zcombat.common.network.ModNetwork;
import com.example.zcombat.common.registry.ModCreativeTabs;
import com.example.zcombat.common.registry.ModItems;
import com.example.zcombat.common.registry.ModSounds;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

import java.util.function.Supplier;

/**
 * Z-Combat: tactical first-person combat (guns + melee) with a dynamic camera.
 * Zero external dependencies: everything is built on vanilla Minecraft + Forge API.
 */
@Mod(ZCombatMod.MOD_ID)
public final class ZCombatMod {
    public static final String MOD_ID = "zcombat";
    public static final Logger LOGGER = LogUtils.getLogger();

    /**
     * Supplies the client item extensions (custom renderer, arm poses) to weapon items.
     * Set by the client bootstrap before item registration; stays a no-op on a dedicated server,
     * so common code never touches client classes.
     */
    private static Supplier<IClientItemExtensions> clientItemExtensions = () -> IClientItemExtensions.DEFAULT;

    public ZCombatMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModItems.ITEMS.register(modBus);
        ModSounds.SOUNDS.register(modBus);
        ModCreativeTabs.TABS.register(modBus);
        modBus.addListener(this::commonSetup);

        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, ZCombatClientConfig.SPEC);

        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.example.zcombat.client.ClientBootstrap.init(modBus));
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(ModNetwork::register);
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MOD_ID, path);
    }

    public static IClientItemExtensions clientItemExtensions() {
        return clientItemExtensions.get();
    }

    public static void setClientItemExtensions(Supplier<IClientItemExtensions> supplier) {
        clientItemExtensions = supplier;
    }
}
