package com.example.zcombat.common.registry;

import com.example.zcombat.ZCombatMod;
import com.example.zcombat.common.item.AmmoItem;
import com.example.zcombat.common.item.weapon.AutoGunItem;
import com.example.zcombat.common.item.weapon.ManualActionGunItem;
import com.example.zcombat.common.item.weapon.MeleeWeaponItem;
import com.example.zcombat.common.item.weapon.RevolverGunItem;
import com.example.zcombat.common.item.weapon.SemiAutoGunItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.List;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ZCombatMod.MOD_ID);
    public static final List<RegistryObject<? extends Item>> WEAPONS = new ArrayList<>();
    public static final List<RegistryObject<? extends Item>> AMMO = new ArrayList<>();

    // --- ammo ---
    public static final RegistryObject<Item> PISTOL_AMMO = ammo("pistol_ammo");
    public static final RegistryObject<Item> MAGNUM_AMMO = ammo("magnum_ammo");
    public static final RegistryObject<Item> RIFLE_AMMO = ammo("rifle_ammo");
    public static final RegistryObject<Item> SNIPER_AMMO = ammo("sniper_ammo");
    public static final RegistryObject<Item> SHOTGUN_SHELL = ammo("shotgun_shell");

    // --- melee ---
    public static final RegistryObject<Item> COMBAT_KNIFE = weapon("combat_knife", () -> new MeleeWeaponItem(gear().durability(600)));
    public static final RegistryObject<Item> MACHETE = weapon("machete", () -> new MeleeWeaponItem(gear().durability(450)));
    public static final RegistryObject<Item> FIRE_AXE = weapon("fire_axe", () -> new MeleeWeaponItem(gear().durability(700)));
    public static final RegistryObject<Item> BASEBALL_BAT = weapon("baseball_bat", () -> new MeleeWeaponItem(gear().durability(350)));

    // --- pistols ---
    public static final RegistryObject<Item> GLOCK = weapon("glock", () -> new SemiAutoGunItem(gear()));
    public static final RegistryObject<Item> DEAGLE = weapon("deagle", () -> new SemiAutoGunItem(gear().rarity(Rarity.UNCOMMON)));
    public static final RegistryObject<Item> SW29 = weapon("sw29", () -> new RevolverGunItem(gear().rarity(Rarity.UNCOMMON)));

    // --- rifles / heavy ---
    public static final RegistryObject<Item> M4A4 = weapon("m4a4", () -> new AutoGunItem(gear().rarity(Rarity.UNCOMMON)));
    public static final RegistryObject<Item> AK47 = weapon("ak47", () -> new AutoGunItem(gear().rarity(Rarity.UNCOMMON)));
    public static final RegistryObject<Item> M249 = weapon("m249", () -> new AutoGunItem(gear().rarity(Rarity.RARE)));
    public static final RegistryObject<Item> REMINGTON_870 = weapon("remington870", () -> new ManualActionGunItem(gear()));
    public static final RegistryObject<Item> KAR98K = weapon("kar98k", () -> new ManualActionGunItem(gear().rarity(Rarity.UNCOMMON)));
    public static final RegistryObject<Item> AWP = weapon("awp", () -> new ManualActionGunItem(gear().rarity(Rarity.RARE)));

    private ModItems() {
    }

    private static Item.Properties gear() {
        return new Item.Properties().stacksTo(1);
    }

    private static RegistryObject<Item> weapon(String name, java.util.function.Supplier<Item> sup) {
        RegistryObject<Item> obj = ITEMS.register(name, sup);
        WEAPONS.add(obj);
        return obj;
    }

    private static RegistryObject<Item> ammo(String name) {
        RegistryObject<Item> obj = ITEMS.register(name, () -> new AmmoItem(new Item.Properties().stacksTo(64)));
        AMMO.add(obj);
        return obj;
    }
}
