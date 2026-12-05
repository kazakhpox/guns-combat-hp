package com.example.zcombat.client.render;

import com.example.zcombat.client.ClientEffects;
import com.example.zcombat.common.config.MeleeStats;
import com.example.zcombat.common.item.weapon.AbstractGunItem;
import com.example.zcombat.common.item.weapon.AbstractMeleeWeapon;
import com.example.zcombat.common.item.weapon.WeaponNbt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Third-person arm poses (Forge extensible ArmPose): rifle stance with recoil, reload and sprint, melee swings. */
public final class ModArmPoses {
    public static HumanoidModel.ArmPose GUN;
    public static HumanoidModel.ArmPose MELEE;
    public static HumanoidModel.ArmPose MELEE_TWO_HANDED;

    private ModArmPoses() {
    }

    public static void init() {
        GUN = HumanoidModel.ArmPose.create("ZCOMBAT_GUN", true, ModArmPoses::gun);
        MELEE = HumanoidModel.ArmPose.create("ZCOMBAT_MELEE", false, ModArmPoses::melee);
        MELEE_TWO_HANDED = HumanoidModel.ArmPose.create("ZCOMBAT_MELEE_TWO_HANDED", true, ModArmPoses::melee);
    }

    private static void gun(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        float side = arm == HumanoidArm.RIGHT ? 1f : -1f;
        ModelPart main = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        ModelPart off = arm == HumanoidArm.RIGHT ? model.leftArm : model.rightArm;
        ItemStack stack = entity.getMainHandItem();
        boolean reloading = stack.getItem() instanceof AbstractGunItem gun && (gun.isReloading(stack) || gun.isCycling(stack));
        if (entity.isSprinting() && !reloading) {
            main.xRot = -0.55f;
            main.yRot = -0.55f * side;
            off.xRot = -1.0f;
            off.yRot = 0.6f * side;
            return;
        }
        float kick = ClientEffects.INSTANCE.recoilPulse(entity);
        float headX = model.head.xRot, headY = model.head.yRot;
        main.yRot = -0.1f * side + headY;
        off.yRot = 0.1f * side + headY + 0.4f * side;
        main.xRot = -Mth.HALF_PI + headX - kick * 0.35f;
        off.xRot = -Mth.HALF_PI + headX - kick * 0.3f;
        if (reloading) {
            main.xRot += 0.45f;
            off.xRot += 0.9f;
            off.yRot += 0.25f * side;
        }
    }

    private static void melee(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        float side = arm == HumanoidArm.RIGHT ? 1f : -1f;
        ModelPart main = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        ModelPart off = arm == HumanoidArm.RIGHT ? model.leftArm : model.rightArm;
        ItemStack stack = entity.getMainHandItem();
        float idleX = main.xRot * 0.5f - Mth.PI / 10f;
        float x = idleX, y = 0f;
        if (stack.getItem() instanceof AbstractMeleeWeapon weapon) {
            MeleeStats stats = weapon.meleeStats(true);
            long start = WeaponNbt.getLong(stack, WeaponNbt.SWING_START);
            if (stats != null && start > 0) {
                float t = entity.level().getGameTime() + Minecraft.getInstance().getFrameTime() - start;
                float raisedX = -2.7f, raisedY = 0.45f * side;
                float hitX = -0.35f, hitY = -0.75f * side;
                if (t >= 0 && t < stats.windupTicks) {
                    float f = ease(t / Math.max(1f, stats.windupTicks));
                    x = Mth.lerp(f, idleX, raisedX);
                    y = Mth.lerp(f, 0f, raisedY);
                } else if (t >= stats.windupTicks && t < stats.windupTicks + stats.swingTicks) {
                    float f = (t - stats.windupTicks) / stats.swingTicks;
                    x = Mth.lerp(f, raisedX, hitX);
                    y = Mth.lerp(f, raisedY, hitY);
                } else if (t >= stats.windupTicks + stats.swingTicks && t < stats.totalTicks()) {
                    float f = ease((t - stats.windupTicks - stats.swingTicks) / Math.max(1f, stats.recoveryTicks));
                    x = Mth.lerp(f, hitX, idleX);
                    y = Mth.lerp(f, hitY, 0f);
                }
            }
        }
        main.xRot = x;
        main.yRot = y;
        if (stack.getItem() instanceof AbstractMeleeWeapon weapon && weapon.meleeStats(true) != null && weapon.meleeStats(true).heavy) {
            off.xRot = x + 0.1f;
            off.yRot = y + 0.55f * side;
        }
    }

    private static float ease(float t) {
        t = Mth.clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }
}
