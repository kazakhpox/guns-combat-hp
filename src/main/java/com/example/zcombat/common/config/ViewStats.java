package com.example.zcombat.common.config;

import com.google.gson.JsonObject;

import static com.example.zcombat.common.config.JsonUtil.*;

/**
 * Client presentation parameters of a weapon (parsed on both sides, used only by the client).
 * Distances are in blocks in camera space (x right, y up, -z forward); angles in degrees.
 */
public final class ViewStats {
    public final float[] hipOffset;
    public final float[] hipRotation;
    public final float[] sprintOffset;
    public final float[] sprintRotation;
    public final float fpScale;
    public final float adsDepth;
    public final float tpScale;
    public final float guiScale;
    public final float swayAmount;
    public final float bobAmount;
    /** First person: arms point from the hand back to the shoulder instead of following the weapon bone (melee). */
    public final boolean armIk;

    public ViewStats(JsonObject o, boolean melee) {
        hipOffset = vec3(o, "hip_offset", melee ? 0.32f : 0.2f, melee ? -0.42f : -0.22f, melee ? -0.62f : -0.55f);
        hipRotation = vec3(o, "hip_rotation", melee ? -25f : 0f, melee ? -8f : 2f, 0f);
        sprintOffset = vec3(o, "sprint_offset", 0.05f, -0.05f, 0.05f);
        sprintRotation = vec3(o, "sprint_rotation", -12f, 35f, 18f);
        fpScale = f(o, "fp_scale", 0.6f);
        adsDepth = f(o, "ads_depth", 0.32f);
        tpScale = f(o, "tp_scale", 0.55f);
        guiScale = f(o, "gui_scale", 1.0f);
        swayAmount = f(o, "sway", 1.0f);
        bobAmount = f(o, "bob", 1.0f);
        armIk = b(o, "arm_ik", melee);
    }
}
