package com.example.zcombat.client.render;

import com.example.zcombat.common.config.MeleeStats;
import com.example.zcombat.common.item.weapon.AbstractGunItem;
import com.example.zcombat.common.item.weapon.AbstractMeleeWeapon;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/** Hooks weapons into the client: custom item renderer and third-person arm poses. */
public final class WeaponClientExtensions implements IClientItemExtensions {
    public static final WeaponClientExtensions INSTANCE = new WeaponClientExtensions();

    private WeaponClientExtensions() {
    }

    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
        return WeaponItemRenderer.get();
    }

    @Override
    public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
        if (hand != InteractionHand.MAIN_HAND || ModArmPoses.GUN == null) {
            return null;
        }
        if (stack.getItem() instanceof AbstractGunItem) {
            return ModArmPoses.GUN;
        }
        if (stack.getItem() instanceof AbstractMeleeWeapon melee) {
            MeleeStats stats = melee.meleeStats(true);
            return stats != null && stats.heavy ? ModArmPoses.MELEE_TWO_HANDED : ModArmPoses.MELEE;
        }
        return null;
    }
}
