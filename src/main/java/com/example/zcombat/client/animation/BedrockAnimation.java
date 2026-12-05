package com.example.zcombat.client.animation;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.Map;

/**
 * A single animation from a Bedrock .animation.json.
 * Channels hold editor-space values: rotation in degrees, position in pixels, scale.
 */
public final class BedrockAnimation {
    public enum Channel {ROTATION, POSITION, SCALE}

    public record SoundCue(float time, ResourceLocation sound) {
    }

    public final String name;
    public final float length;
    public final boolean loop;
    /** bone -> channel -> keyframes (sorted by time) */
    final Map<String, Map<Channel, List<Keyframe>>> bones;
    public final List<SoundCue> sounds;

    BedrockAnimation(String name, float length, boolean loop, Map<String, Map<Channel, List<Keyframe>>> bones, List<SoundCue> sounds) {
        this.name = name;
        this.length = length;
        this.loop = loop;
        this.bones = bones;
        this.sounds = sounds;
    }

    /** Samples every bone at {@code time} seconds into {@code out} (added with {@code weight}). */
    public void sample(float time, AnimationPose out, float weight) {
        for (Map.Entry<String, Map<Channel, List<Keyframe>>> e : bones.entrySet()) {
            BonePose pose = new BonePose();
            for (Map.Entry<Channel, List<Keyframe>> ch : e.getValue().entrySet()) {
                float[] v = interpolate(ch.getValue(), time);
                switch (ch.getKey()) {
                    case ROTATION -> System.arraycopy(v, 0, pose.rotation, 0, 3);
                    case POSITION -> System.arraycopy(v, 0, pose.position, 0, 3);
                    case SCALE -> System.arraycopy(v, 0, pose.scale, 0, 3);
                }
            }
            out.getOrCreate(e.getKey()).add(pose, weight);
        }
    }

    static float[] interpolate(List<Keyframe> frames, float t) {
        if (frames.isEmpty()) {
            return new float[3];
        }
        Keyframe first = frames.get(0);
        if (t <= first.time()) {
            return first.pre().clone();
        }
        Keyframe last = frames.get(frames.size() - 1);
        if (t >= last.time()) {
            return last.post().clone();
        }
        int i = 0;
        while (i < frames.size() - 2 && frames.get(i + 1).time() <= t) {
            i++;
        }
        Keyframe a = frames.get(i), b = frames.get(i + 1);
        float span = b.time() - a.time();
        float f = span <= 0 ? 1f : (t - a.time()) / span;
        float[] out = new float[3];
        if (a.catmullRom() || b.catmullRom()) {
            float[] p0 = i > 0 ? frames.get(i - 1).post() : a.post();
            float[] p3 = i + 2 < frames.size() ? frames.get(i + 2).pre() : b.pre();
            for (int k = 0; k < 3; k++) {
                out[k] = catmullRom(f, p0[k], a.post()[k], b.pre()[k], p3[k]);
            }
        } else {
            for (int k = 0; k < 3; k++) {
                out[k] = Mth.lerp(f, a.post()[k], b.pre()[k]);
            }
        }
        return out;
    }

    static float catmullRom(float t, float p0, float p1, float p2, float p3) {
        float t2 = t * t, t3 = t2 * t;
        return 0.5f * ((2f * p1) + (-p0 + p2) * t + (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 + (-p0 + 3f * p1 - 3f * p2 + p3) * t3);
    }
}
