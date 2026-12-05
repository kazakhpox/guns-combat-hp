package com.example.zcombat.client.animation;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/** Sampled transforms for every animated bone. */
public final class AnimationPose {
    private final Map<String, BonePose> bones = new HashMap<>();

    @Nullable
    public BonePose get(String bone) {
        return bones.get(bone);
    }

    public BonePose getOrCreate(String bone) {
        return bones.computeIfAbsent(bone, b -> new BonePose());
    }

    public void add(@Nullable AnimationPose other, float weight) {
        if (other == null || weight <= 0f) {
            return;
        }
        other.bones.forEach((name, pose) -> getOrCreate(name).add(pose, weight));
    }

    public boolean isEmpty() {
        return bones.isEmpty();
    }
}
