package com.example.zcombat.client;

import com.example.zcombat.ZCombatMod;
import com.example.zcombat.client.animation.BedrockAnimation;
import com.example.zcombat.client.model.BedrockModel;
import com.example.zcombat.client.model.ClientAssets;
import com.example.zcombat.common.config.ViewStats;
import com.example.zcombat.common.config.WeaponStats;
import com.example.zcombat.common.item.weapon.AbstractCombatItem;
import com.example.zcombat.common.item.weapon.AbstractMeleeWeapon;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** Resolves model / animation / texture / view parameters of a weapon (works before stats are synced). */
public record WeaponVisuals(ResourceLocation modelId, ResourceLocation animId, ResourceLocation texture, ViewStats view) {
    private static final ViewStats DEFAULT_GUN = new ViewStats(null, false);
    private static final ViewStats DEFAULT_MELEE = new ViewStats(null, true);

    public static WeaponVisuals of(AbstractCombatItem item) {
        WeaponStats stats = item.stats(true);
        ResourceLocation id = item.weaponId();
        if (stats == null) {
            boolean melee = item instanceof AbstractMeleeWeapon;
            return new WeaponVisuals(id, id, ZCombatMod.id("textures/item/weapon_palette.png"), melee ? DEFAULT_MELEE : DEFAULT_GUN);
        }
        ResourceLocation tex = new ResourceLocation(stats.texture.getNamespace(), "textures/" + stats.texture.getPath() + ".png");
        return new WeaponVisuals(stats.model, stats.animations, tex, stats.view);
    }

    @Nullable
    public BedrockModel model() {
        return ClientAssets.INSTANCE.model(modelId);
    }

    @Nullable
    public BedrockAnimation animation(String name) {
        return ClientAssets.INSTANCE.animation(animId, name);
    }
}
