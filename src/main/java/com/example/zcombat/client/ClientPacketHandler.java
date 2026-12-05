package com.example.zcombat.client;

import com.example.zcombat.common.config.ZCombatClientConfig;
import com.example.zcombat.common.network.S2CHitFeedbackPacket;
import com.example.zcombat.common.network.S2CShotPacket;
import com.example.zcombat.common.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.world.entity.Entity;

/** Client-side handling of server packets (only ever class-loaded on the physical client). */
public final class ClientPacketHandler {
    private ClientPacketHandler() {
    }

    public static void onShot(S2CShotPacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Entity shooter = mc.level.getEntity(p.shooterId());
        if (shooter == null || shooter == mc.player) {
            return;
        }
        ClientEffects.INSTANCE.remoteShot(shooter, p.muzzle(), p.ends());
    }

    public static void onHitFeedback(S2CHitFeedbackPacket p) {
        Minecraft mc = Minecraft.getInstance();
        ClientEffects.INSTANCE.onHit(p.type());
        if (!ZCombatClientConfig.HITMARKERS.get()) {
            return;
        }
        var sound = switch (p.type()) {
            case S2CHitFeedbackPacket.KILL -> ModSounds.KILL_CONFIRM.get();
            case S2CHitFeedbackPacket.HEADSHOT -> ModSounds.HEADSHOT.get();
            default -> ModSounds.HITMARKER.get();
        };
        mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.0f, 0.5f));
    }
}
