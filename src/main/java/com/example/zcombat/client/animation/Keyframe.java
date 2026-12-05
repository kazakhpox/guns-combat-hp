package com.example.zcombat.client.animation;

/** One Bedrock keyframe: value before ("pre") and after ("post") the time, plus interpolation. */
public record Keyframe(float time, float[] pre, float[] post, boolean catmullRom) {
}
