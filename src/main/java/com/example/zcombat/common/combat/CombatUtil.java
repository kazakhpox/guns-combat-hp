package com.example.zcombat.common.combat;

import com.example.zcombat.common.network.ModNetwork;
import com.example.zcombat.common.network.S2CHitFeedbackPacket;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Ray casting, damage application and feedback shared by guns and melee. */
public final class CombatUtil {
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(0.45f, 0.02f, 0.02f), 1.3f);

    private CombatUtil() {
    }

    public record EntityHit(Entity entity, Vec3 pos, double distance, boolean headshot) {
    }

    /** Direction vector from yaw / pitch in degrees (Minecraft convention). */
    public static Vec3 direction(float yaw, float pitch) {
        return Vec3.directionFromRotation(pitch, yaw);
    }

    /** Rotates {@code dir} by a random cone of half-angle {@code spreadDeg} (uniform over the disc). */
    public static Vec3 applySpread(Vec3 dir, float spreadDeg, net.minecraft.util.RandomSource random) {
        if (spreadDeg <= 0.001f) {
            return dir;
        }
        Vec3 up = Math.abs(dir.y) > 0.99 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 right = dir.cross(up).normalize();
        Vec3 realUp = right.cross(dir).normalize();
        double angle = Math.toRadians(spreadDeg) * Math.sqrt(random.nextDouble());
        double roll = random.nextDouble() * Math.PI * 2;
        double tan = Math.tan(angle);
        return dir.add(right.scale(Math.cos(roll) * tan)).add(realUp.scale(Math.sin(roll) * tan)).normalize();
    }

    /** Rotates a direction around the world Y axis by {@code yawDeg} and tilts it by {@code pitchDeg}. */
    public static Vec3 rotate(Vec3 dir, float yawDeg, float pitchDeg) {
        double horizontal = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
        float yaw = (float) (Mth.atan2(-dir.x, dir.z) * Mth.RAD_TO_DEG);
        float pitch = (float) (-Mth.atan2(dir.y, horizontal) * Mth.RAD_TO_DEG);
        return direction(yaw + yawDeg, Mth.clamp(pitch + pitchDeg, -90f, 90f));
    }

    public static BlockHitResult clipBlocks(Level level, Entity shooter, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter));
    }

    /**
     * All entities intersected by the segment, nearest first (bounded by {@code maxDistance}).
     */
    public static List<EntityHit> traceEntities(Level level, Entity shooter, Vec3 from, Vec3 dir, double maxDistance, double inflate) {
        Vec3 to = from.add(dir.scale(maxDistance));
        AABB area = new AABB(from, to).inflate(1.0 + inflate);
        List<EntityHit> hits = new ArrayList<>();
        for (Entity e : level.getEntities(shooter, area, CombatUtil::isTargetable)) {
            if (shooter.isPassengerOfSameVehicle(e)) {
                continue;
            }
            AABB box = e.getBoundingBox().inflate(e.getPickRadius() + inflate);
            Optional<Vec3> clip = box.clip(from, to);
            Vec3 hitPos = clip.orElse(box.contains(from) ? from : null);
            if (hitPos == null) {
                continue;
            }
            double d = from.distanceTo(hitPos);
            if (d <= maxDistance) {
                hits.add(new EntityHit(e, hitPos, d, isHeadshot(e, hitPos)));
            }
        }
        hits.sort(Comparator.comparingDouble(EntityHit::distance));
        return hits;
    }

    public static boolean isTargetable(Entity e) {
        return e.isAlive() && e.isPickable() && !e.isSpectator();
    }

    /** Headshot: the hit point is within the head region below the entity's eyes. */
    public static boolean isHeadshot(Entity e, Vec3 hit) {
        if (!(e instanceof LivingEntity) || e.getBbHeight() < 0.9f) {
            return false;
        }
        double headSize = Math.max(0.25, e.getBbWidth() * 0.5);
        return hit.y >= e.getEyeY() - headSize * 0.8;
    }

    /** Applies damage bypassing hurt-cooldown frames (automatic fire would otherwise be absorbed). */
    public static boolean damage(Entity target, DamageSource source, float amount) {
        target.invulnerableTime = 0;
        boolean result = target.hurt(source, amount);
        if (target instanceof LivingEntity living) {
            living.invulnerableTime = 0;
        }
        return result;
    }

    public static void bloodBurst(ServerLevel level, Vec3 pos, int count) {
        level.sendParticles(BLOOD, pos.x, pos.y, pos.z, count, 0.12, 0.12, 0.12, 0.05);
    }

    public static void sendFeedback(ServerPlayer player, boolean hit, boolean headshot, boolean kill) {
        if (!hit) {
            return;
        }
        byte type = kill ? S2CHitFeedbackPacket.KILL : headshot ? S2CHitFeedbackPacket.HEADSHOT : S2CHitFeedbackPacket.HIT;
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new S2CHitFeedbackPacket(type));
    }

    /** Loud actions draw nearby hostile mobs (zombies) that are not busy with a target. */
    public static void makeNoise(ServerLevel level, Vec3 pos, float radius) {
        if (radius <= 0) {
            return;
        }
        AABB area = new AABB(pos, pos).inflate(radius);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, area, m -> m instanceof Enemy && m.isAlive() && m.getTarget() == null)) {
            if (mob.distanceToSqr(pos) <= radius * radius && mob.getNavigation().isDone()) {
                mob.getNavigation().moveTo(pos.x, pos.y, pos.z, 1.0);
            }
        }
    }

    public static boolean isBlockHit(HitResult r) {
        return r != null && r.getType() == HitResult.Type.BLOCK;
    }
}
