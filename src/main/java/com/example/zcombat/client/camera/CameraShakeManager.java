package com.example.zcombat.client.camera;

import net.minecraft.util.Mth;

/**
 * Trauma-based camera shake: events add "trauma" (0..1) which decays over time; the shake
 * amplitude is trauma^2, sampled from smooth layered noise so it never jitters with the frame rate.
 */
public final class CameraShakeManager {
    public static final CameraShakeManager INSTANCE = new CameraShakeManager();
    private static final float MAX_YAW = 2.2f, MAX_PITCH = 2.2f, MAX_ROLL = 3.5f;

    private float trauma;
    private float time;
    public float yaw, pitch, roll;

    private CameraShakeManager() {
    }

    public void addTrauma(float amount) {
        trauma = Mth.clamp(trauma + amount, 0f, 1f);
    }

    public void frame(float dt) {
        time += dt;
        trauma = Math.max(0f, trauma - dt * 1.7f);
        float s = trauma * trauma;
        yaw = MAX_YAW * s * noise(time * 23f, 1.3f);
        pitch = MAX_PITCH * s * noise(time * 21f, 7.1f);
        roll = MAX_ROLL * s * noise(time * 17f, 3.7f);
    }

    private static float noise(float t, float seed) {
        return (Mth.sin(t + seed) * 0.5f + Mth.sin(t * 1.93f + seed * 2.1f) * 0.3f + Mth.sin(t * 3.71f + seed * 0.7f) * 0.2f);
    }
}
