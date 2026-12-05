package com.example.zcombat.common.config;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import static com.example.zcombat.common.config.JsonUtil.*;

/** Melee parameters. Phase lengths in ticks: WINDUP -&gt; SWING (hit lands at its start) -&gt; RECOVERY. */
public final class MeleeStats extends WeaponStats {
    public final float damage;
    public final int windupTicks;
    public final int swingTicks;
    public final int recoveryTicks;
    public final float range;
    public final float arc;
    public final int rays;
    public final int maxTargets;
    public final float knockback;
    public final float headshotMultiplier;
    public final boolean sharp;
    public final boolean heavy;
    public final float cameraRoll;

    public MeleeStats(ResourceLocation id, JsonObject o) {
        super(id, o, true);
        damage = f(o, "damage", 6f);
        windupTicks = Math.max(0, i(o, "windup_ticks", 4));
        swingTicks = Math.max(1, i(o, "swing_ticks", 3));
        recoveryTicks = Math.max(0, i(o, "recovery_ticks", 6));
        range = f(o, "range", 3.0f);
        arc = f(o, "arc", 90f);
        rays = Math.max(1, i(o, "rays", 7));
        maxTargets = Math.max(1, i(o, "max_targets", 3));
        knockback = f(o, "knockback", 0.4f);
        headshotMultiplier = f(o, "headshot_multiplier", 1.5f);
        sharp = b(o, "sharp", true);
        heavy = b(o, "heavy", false);
        cameraRoll = f(o, "camera_roll", 6f);
    }

    public int totalTicks() {
        return windupTicks + swingTicks + recoveryTicks;
    }
}
