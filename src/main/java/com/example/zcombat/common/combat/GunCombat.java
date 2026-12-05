package com.example.zcombat.common.combat;

import com.example.zcombat.common.config.GunStats;
import com.example.zcombat.common.network.ModNetwork;
import com.example.zcombat.common.network.S2CShotPacket;
import com.example.zcombat.common.registry.ModDamageTypes;
import com.example.zcombat.common.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Server-side shot resolution: hitscan with spread, penetration, falloff and headshots. */
public final class GunCombat {
    /** Maximum allowed difference between the client-reported aim and the server rotation. */
    private static final float MAX_AIM_DEVIATION = 50f;

    private GunCombat() {
    }

    public static void fire(ServerPlayer player, ItemStack stack, GunStats stats, float yaw, float pitch, boolean aiming,
                            ServerCombatState state) {
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();

        // The client sends its exact aim (third-person aim convergence, sub-tick mouse motion);
        // reject anything too far from what the server believes the player is looking at.
        if (Math.abs(Mth.wrapDegrees(yaw - player.getYRot())) > MAX_AIM_DEVIATION
                || Math.abs(pitch - player.getXRot()) > MAX_AIM_DEVIATION || !Float.isFinite(yaw) || !Float.isFinite(pitch)) {
            yaw = player.getYRot();
            pitch = player.getXRot();
        }
        Vec3 eye = player.getEyePosition();
        Vec3 aim = CombatUtil.direction(yaw, pitch);
        float bloom = state.currentBloom(now, stats.bloomRecovery);
        float spread = SpreadModel.spread(stats, aiming, player.isCrouching(), state.speed(), !player.onGround(), bloom);
        state.addBloom(stats.bloomPerShot, stats.maxBloom);

        DamageSource source = ModDamageTypes.source(level, ModDamageTypes.BULLET, player);
        Map<Entity, float[]> damage = new LinkedHashMap<>(); // entity -> {damage, headshot, x, y, z}
        List<Vec3> ends = new ArrayList<>(stats.pellets);

        for (int p = 0; p < stats.pellets; p++) {
            Vec3 dir = CombatUtil.applySpread(aim, spread, player.getRandom());
            ends.add(tracePellet(level, player, stats, eye, dir, damage));
        }

        boolean anyHit = false, anyHead = false, anyKill = false;
        for (Map.Entry<Entity, float[]> e : damage.entrySet()) {
            Entity target = e.getKey();
            float[] d = e.getValue();
            boolean wasAlive = target.isAlive();
            if (CombatUtil.damage(target, source, d[0])) {
                anyHit = true;
                anyHead |= d[1] > 0;
                if (target instanceof LivingEntity living && stats.knockback > 0) {
                    living.knockback(stats.knockback * (stats.pellets > 1 ? 1.5 : 1.0), -aim.x, -aim.z);
                }
                CombatUtil.bloodBurst(level, new Vec3(d[2], d[3], d[4]), d[1] > 0 ? 10 : 5);
                if (wasAlive && !target.isAlive()) {
                    anyKill = true;
                }
            }
        }
        CombatUtil.sendFeedback(player, anyHit, anyHead, anyKill);

        SoundEvent sound = ModSounds.byName(stats.fireSound);
        if (sound != null) {
            // excludes the shooter, who already heard it with zero latency
            level.playSound(player, player.getX(), player.getEyeY(), player.getZ(), sound, SoundSource.PLAYERS,
                    stats.fireVolume, 0.95f + player.getRandom().nextFloat() * 0.1f);
        }
        Vec3 muzzle = eye.add(aim.scale(0.9)).add(0, -0.15, 0);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> player),
                new S2CShotPacket(player.getId(), muzzle, ends));
        CombatUtil.makeNoise(level, player.position(), stats.noiseRadius);
    }

    /** Traces one pellet; accumulates entity damage and returns the visual end point of the tracer. */
    private static Vec3 tracePellet(ServerLevel level, ServerPlayer player, GunStats stats, Vec3 eye, Vec3 dir,
                                    Map<Entity, float[]> damage) {
        Vec3 start = eye;
        double travelled = 0;
        int glassBroken = 0;
        int penetrated = 0;
        float factor = 1f;
        while (true) {
            double remaining = stats.range - travelled;
            BlockHitResult block = CombatUtil.clipBlocks(level, player, start, start.add(dir.scale(remaining)));
            double blockDist = block.getType() == HitResult.Type.MISS ? remaining : start.distanceTo(block.getLocation());

            for (CombatUtil.EntityHit hit : CombatUtil.traceEntities(level, player, start, dir, blockDist, 0.0)) {
                if (damage.containsKey(hit.entity()) && stats.pellets == 1) {
                    continue;
                }
                double dist = travelled + hit.distance();
                float falloff = falloff(stats, dist);
                float dmg = stats.damage * falloff * factor * (hit.headshot() ? stats.headshotMultiplier : 1f);
                float[] acc = damage.computeIfAbsent(hit.entity(), k -> new float[5]);
                acc[0] += dmg;
                if (hit.headshot()) {
                    acc[1] = 1;
                }
                acc[2] = (float) hit.pos().x;
                acc[3] = (float) hit.pos().y;
                acc[4] = (float) hit.pos().z;
                if (penetrated >= stats.penetration) {
                    return hit.pos();
                }
                penetrated++;
                factor *= stats.penetrationFactor;
            }

            if (block.getType() == HitResult.Type.MISS) {
                return start.add(dir.scale(remaining));
            }
            BlockPos pos = block.getBlockPos();
            BlockState state = level.getBlockState(pos);
            if (glassBroken < 2 && (state.is(Tags.Blocks.GLASS) || state.is(Tags.Blocks.GLASS_PANES))) {
                level.destroyBlock(pos, false, player);
                glassBroken++;
                travelled += blockDist;
                start = block.getLocation().add(dir.scale(0.05));
                continue;
            }
            Vec3 hit = block.getLocation();
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), hit.x, hit.y, hit.z, 6, 0.05, 0.05, 0.05, 0.12);
            level.sendParticles(ParticleTypes.SMOKE, hit.x, hit.y, hit.z, 2, 0.02, 0.02, 0.02, 0.01);
            return hit;
        }
    }

    private static float falloff(GunStats s, double dist) {
        if (dist <= s.falloffStart) {
            return 1f;
        }
        float t = (float) Mth.clamp((dist - s.falloffStart) / Math.max(1.0, s.range - s.falloffStart), 0.0, 1.0);
        return Mth.lerp(t, 1f, s.minDamageFactor);
    }
}
