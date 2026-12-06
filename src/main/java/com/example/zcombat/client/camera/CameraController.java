package com.example.zcombat.client.camera;

import com.example.zcombat.client.WeaponClientController;
import com.example.zcombat.client.physics.SpringPhysics;
import com.example.zcombat.client.physics.WeaponSwayHandler;
import com.example.zcombat.common.config.GunStats;
import com.example.zcombat.common.config.MeleeStats;
import com.example.zcombat.common.config.WeaponStats;
import com.example.zcombat.common.config.ZCombatClientConfig;
import com.example.zcombat.common.item.weapon.AbstractCombatItem;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ViewportEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Dynamic camera for both perspectives.
 * <ul>
 *   <li>First person: strafe roll, melee swing roll, recoil kick, landing dip, trauma shake, ADS / scope zoom.</li>
 *   <li>Third person: smooth over-the-shoulder camera (swappable side, closer while aiming, wall collision)
 *   with aim convergence: shots go where the crosshair points, not where the player's head points.</li>
 * </ul>
 */
public final class CameraController {
    public static final CameraController INSTANCE = new CameraController();

    private final SpringPhysics meleeRoll = new SpringPhysics(260f, 20f);
    private final SpringPhysics meleeYaw = new SpringPhysics(260f, 22f);
    private final SpringPhysics kickPitch = new SpringPhysics(320f, 24f);
    private final SpringPhysics shoulderSide = SpringPhysics.critical(45f);
    private final SpringPhysics distance = SpringPhysics.critical(40f);
    private float side = 1f;
    private boolean shoulderActive;
    private boolean distanceInit;
    @Nullable
    private Vec3 cameraPos;
    private Vec3 cameraForward = new Vec3(0, 0, 1);
    private double lastFrame = WeaponClientController.now();
    private float fov = 70f;
    private float fovMultiplier = 1f;

    private CameraController() {
        shoulderSide.position = shoulderSide.target = 1f;
    }

    public void toggleShoulder() {
        side = -side;
    }

    public boolean isShoulderActive() {
        return shoulderActive;
    }

    public float lastFov() {
        return fov;
    }

    public float fovMultiplier() {
        return fovMultiplier;
    }

    public void onShot(GunStats g, boolean steady) {
        MovementCameraEffects.INSTANCE.notifyAction();
        kickPitch.impulse(-g.visualKick * 22f * (steady ? 0.45f : 1f));
    }

    // ------------------------------------------------------------------------------------ angles

    public void onCameraAngles(ViewportEvent.ComputeCameraAngles e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) {
            return;
        }
        double now = WeaponClientController.now();
        float dt = (float) Mth.clamp(now - lastFrame, 0, 0.1);
        lastFrame = now;
        float partial = (float) e.getPartialTick();

        // Movement camera (strafe / turn roll, speed lean, idle sway): stands on its own, also without weapons.
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        boolean movementOn = ZCombatClientConfig.MOVEMENT_CAMERA.get()
                && (firstPerson || ZCombatClientConfig.MOVEMENT_CAMERA_THIRD_PERSON.get());
        MovementCameraEffects move = MovementCameraEffects.INSTANCE;
        move.update(p, partial, dt, WeaponClientController.INSTANCE.adsEased(), movementOn);

        // Melee swing roll / yaw follow the weapon phases (windup leans in, swing rolls through).
        ItemStack stack = p.getMainHandItem();
        WeaponStats stats = stack.getItem() instanceof AbstractCombatItem item ? item.stats(true) : null;
        meleeRoll.target = 0;
        meleeYaw.target = 0;
        if (stats instanceof MeleeStats m) {
            float[] st = WeaponClientController.INSTANCE.meleeState(m);
            switch ((int) st[0]) {
                case 1 -> {
                    meleeRoll.target = m.cameraRoll * 0.6f * st[1];
                    meleeYaw.target = -m.cameraRoll * 0.25f * st[1];
                }
                case 2 -> {
                    meleeRoll.target = -m.cameraRoll;
                    meleeYaw.target = m.cameraRoll * 0.4f;
                }
                default -> {
                }
            }
        }
        meleeRoll.update(dt);
        meleeYaw.update(dt);
        kickPitch.update(dt);

        CameraShakeManager shake = CameraShakeManager.INSTANCE;
        float landing = ZCombatClientConfig.LANDING_DIP.get() ? -WeaponSwayHandler.INSTANCE.landingOffset * 3.5f : 0f;
        // In the mirrored front view the camera faces the player, so pitch and roll offsets flip sign.
        float mirror = mc.options.getCameraType().isMirrored() ? -1f : 1f;
        e.setPitch(e.getPitch() + shake.pitch + kickPitch.position + landing + move.pitch() * mirror);
        e.setYaw(e.getYaw() + shake.yaw + meleeYaw.position + move.yaw());
        e.setRoll(e.getRoll() + shake.roll + meleeRoll.position + move.roll() * mirror);

        updateShoulderCamera(mc, p, e, stats != null, partial, dt);
    }

    private void updateShoulderCamera(Minecraft mc, LocalPlayer p, ViewportEvent.ComputeCameraAngles e, boolean holdingWeapon,
                                      float partial, float dt) {
        Camera cam = e.getCamera();
        boolean active = ZCombatClientConfig.SHOULDER_CAMERA.get()
                && mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK
                && (holdingWeapon || ZCombatClientConfig.SHOULDER_CAMERA_ALWAYS.get())
                && cam.getEntity() == p && !p.isSleeping() && p.getVehicle() == null;
        shoulderActive = active;
        cameraForward = Vec3.directionFromRotation(e.getPitch(), e.getYaw());
        if (!active) {
            cameraPos = cam.getPosition();
            distanceInit = false;
            return;
        }
        Entity ent = cam.getEntity();
        Vec3 eye = new Vec3(Mth.lerp(partial, ent.xo, ent.getX()), Mth.lerp(partial, ent.yo, ent.getY()) + ent.getEyeHeight(),
                Mth.lerp(partial, ent.zo, ent.getZ()));
        Vec3 fwd = cameraForward;
        Vec3 right = fwd.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1e-6 ? new Vec3(-Mth.cos(e.getYaw() * Mth.DEG_TO_RAD), 0, -Mth.sin(e.getYaw() * Mth.DEG_TO_RAD)) : right.normalize();

        float ads = WeaponClientController.INSTANCE.adsEased();
        float targetDist = Mth.lerp(ads, (float) (double) ZCombatClientConfig.CAMERA_DISTANCE.get(),
                (float) (double) ZCombatClientConfig.AIM_CAMERA_DISTANCE.get());
        if (!distanceInit) {
            distance.position = targetDist;
            distance.velocity = 0;
            distanceInit = true;
        }
        distance.target = targetDist;
        shoulderSide.target = side;
        distance.update(dt);
        shoulderSide.update(dt);

        float offset = (float) (double) ZCombatClientConfig.SHOULDER_OFFSET.get() * (1f - 0.1f * ads);
        Vec3 pivot = eye.add(0, ZCombatClientConfig.SHOULDER_HEIGHT.get(), 0).add(right.scale(offset * shoulderSide.position));
        pivot = clip(p, eye, pivot);
        Vec3 desired = pivot.subtract(fwd.scale(distance.position));
        Vec3 pos = clip(p, pivot, desired);
        cam.setPosition(pos);
        cameraPos = pos;
    }

    private static Vec3 clip(Entity entity, Vec3 from, Vec3 to) {
        Vec3 dir = to.subtract(from);
        double len = dir.length();
        if (len < 1e-4) {
            return to;
        }
        BlockHitResult hit = entity.level().clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
        if (hit.getType() == HitResult.Type.MISS) {
            return to;
        }
        double d = Math.max(0, hit.getLocation().distanceTo(from) - 0.25);
        return from.add(dir.scale(d / len));
    }

    // ------------------------------------------------------------------------------------ fov

    public void onFov(ViewportEvent.ComputeFov e) {
        if (!e.usedConfiguredFov()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        float mult = 1f;
        if (p != null && p.getMainHandItem().getItem() instanceof AbstractCombatItem item && item.stats(true) instanceof GunStats g) {
            float ads = WeaponClientController.INSTANCE.adsEased();
            // Over the shoulder the camera already moves in, so iron-sight zoom is halved there.
            float adsFov = shoulderActive ? 1f - (1f - g.adsFov) * 0.5f : g.adsFov;
            mult = Mth.lerp(ads, 1f, adsFov);
            if (g.scope) {
                float scoped = Mth.clamp((WeaponClientController.INSTANCE.ads() - 0.6f) / 0.4f, 0f, 1f);
                mult = Mth.lerp(scoped, mult, g.scopeFov);
            }
        }
        fovMultiplier = mult;
        e.setFOV(e.getFOV() * mult);
        fov = (float) e.getFOV();
    }

    // ------------------------------------------------------------------------------------ aim

    /**
     * Yaw / pitch the shot should use. In the shoulder camera the crosshair ray starts at the camera,
     * so the target point is found from there and the shot is aimed from the player's eyes at it.
     */
    public float[] aimRotation(LocalPlayer p, float partial) {
        // Shots follow the crosshair: the slow movement offsets (lean, idle sway) are part of where the player aims.
        // Fast visual effects (shake, recoil kick) are not, so they never throw shots off.
        MovementCameraEffects move = MovementCameraEffects.INSTANCE;
        float aimYaw = p.getYRot() + move.yaw();
        float aimPitch = Mth.clamp(p.getXRot() + move.pitch(), -90f, 90f);
        if (!shoulderActive || cameraPos == null) {
            return new float[]{aimYaw, aimPitch};
        }
        Vec3 from = cameraPos;
        Vec3 dir = Vec3.directionFromRotation(aimPitch, aimYaw);
        Vec3 to = from.add(dir.scale(256));
        BlockHitResult block = p.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 target = block.getType() == HitResult.Type.MISS ? to : block.getLocation();
        EntityHitResult ent = ProjectileUtil.getEntityHitResult(p.level(), p, from, target,
                new AABB(from, target).inflate(1.0), en -> en.isPickable() && !en.isSpectator() && en != p);
        if (ent != null) {
            target = ent.getLocation();
        }
        Vec3 eye = p.getEyePosition(partial);
        Vec3 d = target.subtract(eye);
        if (d.lengthSqr() < 1.0 || d.dot(dir) <= 0) {
            return new float[]{aimYaw, aimPitch};
        }
        double horiz = Math.sqrt(d.x * d.x + d.z * d.z);
        float yaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
        float pitch = (float) (-Mth.atan2(d.y, horiz) * Mth.RAD_TO_DEG);
        return new float[]{p.getYRot() + Mth.wrapDegrees(yaw - p.getYRot()), pitch};
    }

    @Nullable
    public Vec3 cameraPos() {
        return cameraPos;
    }
}
