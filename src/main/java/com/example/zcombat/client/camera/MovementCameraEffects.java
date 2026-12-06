package com.example.zcombat.client.camera;

import com.example.zcombat.client.physics.SpringPhysics;
import com.example.zcombat.common.config.ZCombatClientConfig;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;

/**
 * Camera motion driven by ordinary movement, independent of weapons. All effects are angular offsets added on top of
 * the player's view rotation; the weapon code reads {@link #pitch()} / {@link #yaw()} so shots still land on the
 * crosshair.
 * <ul>
 *   <li><b>Strafe roll</b>: the head leans into sideways movement.</li>
 *   <li><b>Turn roll</b>: the camera banks into fast mouse turns (soft-saturated angular velocity).</li>
 *   <li><b>Forward lean</b>: the view dips slightly while moving forward and lifts when backing off.</li>
 *   <li><b>Vertical pitch</b>: while airborne, the view lifts when rising and dips when falling.</li>
 *   <li><b>Idle sway</b>: a slow breathing drift that fades in when the player stands still.</li>
 * </ul>
 * Every movement mode (walking, sprinting, swimming, elytra, creative flight, mounts, vehicles) has its own profile, and
 * profiles blend smoothly when the mode changes. Everything runs per frame with {@code dt} and critically damped springs,
 * so it is frame-rate independent.
 */
public final class MovementCameraEffects {
    public static final MovementCameraEffects INSTANCE = new MovementCameraEffects();

    /**
     * Gains per movement mode. Velocities are in blocks per tick. {@code strafe}, {@code forward} and {@code vertical}
     * are degrees per block/tick; {@code bank} is the maximum turn roll in degrees, reached around {@code bankRate}
     * degrees per second of yaw.
     */
    private record Profile(float strafe, float forward, float vertical, float bank, float bankRate) {
        // Typical speeds: walk 0.22, sprint 0.28, swim 0.2, creative flight 0.5-1, horse up to 0.7, elytra 1-2.
        static final Profile WALK = new Profile(5.5f, 2.8f, 2.2f, 1.6f, 240f);
        static final Profile SPRINT = new Profile(6f, 3.5f, 2.2f, 2.0f, 240f);
        static final Profile SWIM = new Profile(11f, 6f, 6f, 2.8f, 200f);
        static final Profile ELYTRA = new Profile(-2.5f, 0.3f, 1.5f, 7f, 120f);
        static final Profile CREATIVE_FLIGHT = new Profile(3f, 1.2f, 1f, 1.6f, 240f);
        static final Profile MOUNT = new Profile(6f, 1.2f, 2.5f, 2.5f, 220f);
        static final Profile VEHICLE = new Profile(1.5f, 0.6f, 3f, 1.2f, 240f);
    }

    private static final float PROFILE_BLEND_TIME = 0.3f;
    private static final float VERTICAL_DEADZONE = 0.08f;
    private static final float IDLE_DELAY = 1.2f;
    private static final float IDLE_FADE_IN = 2.0f;
    private static final float IDLE_FADE_OUT = 0.2f;

    // current blended profile
    private float strafeGain = Profile.WALK.strafe;
    private float forwardGain = Profile.WALK.forward;
    private float verticalGain = Profile.WALK.vertical;
    private float bankMax = Profile.WALK.bank;
    private float bankRate = Profile.WALK.bankRate;

    private final SpringPhysics strafeRoll = SpringPhysics.critical(70f);
    private final SpringPhysics turnRoll = SpringPhysics.critical(90f);
    private final SpringPhysics forwardPitch = SpringPhysics.critical(40f);
    private final SpringPhysics verticalPitch = SpringPhysics.critical(25f);

    private float filteredYawRate;
    private float lastViewYaw, lastViewPitch;
    private boolean initialized;
    private double time;
    private double lastActivity;
    private float idle;

    private float pitch, yaw, roll;

    private MovementCameraEffects() {
    }

    /** Something happened (a shot, a swing, a reload): the idle sway fades out. */
    public void notifyAction() {
        lastActivity = time;
    }

    public float pitch() {
        return pitch;
    }

    public float yaw() {
        return yaw;
    }

    public float roll() {
        return roll;
    }

    public void reset() {
        initialized = false;
        strafeRoll.reset();
        turnRoll.reset();
        forwardPitch.reset();
        verticalPitch.reset();
        filteredYawRate = 0;
        idle = 0;
        pitch = yaw = roll = 0;
    }

    /**
     * @param ads aiming progress 0..1; aiming steadies the camera so the sight picture stays calm
     * @param enabled whether the effects should currently show (config and perspective); when false they ease out
     */
    public void update(LocalPlayer player, float partial, float dt, float ads, boolean enabled) {
        time += dt;
        Entity mover = player.getVehicle() != null ? player.getVehicle() : player;
        blendProfile(selectProfile(player), dt);

        // Real displacement over the last tick, in the player's local frame (x = right, z = forward).
        double vx = mover.getX() - mover.xo, vy = mover.getY() - mover.yo, vz = mover.getZ() - mover.zo;
        float viewYaw = player.getViewYRot(partial);
        float viewPitch = player.getViewXRot(partial);
        float yawRad = viewYaw * Mth.DEG_TO_RAD;
        float fwdX = -Mth.sin(yawRad), fwdZ = Mth.cos(yawRad);
        float forward = (float) (vx * fwdX + vz * fwdZ);
        float right = (float) (vx * -fwdZ + vz * fwdX);
        // Stepping up blocks and stairs is not a jump: vertical motion only counts off the ground or in fluid/air travel.
        boolean freeVertical = !mover.onGround() || player.isInWater() || player.isFallFlying() || player.getAbilities().flying;
        float vertical = freeVertical ? softDeadzone((float) vy, VERTICAL_DEADZONE) : 0f;

        // Turn rate from the view rotation, low-pass filtered so single mouse jitters do not roll the camera.
        float yawDelta = initialized ? Mth.wrapDegrees(viewYaw - lastViewYaw) : 0f;
        float pitchDelta = initialized ? viewPitch - lastViewPitch : 0f;
        if (Math.abs(yawDelta) > 90f) {
            yawDelta = 0f; // teleport / respawn / perspective change
        }
        lastViewYaw = viewYaw;
        lastViewPitch = viewPitch;
        initialized = true;
        float rate = dt > 1e-4f ? yawDelta / dt : 0f;
        filteredYawRate += (rate - filteredYawRate) * (1f - (float) Math.exp(-dt / 0.08f));

        float on = enabled ? 1f : 0f;
        float steadyAngles = 1f - 0.8f * ads;
        float steadyRoll = 1f - 0.5f * ads;
        float cfgStrafe = (float) (double) ZCombatClientConfig.STRAFE_ROLL.get();
        float cfgTurn = (float) (double) ZCombatClientConfig.TURN_ROLL.get();
        float cfgPitch = (float) (double) ZCombatClientConfig.MOVEMENT_PITCH.get();

        strafeRoll.target = Mth.clamp(right * strafeGain, -6f, 6f) * cfgStrafe * steadyRoll * on;
        turnRoll.target = bankMax * (float) Math.tanh(filteredYawRate / bankRate) * cfgTurn * steadyRoll * on;
        forwardPitch.target = Mth.clamp(forward * forwardGain, -4f, 4f) * cfgPitch * steadyAngles * on;
        verticalPitch.target = Mth.clamp(-vertical * verticalGain, -6f, 6f) * cfgPitch * steadyAngles * on;
        strafeRoll.update(dt);
        turnRoll.update(dt);
        forwardPitch.update(dt);
        verticalPitch.update(dt);

        // Idle sway: any movement, look or action restarts the delay.
        boolean active = Math.abs(forward) + Math.abs(right) + Math.abs(vy) > 0.003 || Math.abs(yawDelta) + Math.abs(pitchDelta) > 0.05f;
        if (active) {
            lastActivity = time;
        }
        float idleTarget = enabled && time - lastActivity > IDLE_DELAY ? 1f : 0f;
        float tau = idleTarget > idle ? IDLE_FADE_IN : IDLE_FADE_OUT;
        idle += (idleTarget - idle) * (1f - (float) Math.exp(-dt / tau));
        float sway = idle * idle * (3f - 2f * idle) * (float) (double) ZCombatClientConfig.IDLE_SWAY.get() * (1f - 0.5f * ads);
        float swayPitch = (float) (0.22 * Math.sin(time * 1.32 + 0.4) + 0.12 * Math.sin(time * 2.33 + 1.9) + 0.08 * Math.sin(time * 0.81 + 4.2));
        float swayYaw = (float) (0.30 * Math.sin(time * 1.07 + 2.6) + 0.14 * Math.sin(time * 1.83 + 0.7) + 0.10 * Math.sin(time * 0.69 + 5.1));

        pitch = forwardPitch.position + verticalPitch.position + swayPitch * sway;
        yaw = swayYaw * sway;
        roll = strafeRoll.position + turnRoll.position;
    }

    private static Profile selectProfile(LocalPlayer p) {
        Entity vehicle = p.getVehicle();
        if (vehicle instanceof Boat || vehicle instanceof AbstractMinecart) {
            return Profile.VEHICLE;
        }
        if (vehicle instanceof Animal || vehicle != null) {
            return Profile.MOUNT;
        }
        if (p.isFallFlying()) {
            return Profile.ELYTRA;
        }
        if (p.isSwimming() || p.isInWater() && !p.onGround()) {
            return Profile.SWIM;
        }
        if (p.getAbilities().flying) {
            return Profile.CREATIVE_FLIGHT;
        }
        return p.isSprinting() ? Profile.SPRINT : Profile.WALK;
    }

    private void blendProfile(Profile t, float dt) {
        float k = 1f - (float) Math.exp(-dt / PROFILE_BLEND_TIME);
        strafeGain += (t.strafe - strafeGain) * k;
        forwardGain += (t.forward - forwardGain) * k;
        verticalGain += (t.vertical - verticalGain) * k;
        bankMax += (t.bank - bankMax) * k;
        bankRate += (t.bankRate - bankRate) * k;
    }

    /** Zero inside the deadzone, continuous outside it (no jump at the edge). */
    private static float softDeadzone(float v, float zone) {
        float a = Math.abs(v) - zone;
        return a <= 0 ? 0f : Math.copySign(a, v);
    }
}
