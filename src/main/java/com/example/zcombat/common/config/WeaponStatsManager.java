package com.example.zcombat.common.config;

import com.example.zcombat.ZCombatMod;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Loads weapon parameters from datapacks (data/&lt;namespace&gt;/weapons/&lt;item&gt;.json).
 * The server copy is authoritative; clients receive a copy through S2CSyncWeaponStatsPacket,
 * so a datapack can rebalance every weapon without touching the client.
 */
public final class WeaponStatsManager extends SimpleJsonResourceReloadListener {
    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "weapons";

    private static volatile Map<ResourceLocation, WeaponStats> server = Collections.emptyMap();
    private static volatile Map<ResourceLocation, WeaponStats> client = Collections.emptyMap();
    private static volatile Map<ResourceLocation, String> serverRaw = Collections.emptyMap();

    public WeaponStatsManager() {
        super(GSON, DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, WeaponStats> parsed = new HashMap<>();
        Map<ResourceLocation, String> raw = new HashMap<>();
        files.forEach((id, json) -> {
            try {
                JsonObject o = json.getAsJsonObject();
                parsed.put(id, WeaponStats.parse(id, o));
                raw.put(id, json.toString());
            } catch (Exception e) {
                ZCombatMod.LOGGER.error("Failed to parse weapon stats {}", id, e);
            }
        });
        server = parsed;
        serverRaw = raw;
        ZCombatMod.LOGGER.info("Loaded {} weapon definitions", parsed.size());
    }

    public static Map<ResourceLocation, String> serverRaw() {
        return serverRaw;
    }

    /** Called on the client when the server sends its definitions. */
    public static void acceptClient(Map<ResourceLocation, String> raw) {
        Map<ResourceLocation, WeaponStats> parsed = new HashMap<>();
        raw.forEach((id, json) -> {
            try {
                parsed.put(id, WeaponStats.parse(id, JsonParser.parseString(json).getAsJsonObject()));
            } catch (Exception e) {
                ZCombatMod.LOGGER.error("Failed to parse synced weapon stats {}", id, e);
            }
        });
        client = parsed;
    }

    public static WeaponStats get(ResourceLocation id, boolean clientSide) {
        return (clientSide ? client : server).get(id);
    }
}
