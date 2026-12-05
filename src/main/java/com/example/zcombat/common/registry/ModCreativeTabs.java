package com.example.zcombat.common.registry;

import com.example.zcombat.ZCombatMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ZCombatMod.MOD_ID);

    public static final RegistryObject<CreativeModeTab> MAIN = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.zcombat"))
            .icon(() -> new ItemStack(ModItems.AK47.get()))
            .displayItems((params, out) -> {
                ModItems.WEAPONS.forEach(w -> out.accept(w.get()));
                ModItems.AMMO.forEach(a -> out.accept(a.get()));
            })
            .build());

    private ModCreativeTabs() {
    }
}
