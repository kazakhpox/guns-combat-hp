package com.example.zcombat.common.config;

import com.example.zcombat.ZCombatMod;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import static com.example.zcombat.common.config.JsonUtil.*;

/** Data shared by every weapon archetype, parsed from data/&lt;ns&gt;/weapons/&lt;id&gt;.json. */
public abstract class WeaponStats {
    public final ResourceLocation id;
    /** Bedrock geometry: assets/&lt;ns&gt;/models/geo/&lt;path&gt;.geo.json */
    public final ResourceLocation model;
    /** Bedrock animations: assets/&lt;ns&gt;/animations/&lt;path&gt;.animation.json */
    public final ResourceLocation animations;
    /** Texture: assets/&lt;ns&gt;/textures/&lt;path&gt;.png */
    public final ResourceLocation texture;
    public final int drawTicks;
    /** Multiplier applied to movement speed while the weapon is held. */
    public final float moveSpeed;
    public final ViewStats view;
    public final JsonObject raw;

    protected WeaponStats(ResourceLocation id, JsonObject o, boolean melee) {
        this.id = id;
        this.raw = o;
        this.model = rl(s(o, "model", id.toString()), id);
        this.animations = rl(s(o, "animations", id.toString()), id);
        this.texture = rl(s(o, "texture", ZCombatMod.MOD_ID + ":item/weapon_palette"), id);
        this.drawTicks = i(o, "draw_ticks", 10);
        this.moveSpeed = f(o, "move_speed", 1.0f);
        this.view = new ViewStats(obj(o, "view"), melee);
    }

    private static ResourceLocation rl(String s, ResourceLocation fallback) {
        ResourceLocation r = ResourceLocation.tryParse(s);
        return r != null ? r : fallback;
    }

    public static WeaponStats parse(ResourceLocation id, JsonObject o) {
        String type = s(o, "type", "gun");
        return "melee".equals(type) ? new MeleeStats(id, o) : new GunStats(id, o);
    }
}
