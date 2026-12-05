package com.example.zcombat.client.animation;

/** Additive transform for one bone: position (px), rotation (deg), scale (multiplier). Editor space. */
public final class BonePose {
    public final float[] position = new float[3];
    public final float[] rotation = new float[3];
    public final float[] scale = {1, 1, 1};
    public boolean hidden;

    public void add(BonePose o, float weight) {
        for (int i = 0; i < 3; i++) {
            position[i] += o.position[i] * weight;
            rotation[i] += o.rotation[i] * weight;
            scale[i] *= 1f + (o.scale[i] - 1f) * weight;
        }
        hidden |= o.hidden && weight > 0.5f;
    }
}
