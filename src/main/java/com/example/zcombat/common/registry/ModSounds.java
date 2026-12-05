package com.example.zcombat.common.registry;

import com.example.zcombat.ZCombatMod;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.HashMap;
import java.util.Map;

/** All sound events. Weapon fire sounds are named "&lt;weapon&gt;.fire"; mechanical sounds are shared. */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, ZCombatMod.MOD_ID);
    private static final Map<String, RegistryObject<SoundEvent>> BY_NAME = new HashMap<>();

    public static final RegistryObject<SoundEvent> DRY_FIRE = reg("dry_fire");
    public static final RegistryObject<SoundEvent> MAG_OUT = reg("mag_out");
    public static final RegistryObject<SoundEvent> MAG_IN = reg("mag_in");
    public static final RegistryObject<SoundEvent> SLIDE_RELEASE = reg("slide_release");
    public static final RegistryObject<SoundEvent> BOLT_BACK = reg("bolt_back");
    public static final RegistryObject<SoundEvent> BOLT_FORWARD = reg("bolt_forward");
    public static final RegistryObject<SoundEvent> PUMP_BACK = reg("pump_back");
    public static final RegistryObject<SoundEvent> PUMP_FORWARD = reg("pump_forward");
    public static final RegistryObject<SoundEvent> SHELL_INSERT = reg("shell_insert");
    public static final RegistryObject<SoundEvent> CYLINDER_OPEN = reg("cylinder_open");
    public static final RegistryObject<SoundEvent> CYLINDER_CLOSE = reg("cylinder_close");
    public static final RegistryObject<SoundEvent> BELT_OPEN = reg("belt_open");
    public static final RegistryObject<SoundEvent> DRAW_GUN = reg("draw_gun");
    public static final RegistryObject<SoundEvent> DRAW_BLADE = reg("draw_blade");
    public static final RegistryObject<SoundEvent> SWING_LIGHT = reg("swing_light");
    public static final RegistryObject<SoundEvent> SWING_HEAVY = reg("swing_heavy");
    public static final RegistryObject<SoundEvent> MELEE_HIT = reg("melee_hit");
    public static final RegistryObject<SoundEvent> BLADE_HIT = reg("blade_hit");
    public static final RegistryObject<SoundEvent> SHOVE = reg("shove");
    public static final RegistryObject<SoundEvent> HITMARKER = reg("hitmarker");
    public static final RegistryObject<SoundEvent> HEADSHOT = reg("headshot");
    public static final RegistryObject<SoundEvent> KILL_CONFIRM = reg("kill_confirm");
    public static final RegistryObject<SoundEvent> BULLET_IMPACT = reg("bullet_impact");
    public static final RegistryObject<SoundEvent> DISTANT_FIRE = reg("distant_fire");

    static {
        for (String gun : new String[]{"glock", "deagle", "sw29", "m4a4", "ak47", "m249", "remington870", "kar98k", "awp"}) {
            reg(gun + ".fire");
        }
    }

    private ModSounds() {
    }

    private static RegistryObject<SoundEvent> reg(String name) {
        RegistryObject<SoundEvent> obj = SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ZCombatMod.id(name)));
        BY_NAME.put(name, obj);
        return obj;
    }

    /** Looks up a mod sound by its short name (e.g. "m4a4.fire"), or null. */
    public static SoundEvent byName(String name) {
        RegistryObject<SoundEvent> obj = BY_NAME.get(name);
        return obj != null && obj.isPresent() ? obj.get() : null;
    }
}
