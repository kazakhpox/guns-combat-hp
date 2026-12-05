package com.example.zcombat.common.combat;

import com.example.zcombat.common.config.GunStats;
import net.minecraft.util.Mth;

/**
 * Shared accuracy formula (degrees). The server uses it for the real shot, the client for the
 * dynamic crosshair, so what the player sees matches what the server simulates.
 */
public final class SpreadModel {
    /** Horizontal speed (blocks/tick) treated as "full movement penalty"; ~ sprinting. */
    private static final float FULL_SPEED = 0.25f;

    private SpreadModel() {
    }

    public static float spread(GunStats s, boolean aiming, boolean crouching, double speed, boolean airborne, float bloom) {
        float base = aiming ? s.adsSpread : s.hipSpread;
        if (crouching) {
            base *= s.crouchFactor;
        }
        float move = Mth.clamp((float) (speed / FULL_SPEED), 0f, 1f) * s.moveSpread * (aiming ? 0.6f : 1f);
        float air = airborne ? s.airSpread : 0f;
        return base + move + air + bloom;
    }
}
