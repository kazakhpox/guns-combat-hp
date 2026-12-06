package com.example.zcombat.client.animation;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Plays one animation at a time on a layer, time-based (seconds, frame-rate independent),
 * with a short cross-fade from the previous pose and sound cue playback.
 */
public final class AnimationPlayer {
    private static final float FADE = 0.12f;

    @Nullable
    private BedrockAnimation current;
    private double startTime;
    private float speed = 1f;
    private float lastSampleTime = -1f;
    private AnimationPose lastPose;
    private AnimationPose fadeFrom;
    private double fadeStart;
    private boolean playSounds = true;
    /** Notified with the sound id of every cue that fires (camera / weapon jolts hook in here). */
    @Nullable
    private Consumer<ResourceLocation> cueListener;

    /**
     * @param duration  seconds the whole animation should take (scales speed); <= 0 keeps native speed
     * @param elapsed   seconds already elapsed (to sync with a server-side timer)
     */
    public void play(@Nullable BedrockAnimation anim, double now, float duration, float elapsed) {
        fadeFrom = lastPose;
        fadeStart = now;
        current = anim;
        if (anim == null) {
            return;
        }
        speed = duration > 0 && anim.length > 0 ? anim.length / duration : 1f;
        startTime = now - elapsed;
        lastSampleTime = elapsed * speed - 1e-4f;
        playSounds = true;
    }

    public void stop(double now) {
        fadeFrom = lastPose;
        fadeStart = now;
        current = null;
    }

    public boolean isPlaying(double now) {
        return current != null && (current.loop || animTime(now) < current.length);
    }

    public boolean isPlaying(String name, double now) {
        return isPlaying(now) && current.name.equals(name);
    }

    @Nullable
    public String currentName() {
        return current != null ? current.name : null;
    }

    public double startTime() {
        return startTime;
    }

    /** Remaining time of the current animation in real seconds. */
    public double remaining(double now) {
        if (current == null) {
            return 0;
        }
        return Math.max(0, (current.length - animTime(now)) / speed);
    }

    private float animTime(double now) {
        return (float) ((now - startTime) * speed);
    }

    public void setCueListener(@Nullable Consumer<ResourceLocation> listener) {
        this.cueListener = listener;
    }

    public void setPlaySounds(boolean playSounds) {
        this.playSounds = playSounds;
    }

    /** Samples the layer, firing any sound cues crossed since the last sample. */
    public AnimationPose sample(double now) {
        AnimationPose pose = new AnimationPose();
        if (current != null) {
            float t = animTime(now);
            if (current.loop && current.length > 0) {
                t = t % current.length;
            }
            if (t >= current.length && !current.loop) {
                current.sample(current.length, pose, 1f);
                fadeFrom = pose;
                fadeStart = now;
                current = null;
            } else {
                current.sample(t, pose, 1f);
                if (playSounds) {
                    fireSounds(lastSampleTime, t);
                }
                lastSampleTime = t;
            }
        }
        if (fadeFrom != null) {
            float w = (float) ((now - fadeStart) / FADE);
            if (w >= 1f) {
                fadeFrom = null;
            } else {
                AnimationPose blended = new AnimationPose();
                blended.add(fadeFrom, 1f - w);
                blended.add(pose, w);
                pose = blended;
            }
        }
        lastPose = pose;
        return pose;
    }

    private void fireSounds(float from, float to) {
        if (current == null || current.sounds.isEmpty() || to < from) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        for (BedrockAnimation.SoundCue cue : current.sounds) {
            if (cue.time() > from && cue.time() <= to) {
                if (cueListener != null) {
                    cueListener.accept(cue.sound());
                }
                SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(cue.sound());
                if (sound != null) {
                    mc.level.playLocalSound(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ(), sound, SoundSource.PLAYERS,
                            0.8f, 0.95f + mc.level.random.nextFloat() * 0.1f, false);
                }
            }
        }
    }
}
