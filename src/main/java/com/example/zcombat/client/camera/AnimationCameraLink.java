package com.example.zcombat.client.camera;

import com.example.zcombat.client.animation.AnimationPose;
import com.example.zcombat.client.animation.BonePose;
import com.example.zcombat.client.physics.SpringPhysics;
import com.example.zcombat.client.physics.WeaponSwayHandler;
import com.example.zcombat.common.config.MeleeStats;
import com.example.zcombat.common.config.WeaponStats;
import com.example.zcombat.common.config.ZCombatClientConfig;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Ties the camera to weapon animations, so the view moves together with the hands:
 * <ol>
 *   <li>If the playing animation has a {@code camera} bone, its rotation drives the camera directly (degrees, editor
 *   axes: +X lifts the view, +Y turns it left, +Z rolls it left). Animators can author this in Blockbench.</li>
 *   <li>Otherwise the camera follows a fraction of the weapon {@code root} bone, which carries the big moves of every
 *   animation: reload tilts, inspect turns, melee swing arcs, draws and shoves.</li>
 *   <li>Mechanical sound cues (magazine seated, slide or bolt released, pump racked...) give the camera and the weapon
 *   a short jolt at the same instant the sound plays.</li>
 * </ol>
 * Aiming down sights calms everything down so the sight picture stays usable.
 */
public final class AnimationCameraLink {
    public static final AnimationCameraLink INSTANCE = new AnimationCameraLink();

    /** Share of the root bone rotation that the camera follows (pitch, yaw, roll). */
    private static final float FOLLOW_PITCH = 0.08f, FOLLOW_YAW = 0.08f, FOLLOW_ROLL = 0.12f;
    /** Per-animation weighting of the follow: draws and inspects are kept calmer than reloads and swings. */
    private static final Map<String, Float> FOLLOW_WEIGHT = Map.of(
            "draw", 0.5f,
            "inspect", 0.45f,
            "shove", 1.2f);

    /** Camera jolt per sound cue: pitch (positive dips the view), roll (positive tilts right), weapon kick. */
    private record Jolt(float pitch, float roll, float weapon) {
    }

    private static final Map<String, Jolt> CUE_JOLTS = Map.ofEntries(
            Map.entry("mag_out", new Jolt(-0.35f, 0.4f, 0.4f)),
            Map.entry("mag_in", new Jolt(1.1f, -0.7f, 1f)),
            Map.entry("slide_release", new Jolt(0.9f, 0.3f, 0.9f)),
            Map.entry("bolt_back", new Jolt(-0.5f, 0.3f, 0.5f)),
            Map.entry("bolt_forward", new Jolt(0.8f, -0.3f, 0.8f)),
            Map.entry("pump_back", new Jolt(-0.45f, 0.2f, 0.5f)),
            Map.entry("pump_forward", new Jolt(0.8f, -0.2f, 0.8f)),
            Map.entry("shell_insert", new Jolt(0.3f, 0f, 0.35f)),
            Map.entry("cylinder_open", new Jolt(0f, -0.5f, 0.4f)),
            Map.entry("cylinder_close", new Jolt(0.5f, 0.9f, 0.7f)),
            Map.entry("belt_open", new Jolt(-0.4f, 0f, 0.4f)));

    private final SpringPhysics joltPitch = new SpringPhysics(280f, 17f);
    private final SpringPhysics joltRoll = new SpringPhysics(280f, 17f);

    private float pitch, yaw, roll;

    private AnimationCameraLink() {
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

    /** Called by the animation player when a sound cue fires. */
    public void onCue(String soundPath) {
        String key = soundPath.substring(soundPath.lastIndexOf('/') + 1);
        Jolt j = CUE_JOLTS.get(key);
        if (j == null) {
            return;
        }
        // Spring velocity impulse; the peak displacement is roughly value / omega (omega ~ 17 rad/s).
        joltPitch.impulse(j.pitch * 30f);
        joltRoll.impulse(j.roll * 30f);
        WeaponSwayHandler.INSTANCE.onMechanicalJolt(j.weapon);
    }

    /**
     * @param pose     the weapon's current animation pose (null when no weapon is held)
     * @param animName name of the animation playing on the base layer ("" if none)
     * @param ads      aiming progress 0..1
     */
    public void update(@Nullable AnimationPose pose, String animName, @Nullable WeaponStats stats, float ads, float dt) {
        joltPitch.update(dt);
        joltRoll.update(dt);
        float cfg = (float) (double) ZCombatClientConfig.ANIMATION_CAMERA.get();
        float calm = 1f - 0.7f * ads;
        float p = 0, y = 0, r = 0;
        if (pose != null && cfg > 0f) {
            BonePose cam = pose.get("camera");
            if (cam != null) {
                p = -cam.rotation[0];
                y = -cam.rotation[1];
                r = -cam.rotation[2];
            } else {
                BonePose root = pose.get("root");
                if (root != null) {
                    float w = FOLLOW_WEIGHT.getOrDefault(animName, 1f);
                    if (stats instanceof MeleeStats m) {
                        w *= m.cameraRoll / 8f; // heavier weapons drag the view further through the swing
                    }
                    // Weapon nose up (+X) lifts the view; nose left (+Y) turns it left; top rolled left (+Z) tilts left.
                    p = -root.rotation[0] * FOLLOW_PITCH * w;
                    y = -root.rotation[1] * FOLLOW_YAW * w;
                    r = -root.rotation[2] * FOLLOW_ROLL * w;
                }
            }
        }
        pitch = (p * cfg + joltPitch.position * cfgOrOne(cfg)) * calm;
        yaw = y * cfg * calm;
        roll = (r * cfg + joltRoll.position * cfgOrOne(cfg)) * calm;
    }

    private static float cfgOrOne(float cfg) {
        return Math.min(cfg, 1.5f);
    }

    public void reset() {
        joltPitch.reset();
        joltRoll.reset();
        pitch = yaw = roll = 0;
    }
}
