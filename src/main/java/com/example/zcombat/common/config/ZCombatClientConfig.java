package com.example.zcombat.common.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** Client-only preferences (camera feel, HUD). Lives in common so it can be registered from the mod constructor. */
public final class ZCombatClientConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue SHOULDER_CAMERA;
    public static final ForgeConfigSpec.BooleanValue SHOULDER_CAMERA_ALWAYS;
    public static final ForgeConfigSpec.DoubleValue SHOULDER_OFFSET;
    public static final ForgeConfigSpec.DoubleValue SHOULDER_HEIGHT;
    public static final ForgeConfigSpec.DoubleValue CAMERA_DISTANCE;
    public static final ForgeConfigSpec.DoubleValue AIM_CAMERA_DISTANCE;
    public static final ForgeConfigSpec.DoubleValue CAMERA_SHAKE;
    public static final ForgeConfigSpec.DoubleValue ANIMATION_CAMERA;
    public static final ForgeConfigSpec.BooleanValue MOVEMENT_CAMERA;
    public static final ForgeConfigSpec.BooleanValue MOVEMENT_CAMERA_THIRD_PERSON;
    public static final ForgeConfigSpec.DoubleValue STRAFE_ROLL;
    public static final ForgeConfigSpec.DoubleValue TURN_ROLL;
    public static final ForgeConfigSpec.DoubleValue MOVEMENT_PITCH;
    public static final ForgeConfigSpec.DoubleValue IDLE_SWAY;
    public static final ForgeConfigSpec.DoubleValue WEAPON_SWAY;
    public static final ForgeConfigSpec.DoubleValue HEAD_BOB;
    public static final ForgeConfigSpec.DoubleValue ADS_SENSITIVITY;
    public static final ForgeConfigSpec.BooleanValue DYNAMIC_CROSSHAIR;
    public static final ForgeConfigSpec.BooleanValue HITMARKERS;
    public static final ForgeConfigSpec.BooleanValue LANDING_DIP;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.push("camera");
        SHOULDER_CAMERA = b.comment("Over-the-shoulder third-person camera while holding a Z-Combat weapon").define("shoulderCamera", true);
        SHOULDER_CAMERA_ALWAYS = b.comment("Use the shoulder camera in third person even without a weapon").define("shoulderCameraAlways", false);
        SHOULDER_OFFSET = b.comment("Sideways shoulder offset in blocks").defineInRange("shoulderOffset", 0.75, 0.0, 2.0);
        SHOULDER_HEIGHT = b.comment("Extra camera height in blocks").defineInRange("shoulderHeight", 0.15, -1.0, 1.0);
        CAMERA_DISTANCE = b.comment("Third-person camera distance").defineInRange("cameraDistance", 2.8, 1.0, 6.0);
        AIM_CAMERA_DISTANCE = b.comment("Third-person camera distance while aiming").defineInRange("aimCameraDistance", 2.0, 0.5, 6.0);
        CAMERA_SHAKE = b.comment("Camera shake intensity (0 disables)").defineInRange("cameraShake", 1.0, 0.0, 3.0);
        ANIMATION_CAMERA = b.comment("How much the camera follows weapon animations: reloads, inspects, melee swings, bolt and pump jolts (0 disables)")
                .defineInRange("animationCamera", 1.0, 0.0, 3.0);
        HEAD_BOB = b.comment("Procedural weapon bob intensity").defineInRange("headBob", 1.0, 0.0, 3.0);
        LANDING_DIP = b.comment("Camera dip when landing from a jump/fall").define("landingDip", true);
        b.pop();
        b.comment("Camera motion from ordinary movement (works with and without weapons)").push("movement");
        MOVEMENT_CAMERA = b.comment("Enable movement camera effects").define("enabled", true);
        MOVEMENT_CAMERA_THIRD_PERSON = b.comment("Also apply them in third person").define("thirdPerson", true);
        STRAFE_ROLL = b.comment("Roll into sideways movement (multiplier)").defineInRange("strafeRoll", 1.0, 0.0, 3.0);
        TURN_ROLL = b.comment("Roll into mouse turns (multiplier)").defineInRange("turnRoll", 1.0, 0.0, 3.0);
        MOVEMENT_PITCH = b.comment("Pitch lean from forward and vertical speed (multiplier)").defineInRange("movementPitch", 1.0, 0.0, 3.0);
        IDLE_SWAY = b.comment("Slow breathing sway while standing still (multiplier)").defineInRange("idleSway", 1.0, 0.0, 3.0);
        b.pop();
        b.push("weapons");
        WEAPON_SWAY = b.comment("Weapon sway / inertia intensity").defineInRange("weaponSway", 1.0, 0.0, 3.0);
        ADS_SENSITIVITY = b.comment("Mouse sensitivity multiplier while aiming (scaled further by zoom)").defineInRange("adsSensitivity", 1.0, 0.1, 2.0);
        b.pop();
        b.push("hud");
        DYNAMIC_CROSSHAIR = b.comment("Replace the vanilla crosshair with a spread-aware crosshair while holding a gun").define("dynamicCrosshair", true);
        HITMARKERS = b.comment("Show hit markers").define("hitmarkers", true);
        b.pop();
        SPEC = b.build();
    }

    private ZCombatClientConfig() {
    }
}
