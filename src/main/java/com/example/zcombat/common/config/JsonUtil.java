package com.example.zcombat.common.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** Tiny helpers for tolerant JSON reading with defaults. */
public final class JsonUtil {
    private JsonUtil() {
    }

    public static float f(JsonObject o, String key, float def) {
        return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsFloat() : def;
    }

    public static int i(JsonObject o, String key, int def) {
        return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsInt() : def;
    }

    public static boolean b(JsonObject o, String key, boolean def) {
        return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsBoolean() : def;
    }

    public static String s(JsonObject o, String key, String def) {
        return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : def;
    }

    public static JsonObject obj(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonObject() ? o.getAsJsonObject(key) : null;
    }

    public static float[] vec3(JsonObject o, String key, float x, float y, float z) {
        if (o != null && o.has(key) && o.get(key).isJsonArray()) {
            JsonArray a = o.getAsJsonArray(key);
            if (a.size() >= 3) {
                return new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
            }
        }
        return new float[]{x, y, z};
    }
}
