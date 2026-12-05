package com.example.zcombat.client.animation;

import com.example.zcombat.ZCombatMod;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Parser for Bedrock .animation.json files. Supports constant values, keyframe maps,
 * pre/post keyframes, linear / catmullrom lerp modes and "sound_effects" cues.
 * Molang expressions are not evaluated (treated as 0) except plain numbers.
 * Values are converted to editor space: rotation (-x, -y, z), position (-x, y, z).
 */
public final class AnimationParser {
    private AnimationParser() {
    }

    public static Map<String, BedrockAnimation> parse(JsonObject root) {
        Map<String, BedrockAnimation> out = new HashMap<>();
        JsonObject anims = root.getAsJsonObject("animations");
        if (anims == null) {
            return out;
        }
        for (Map.Entry<String, JsonElement> e : anims.entrySet()) {
            try {
                out.put(e.getKey(), parseOne(e.getKey(), e.getValue().getAsJsonObject()));
            } catch (Exception ex) {
                ZCombatMod.LOGGER.error("Bad animation {}", e.getKey(), ex);
            }
        }
        return out;
    }

    private static BedrockAnimation parseOne(String name, JsonObject a) {
        boolean loop = a.has("loop") && a.get("loop").isJsonPrimitive() && a.get("loop").getAsJsonPrimitive().isBoolean()
                && a.get("loop").getAsBoolean();
        float length = a.has("animation_length") ? a.get("animation_length").getAsFloat() : 0f;
        Map<String, Map<BedrockAnimation.Channel, List<Keyframe>>> bones = new HashMap<>();
        float maxTime = 0;
        if (a.has("bones")) {
            for (Map.Entry<String, JsonElement> b : a.getAsJsonObject("bones").entrySet()) {
                Map<BedrockAnimation.Channel, List<Keyframe>> channels = new EnumMap<>(BedrockAnimation.Channel.class);
                JsonObject bo = b.getValue().getAsJsonObject();
                for (BedrockAnimation.Channel ch : BedrockAnimation.Channel.values()) {
                    String key = ch.name().toLowerCase();
                    if (bo.has(key)) {
                        List<Keyframe> frames = parseChannel(bo.get(key), ch);
                        channels.put(ch, frames);
                        if (!frames.isEmpty()) {
                            maxTime = Math.max(maxTime, frames.get(frames.size() - 1).time());
                        }
                    }
                }
                bones.put(b.getKey(), channels);
            }
        }
        List<BedrockAnimation.SoundCue> sounds = new ArrayList<>();
        if (a.has("sound_effects")) {
            for (Map.Entry<String, JsonElement> s : a.getAsJsonObject("sound_effects").entrySet()) {
                float t = Float.parseFloat(s.getKey());
                List<JsonElement> effects = new ArrayList<>();
                if (s.getValue().isJsonArray()) {
                    s.getValue().getAsJsonArray().forEach(effects::add);
                } else {
                    effects.add(s.getValue());
                }
                for (JsonElement fx : effects) {
                    if (fx.isJsonObject() && fx.getAsJsonObject().has("effect")) {
                        ResourceLocation rl = ResourceLocation.tryParse(fx.getAsJsonObject().get("effect").getAsString());
                        if (rl != null) {
                            sounds.add(new BedrockAnimation.SoundCue(t, rl));
                        }
                    }
                }
            }
            sounds.sort((x, y) -> Float.compare(x.time(), y.time()));
        }
        if (length <= 0) {
            length = maxTime;
        }
        return new BedrockAnimation(name, length, loop, bones, sounds);
    }

    private static List<Keyframe> parseChannel(JsonElement el, BedrockAnimation.Channel ch) {
        List<Keyframe> frames = new ArrayList<>();
        if (el.isJsonArray() || el.isJsonPrimitive()) {
            float[] v = convert(vec(el, ch), ch);
            frames.add(new Keyframe(0f, v, v, false));
            return frames;
        }
        for (Map.Entry<String, JsonElement> k : el.getAsJsonObject().entrySet()) {
            float time = Float.parseFloat(k.getKey());
            JsonElement v = k.getValue();
            if (v.isJsonObject()) {
                JsonObject o = v.getAsJsonObject();
                float[] post = o.has("post") ? convert(vec(o.get("post"), ch), ch) : null;
                float[] pre = o.has("pre") ? convert(vec(o.get("pre"), ch), ch) : post;
                if (post == null) {
                    post = pre != null ? pre : new float[3];
                }
                if (pre == null) {
                    pre = post;
                }
                boolean cr = o.has("lerp_mode") && "catmullrom".equals(o.get("lerp_mode").getAsString());
                frames.add(new Keyframe(time, pre, post, cr));
            } else {
                float[] f = convert(vec(v, ch), ch);
                frames.add(new Keyframe(time, f, f, false));
            }
        }
        frames.sort((x, y) -> Float.compare(x.time(), y.time()));
        return frames;
    }

    private static float[] vec(JsonElement el, BedrockAnimation.Channel ch) {
        float def = ch == BedrockAnimation.Channel.SCALE ? 1f : 0f;
        if (el.isJsonArray()) {
            JsonArray a = el.getAsJsonArray();
            return new float[]{num(a.get(0), def), num(a.size() > 1 ? a.get(1) : a.get(0), def), num(a.size() > 2 ? a.get(2) : a.get(0), def)};
        }
        float v = num(el, def);
        return new float[]{v, v, v};
    }

    private static float num(JsonElement e, float def) {
        try {
            return e.getAsFloat();
        } catch (Exception ex) {
            return def; // molang expressions are not supported
        }
    }

    private static float[] convert(float[] v, BedrockAnimation.Channel ch) {
        return switch (ch) {
            case ROTATION -> new float[]{-v[0], -v[1], v[2]};
            case POSITION -> new float[]{-v[0], v[1], v[2]};
            case SCALE -> v;
        };
    }
}
