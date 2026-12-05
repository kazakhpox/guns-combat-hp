package com.example.zcombat.common.config;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import static com.example.zcombat.common.config.JsonUtil.*;

/** Firearm parameters. Angles in degrees, distances in blocks, times in ticks (1/20 s). */
public final class GunStats extends WeaponStats {
    // damage & ballistics
    public final float damage;
    public final int pellets;
    public final float headshotMultiplier;
    public final float range;
    public final float falloffStart;
    public final float minDamageFactor;
    public final int penetration;
    public final float penetrationFactor;
    public final float knockback;
    // rate & ammo
    public final float rpm;
    public final int magazine;
    public final ResourceLocation ammo;
    public final int ammoPerItem;
    // reload: either a magazine reload (reloadTicks) or round-by-round (start/insert/end)
    public final boolean perRoundReload;
    public final int reloadTicks;
    public final int reloadStartTicks;
    public final int reloadInsertTicks;
    public final int reloadEndTicks;
    /** Manual action (pump / bolt) cycle time. */
    public final int cycleTicks;
    // accuracy
    public final float hipSpread;
    public final float adsSpread;
    public final float moveSpread;
    public final float airSpread;
    public final float crouchFactor;
    public final float bloomPerShot;
    public final float maxBloom;
    public final float bloomRecovery;
    // recoil (client camera)
    public final float recoilPitch;
    public final float recoilYaw;
    public final float recoilRecovery;
    public final float visualKick;
    public final float cameraShake;
    // aiming
    public final int adsTicks;
    public final float adsFov;
    public final boolean scope;
    public final float scopeFov;
    // misc
    public final float noiseRadius;
    public final String fireSound;
    public final float fireVolume;

    public GunStats(ResourceLocation id, JsonObject o) {
        super(id, o, false);
        damage = f(o, "damage", 5f);
        pellets = Math.max(1, i(o, "pellets", 1));
        headshotMultiplier = f(o, "headshot_multiplier", 2.0f);
        range = f(o, "range", 96f);
        falloffStart = f(o, "falloff_start", 32f);
        minDamageFactor = f(o, "min_damage_factor", 0.6f);
        penetration = i(o, "penetration", 0);
        penetrationFactor = f(o, "penetration_factor", 0.6f);
        knockback = f(o, "knockback", 0.15f);
        rpm = Math.max(1f, f(o, "rpm", 300f));
        magazine = Math.max(1, i(o, "magazine", 10));
        ammo = ResourceLocation.tryParse(s(o, "ammo", "zcombat:pistol_ammo"));
        ammoPerItem = Math.max(1, i(o, "ammo_per_item", 1));
        JsonObject reload = obj(o, "reload");
        perRoundReload = "per_round".equals(s(reload, "type", "magazine"));
        reloadTicks = i(reload, "ticks", 40);
        reloadStartTicks = i(reload, "start_ticks", 8);
        reloadInsertTicks = i(reload, "insert_ticks", 10);
        reloadEndTicks = i(reload, "end_ticks", 8);
        cycleTicks = i(o, "cycle_ticks", 0);
        JsonObject acc = obj(o, "accuracy");
        hipSpread = f(acc, "hip", 2.5f);
        adsSpread = f(acc, "ads", 0.6f);
        moveSpread = f(acc, "move", 2.0f);
        airSpread = f(acc, "air", 5.0f);
        crouchFactor = f(acc, "crouch_factor", 0.75f);
        bloomPerShot = f(acc, "bloom_per_shot", 0.4f);
        maxBloom = f(acc, "max_bloom", 3.0f);
        bloomRecovery = f(acc, "bloom_recovery", 0.6f);
        JsonObject rec = obj(o, "recoil");
        recoilPitch = f(rec, "pitch", 1.2f);
        recoilYaw = f(rec, "yaw", 0.4f);
        recoilRecovery = f(rec, "recovery", 0.7f);
        visualKick = f(rec, "kick", 1.0f);
        cameraShake = f(rec, "shake", 0.25f);
        JsonObject aim = obj(o, "aim");
        adsTicks = Math.max(1, i(aim, "ticks", 5));
        adsFov = f(aim, "fov", 0.85f);
        scope = b(aim, "scope", false);
        scopeFov = f(aim, "scope_fov", 0.25f);
        noiseRadius = f(o, "noise_radius", 32f);
        fireSound = s(o, "fire_sound", id.getPath() + ".fire");
        fireVolume = f(o, "fire_volume", 4.0f);
    }

    /** Ticks between shots (fractional). */
    public float shotInterval() {
        return 1200f / rpm;
    }
}
