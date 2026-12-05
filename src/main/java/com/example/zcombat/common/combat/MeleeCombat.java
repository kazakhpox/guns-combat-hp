package com.example.zcombat.common.combat;

import com.example.zcombat.common.config.MeleeStats;
import com.example.zcombat.common.config.WeaponStats;
import com.example.zcombat.common.item.weapon.AbstractCombatItem;
import com.example.zcombat.common.registry.ModDamageTypes;
import com.example.zcombat.common.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Server-side melee: fan-of-rays sweep and the universal shove (bash). */
public final class MeleeCombat {
    public static final int SHOVE_COOLDOWN = 16;
    private static final float SHOVE_ARC = 80f;
    private static final float SHOVE_RANGE = 2.6f;

    private MeleeCombat() {
    }

    public static void playSwingSound(ServerPlayer player, MeleeStats stats) {
        var sound = stats.heavy ? ModSounds.SWING_HEAVY.get() : ModSounds.SWING_LIGHT.get();
        player.level().playSound(player, player.getX(), player.getEyeY(), player.getZ(), sound, SoundSource.PLAYERS, 0.8f, 1.0f);
    }

    /**
     * Collects up to {@code maxTargets} distinct entities hit by a horizontal fan of rays
     * ({@code rays} rays across {@code arc} degrees), nearest first.
     */
    public static List<CombatUtil.EntityHit> sweep(ServerPlayer player, float range, float arc, int rays, int maxTargets, float diagonal) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Map<Entity, CombatUtil.EntityHit> found = new LinkedHashMap<>();
        for (int i = 0; i < rays; i++) {
            float t = rays == 1 ? 0f : i / (float) (rays - 1) - 0.5f;
            Vec3 dir = CombatUtil.rotate(look, t * arc, t * arc * diagonal);
            BlockHitResult block = CombatUtil.clipBlocks(player.level(), player, eye, eye.add(dir.scale(range)));
            double max = block.getType() == HitResult.Type.MISS ? range : eye.distanceTo(block.getLocation());
            for (CombatUtil.EntityHit hit : CombatUtil.traceEntities(player.level(), player, eye, dir, max, 0.25)) {
                found.merge(hit.entity(), hit, (a, b) -> a.distance() <= b.distance() ? a : b);
                break; // each ray stops at the first body
            }
        }
        // Anything hugging the player in front is always hit (zombies at point blank).
        AABB close = player.getBoundingBox().inflate(1.2, 0.2, 1.2);
        for (Entity e : player.level().getEntities(player, close, CombatUtil::isTargetable)) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            Vec3 flat = new Vec3(to.x, 0, to.z).normalize();
            Vec3 lookFlat = new Vec3(look.x, 0, look.z).normalize();
            if (flat.dot(lookFlat) > Math.cos(Math.toRadians(arc * 0.5 + 10)) && !found.containsKey(e)) {
                found.put(e, new CombatUtil.EntityHit(e, e.getBoundingBox().getCenter(), to.length(), false));
            }
        }
        List<CombatUtil.EntityHit> list = new ArrayList<>(found.values());
        list.sort((a, b) -> Double.compare(a.distance(), b.distance()));
        return list.size() > maxTargets ? list.subList(0, maxTargets) : list;
    }

    public static void resolveSwing(ServerPlayer player, ItemStack stack, MeleeStats stats) {
        ServerLevel level = player.serverLevel();
        List<CombatUtil.EntityHit> hits = sweep(player, stats.range, stats.arc, stats.rays, stats.maxTargets, 0.3f);
        if (hits.isEmpty()) {
            return;
        }
        DamageSource source = ModDamageTypes.source(level, ModDamageTypes.MELEE, player);
        boolean crit = player.fallDistance > 0.0f && !player.onGround() && !player.isInWater() && !player.onClimbable();
        boolean anyHit = false, anyHead = false, anyKill = false;
        float yawRad = player.getYRot() * Mth.DEG_TO_RAD;
        for (CombatUtil.EntityHit hit : hits) {
            Entity target = hit.entity();
            float dmg = stats.damage;
            if (target instanceof LivingEntity living) {
                dmg += EnchantmentHelper.getDamageBonus(stack, living.getMobType());
            }
            if (hit.headshot()) {
                dmg *= stats.headshotMultiplier;
            }
            if (crit) {
                dmg *= 1.5f;
            }
            boolean wasAlive = target.isAlive();
            if (CombatUtil.damage(target, source, dmg)) {
                anyHit = true;
                anyHead |= hit.headshot();
                if (target instanceof LivingEntity living) {
                    float kb = stats.knockback + EnchantmentHelper.getKnockbackBonus(player) * 0.5f;
                    living.knockback(kb, Mth.sin(yawRad), -Mth.cos(yawRad));
                    int fire = EnchantmentHelper.getFireAspect(player);
                    if (fire > 0) {
                        living.setSecondsOnFire(fire * 4);
                    }
                }
                if (stats.sharp) {
                    CombatUtil.bloodBurst(level, hit.pos(), 8);
                }
                if (crit) {
                    level.sendParticles(ParticleTypes.CRIT, hit.pos().x, hit.pos().y, hit.pos().z, 8, 0.2, 0.2, 0.2, 0.1);
                }
                anyKill |= wasAlive && !target.isAlive();
            }
        }
        if (anyHit) {
            var sound = stats.sharp ? ModSounds.BLADE_HIT.get() : ModSounds.MELEE_HIT.get();
            level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), sound, SoundSource.PLAYERS, 1.0f,
                    0.9f + player.getRandom().nextFloat() * 0.2f);
            stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(EquipmentSlot.MAINHAND));
            player.causeFoodExhaustion(0.1f);
        }
        CombatUtil.sendFeedback(player, anyHit, anyHead, anyKill);
    }

    /**
     * Shove / weapon bash: available with every Z-Combat weapon. Low damage, strong knockback and a
     * short slow, so the player can make room when a horde gets too close.
     */
    public static void shove(ServerPlayer player, ItemStack stack) {
        if (!(stack.getItem() instanceof AbstractCombatItem item)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        ServerCombatState state = ServerCombatState.get(player);
        if (now < state.shoveReadyTick || !state.isDrawn(now)) {
            return;
        }
        state.shoveReadyTick = now + SHOVE_COOLDOWN;
        WeaponStats stats = item.stats(false);
        float heft = stats instanceof MeleeStats m && m.heavy ? 1.3f : 1.0f;
        level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), ModSounds.SHOVE.get(), SoundSource.PLAYERS, 0.9f, 1.0f);
        List<CombatUtil.EntityHit> hits = sweep(player, SHOVE_RANGE, SHOVE_ARC, 7, 4, 0f);
        DamageSource source = ModDamageTypes.source(level, ModDamageTypes.MELEE, player);
        float yawRad = player.getYRot() * Mth.DEG_TO_RAD;
        boolean any = false;
        for (CombatUtil.EntityHit hit : hits) {
            if (CombatUtil.damage(hit.entity(), source, 1.0f) && hit.entity() instanceof LivingEntity living) {
                any = true;
                living.knockback(1.1f * heft, Mth.sin(yawRad), -Mth.cos(yawRad));
                living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 25, 2, false, false));
            }
        }
        player.causeFoodExhaustion(0.3f);
        CombatUtil.sendFeedback(player, any, false, false);
    }
}
