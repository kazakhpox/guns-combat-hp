package com.example.zcombat.client.physics;

import com.example.zcombat.common.config.GunStats;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * Aim recoil: each shot queues a pitch/yaw kick that is applied to the player's real rotation
 * over a few frames (so the next bullet really goes higher). When the player stops firing,
 * a fraction ("recovery") of the accumulated climb is smoothly returned. Pulling the mouse down
 * counts as recovery, so the player can actively compensate.
 */
public final class RecoilController {
    public static final RecoilController INSTANCE = new RecoilController();
    private final RandomSource random = RandomSource.create();

    private float pendingPitch, pendingYaw;
    private float debt;
    private float recovery = 0.6f;
    private double lastShot;

    private RecoilController() {
    }

    public void onShot(GunStats g, boolean steady, boolean crouching) {
        float m = (steady ? 0.8f : 1f) * (crouching ? 0.8f : 1f);
        pendingPitch += g.recoilPitch * m * (0.85f + random.nextFloat() * 0.3f);
        pendingYaw += (random.nextFloat() * 2f - 1f) * g.recoilYaw * m;
        recovery = g.recoilRecovery;
        lastShot = com.example.zcombat.client.WeaponClientController.now();
    }

    /**
     * @param mousePitchDelta pitch change caused by the mouse this frame (positive = looking down)
     */
    public void frame(LocalPlayer p, float dt, double now, float mousePitchDelta) {
        if (mousePitchDelta > 0) {
            debt = Math.max(0, debt - mousePitchDelta);
        }
        float a = 1f - (float) Math.exp(-dt * 30f);
        float dp = pendingPitch * a;
        float dy = pendingYaw * a;
        pendingPitch -= dp;
        pendingYaw -= dy;
        debt += dp;
        float down = 0;
        if (now - lastShot > 0.14 && debt > 0.001f) {
            float r = debt * (1f - (float) Math.exp(-dt * 7f));
            debt -= r;
            down = r * recovery;
        }
        float dPitch = -dp + down;
        if (dPitch != 0 || dy != 0) {
            float newPitch = Mth.clamp(p.getXRot() + dPitch, -90f, 90f);
            float applied = newPitch - p.getXRot();
            p.setXRot(newPitch);
            p.xRotO += applied;
            p.setYRot(p.getYRot() + dy);
            p.yRotO += dy;
        }
    }

    public void reset() {
        pendingPitch = pendingYaw = debt = 0;
    }
}
