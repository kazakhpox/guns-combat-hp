package com.example.zcombat.common.item.weapon;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** NBT keys and accessors for weapon state. Server writes, client reads (synced with the stack). */
public final class WeaponNbt {
    public static final String AMMO = "Ammo";
    public static final String CHAMBERED = "Chambered";
    /** Reload phase, see {@link ReloadPhase}. */
    public static final String RELOAD_PHASE = "ReloadPhase";
    public static final String PHASE_START = "PhaseStart";
    public static final String PHASE_END = "PhaseEnd";
    /** Manual action (pump / bolt) cycling window. 0 = not cycling. */
    public static final String CYCLE_START = "CycleStart";
    public static final String CYCLE_END = "CycleEnd";
    /** Melee: game time of the last swing start, and whether its hit was already resolved. */
    public static final String SWING_START = "SwingStart";
    public static final String SWING_RESOLVED = "SwingResolved";

    private WeaponNbt() {
    }

    public static int getInt(ItemStack stack, String key) {
        CompoundTag tag = stack.getTag();
        return tag != null ? tag.getInt(key) : 0;
    }

    public static long getLong(ItemStack stack, String key) {
        CompoundTag tag = stack.getTag();
        return tag != null ? tag.getLong(key) : 0L;
    }

    public static boolean getBool(ItemStack stack, String key) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.getBoolean(key);
    }

    public static void putInt(ItemStack stack, String key, int v) {
        stack.getOrCreateTag().putInt(key, v);
    }

    public static void putLong(ItemStack stack, String key, long v) {
        stack.getOrCreateTag().putLong(key, v);
    }

    public static void putBool(ItemStack stack, String key, boolean v) {
        stack.getOrCreateTag().putBoolean(key, v);
    }

    public enum ReloadPhase {
        NONE, MAGAZINE, START, INSERT, END;

        public static ReloadPhase of(int i) {
            return i >= 0 && i < values().length ? values()[i] : NONE;
        }
    }
}
