package com.example.zcombat.client.model;

import com.example.zcombat.ZCombatMod;
import com.example.zcombat.client.animation.AnimationParser;
import com.example.zcombat.client.animation.BedrockAnimation;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.Nullable;

import java.io.Reader;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Resource-pack loader for weapon geometry (models/geo/*.geo.json) and animations
 * (animations/*.animation.json) of every namespace. Reloaded with F3+T.
 */
public final class ClientAssets extends SimplePreparableReloadListener<ClientAssets.Loaded> {
    public static final ClientAssets INSTANCE = new ClientAssets();
    private static final String GEO_DIR = "models/geo";
    private static final String GEO_SUFFIX = ".geo.json";
    private static final String ANIM_DIR = "animations";
    private static final String ANIM_SUFFIX = ".animation.json";

    record Loaded(Map<ResourceLocation, BedrockModel> models, Map<ResourceLocation, Map<String, BedrockAnimation>> animations) {
    }

    private volatile Map<ResourceLocation, BedrockModel> models = Collections.emptyMap();
    private volatile Map<ResourceLocation, Map<String, BedrockAnimation>> animations = Collections.emptyMap();

    private ClientAssets() {
    }

    @Override
    protected Loaded prepare(ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, BedrockModel> models = new HashMap<>();
        Map<ResourceLocation, Map<String, BedrockAnimation>> anims = new HashMap<>();
        for (Map.Entry<ResourceLocation, Resource> e : manager.listResources(GEO_DIR, rl -> rl.getPath().endsWith(GEO_SUFFIX)).entrySet()) {
            ResourceLocation id = strip(e.getKey(), GEO_DIR, GEO_SUFFIX);
            try (Reader r = e.getValue().openAsReader()) {
                models.put(id, BedrockModelParser.parse(JsonParser.parseReader(r).getAsJsonObject()));
            } catch (Exception ex) {
                ZCombatMod.LOGGER.error("Failed to load geometry {}", e.getKey(), ex);
            }
        }
        for (Map.Entry<ResourceLocation, Resource> e : manager.listResources(ANIM_DIR, rl -> rl.getPath().endsWith(ANIM_SUFFIX)).entrySet()) {
            ResourceLocation id = strip(e.getKey(), ANIM_DIR, ANIM_SUFFIX);
            try (Reader r = e.getValue().openAsReader()) {
                JsonObject json = JsonParser.parseReader(r).getAsJsonObject();
                anims.put(id, AnimationParser.parse(json));
            } catch (Exception ex) {
                ZCombatMod.LOGGER.error("Failed to load animations {}", e.getKey(), ex);
            }
        }
        return new Loaded(models, anims);
    }

    @Override
    protected void apply(Loaded loaded, ResourceManager manager, ProfilerFiller profiler) {
        models = loaded.models;
        animations = loaded.animations;
        ZCombatMod.LOGGER.info("Loaded {} weapon models and {} animation files", models.size(), animations.size());
    }

    private static ResourceLocation strip(ResourceLocation file, String dir, String suffix) {
        String p = file.getPath();
        return new ResourceLocation(file.getNamespace(), p.substring(dir.length() + 1, p.length() - suffix.length()));
    }

    @Nullable
    public BedrockModel model(ResourceLocation id) {
        return models.get(id);
    }

    @Nullable
    public BedrockAnimation animation(ResourceLocation set, String name) {
        Map<String, BedrockAnimation> m = animations.get(set);
        return m != null ? m.get(name) : null;
    }
}
