package com.example.zcombat.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

public final class ModKeys {
    private static final String CATEGORY = "key.categories.zcombat";
    public static final KeyMapping RELOAD = key("key.zcombat.reload", GLFW.GLFW_KEY_R);
    public static final KeyMapping SHOVE = key("key.zcombat.shove", GLFW.GLFW_KEY_V);
    public static final KeyMapping INSPECT = key("key.zcombat.inspect", GLFW.GLFW_KEY_G);
    public static final KeyMapping SHOULDER = key("key.zcombat.shoulder", GLFW.GLFW_KEY_Z);

    private ModKeys() {
    }

    private static KeyMapping key(String name, int code) {
        return new KeyMapping(name, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, code, CATEGORY);
    }
}
