package com.example.zcombat.client.physics;

import com.example.zcombat.common.config.GunStats;
import com.example.zcombat.common.config.ViewStats;
import com.example.zcombat.client.camera.MovementCameraEffects;
import com.example.zcombat.common.config.ZCombatClientConfig;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * First-person weapon motion built from damped springs:
 * inertia when turning (sway), lag when strafing / jumping, landing impact, walk bob and the
 * visual recoil kick. Everything is time-based and therefore independent of the frame rate.
 * Outputs are camera-space offsets: rotation in degrees (pitch, yaw, roll) and translation in blocks.
 */
public final class WeaponSwayHandler {
    public static final WeaponSwayHandler INSTANCE = new WeaponSwayHandler();
    private final RandomSource random = RandomSource.create();

    private final SpringPhysics.Vec swayRot = new SpringPhysics.Vec(110f, 15f);
    private final SpringPhysics.Vec swayPos = new SpringPhysics.Vec(140f, 18f);
    private final SpringPhysics.Vec kickRot = new SpringPhysics.Vec(380f, 26f);
    private final SpringPhysics.Vec kickPos = new SpringPhysics.Vec(520f, 34f);
    private final SpringPhysics landing = new SpringPhysics(160f, 13f);

    private float lastYaw, lastPitch;
    private boolean wasOnGround = true;
    private double lastVelY;
    private boolean initialized;

    public final float[] rot = new float[3];
    public final float[] pos = new float[3];
    /** Landing / jump vertical spring displacement, also used by the camera. */
    public float landingOffset;

    private WeaponSwayHandler() {
    }

    public void frame(LocalPlayer p, float dt, float partial, float ads, float sprint, ViewStats view) {
        float yaw = p.getYRot(), pitch = p.getXRot();
        if (!initialized) {
            lastYaw = yaw;
            lastPitch = pitch;
            initialized = true;
        }
        float dYaw = Mth.wrapDegrees(yaw - lastYaw);
        float dPitch = pitch - lastPitch;
        lastYaw = yaw;
        lastPitch = pitch;
        float swayCfg = (float) (double) ZCombatClientConfig.WEAPON_SWAY.get() * view.swayAmount;
        float steady = 1f - 0.8f * ads;
        float inv = dt > 1e-4f ? 1f / dt : 0f;
        float yawVel = Mth.clamp(dYaw * inv, -720f, 720f);
        float pitchVel = Mth.clamp(dPitch * inv, -720f, 720f);

        // Turning: the weapon lags behind the view (inertia).
        float k = swayCfg * steady;
        swayRot.x.target = Mth.clamp(pitchVel * 0.012f, -7f, 7f) * k;
        swayRot.y.target = Mth.clamp(yawVel * 0.014f, -9f, 9f) * k;
        float roll = Mth.clamp(-yawVel * 0.01f, -7f, 7f) * k;

        // Moving: local velocity in view space.
        Vec3 v = p.getDeltaMovement();
        float yawRad = yaw * Mth.DEG_TO_RAD;
        double fx = -Mth.sin(yawRad), fz = Mth.cos(yawRad);
        double rx = -fz, rz = fx;
        float forward = (float) (v.x * fx + v.z * fz);
        float strafe = (float) (v.x * rx + v.z * rz);
        swayPos.x.target = -strafe * 0.18f * k;
        swayPos.y.target = (float) Mth.clamp(-v.y * 0.05f, -0.04f, 0.04f) * k;
        swayPos.z.target = forward * 0.12f * k;
        // The weapon leans with the movement camera (strafe and turn roll), a little further than the head,
        // so the hands and the view tilt together instead of fighting each other.
        swayRot.z.target = roll + MovementCameraEffects.INSTANCE.roll() * 1.5f * swayCfg;

        // Jump / landing impulses.
        boolean onGround = p.onGround();
        if (onGround && !wasOnGround && lastVelY < -0.1) {
            landing.impulse((float) Math.max(-1.6, lastVelY * 2.4));
        } else if (!onGround && wasOnGround && v.y > 0.05) {
            landing.impulse(0.5f);
        }
        wasOnGround = onGround;
        lastVelY = v.y;

        swayRot.update(dt);
        swayPos.update(dt);
        kickRot.update(dt);
        kickPos.update(dt);
        landing.update(dt);
        landingOffset = landing.position;

        // Walk bob (in sync with vanilla walk distance).
        float walk = Mth.lerp(partial, p.walkDistO, p.walkDist);
        float bob = Mth.lerp(partial, p.oBob, p.bob) * (float) (double) ZCombatClientConfig.HEAD_BOB.get() * view.bobAmount;
        bob *= (1f - 0.85f * ads) * (1f + 0.7f * sprint);
        float phase = walk * Mth.PI;
        float bobX = Mth.sin(phase) * bob * 0.35f;
        float bobY = -Math.abs(Mth.cos(phase)) * bob * 0.45f;
        float bobRoll = Mth.sin(phase) * bob * 25f;
        float bobPitch = Math.abs(Mth.cos(phase - 0.2f)) * bob * 15f;

        rot[0] = swayRot.x.position + kickRot.x.position + bobPitch;
        rot[1] = swayRot.y.position + kickRot.y.position;
        rot[2] = swayRot.z.position + kickRot.z.position + bobRoll;
        pos[0] = swayPos.x.position + kickPos.x.position + bobX;
        pos[1] = swayPos.y.position + kickPos.y.position + bobY + landing.position * 0.05f * steady;
        pos[2] = swayPos.z.position + kickPos.z.position;
    }

    /** Visual kick of the weapon model (the aim itself is moved by {@link RecoilController}). */
    public void onShot(GunStats g, boolean steady) {
        float s = g.visualKick * (steady ? 0.55f : 1f);
        kickPos.impulse((random.nextFloat() - 0.5f) * 0.05f * s, 0.03f * s, 0.75f * s);
        kickRot.impulse(110f * s, (random.nextFloat() - 0.5f) * 40f * s, (random.nextFloat() - 0.5f) * 70f * s);
    }

    /** A mechanical action in an animation (magazine seated, bolt closed...) jolts the weapon with the camera. */
    public void onMechanicalJolt(float strength) {
        kickPos.impulse(0f, -0.02f * strength, 0.25f * strength);
        kickRot.impulse(-45f * strength, (random.nextFloat() - 0.5f) * 20f * strength, (random.nextFloat() - 0.5f) * 30f * strength);
    }

    public void onShove() {
        kickPos.impulse(0f, 0f, -1.4f);
        kickRot.impulse(-60f, 30f, -40f);
    }

    public void reset() {
        swayRot.reset();
        swayPos.reset();
        kickRot.reset();
        kickPos.reset();
        landing.reset();
        initialized = false;
    }
}
