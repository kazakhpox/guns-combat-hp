package com.example.zcombat.client;

import com.example.zcombat.ZCombatMod;
import com.example.zcombat.client.camera.CameraController;
import com.example.zcombat.client.camera.CameraShakeManager;
import com.example.zcombat.client.camera.AnimationCameraLink;
import com.example.zcombat.client.camera.MovementCameraEffects;
import com.example.zcombat.client.hud.CombatHud;
import com.example.zcombat.client.input.ModKeys;
import com.example.zcombat.client.physics.RecoilController;
import com.example.zcombat.client.physics.WeaponSwayHandler;
import com.example.zcombat.client.render.FirstPersonRenderer;
import com.example.zcombat.common.config.GunStats;
import com.example.zcombat.common.config.ViewStats;
import com.example.zcombat.common.config.WeaponStats;
import com.example.zcombat.common.config.ZCombatClientConfig;
import com.example.zcombat.common.item.weapon.AbstractCombatItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Wires the client modules together on the Forge event bus. Frame order:
 * mouse turn (vanilla) -&gt; ADS sensitivity -&gt; weapon controller (input, prediction) -&gt; recoil -&gt;
 * sway springs -&gt; camera shake -&gt; [render] camera angles / FOV -&gt; world effects -&gt; hands -&gt; HUD.
 */
@Mod.EventBusSubscriber(modid = ZCombatMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientEvents {
    private static final ViewStats DEFAULT_VIEW = new ViewStats(null, false);
    private static float lastYaw, lastPitch;
    private static boolean rotationInit;
    private static double lastFrame = WeaponClientController.now();

    private ClientEvents() {
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        double now = WeaponClientController.now();
        float dt = (float) Mth.clamp(now - lastFrame, 0, 0.1);
        lastFrame = now;
        if (p == null) {
            rotationInit = false;
            return;
        }
        float partial = event.renderTickTime;
        WeaponClientController c = WeaponClientController.INSTANCE;

        // 1. Mouse sensitivity while aiming (scaled with the zoom so aiming feels consistent).
        float dYaw = rotationInit ? Mth.wrapDegrees(p.getYRot() - lastYaw) : 0f;
        float dPitch = rotationInit ? p.getXRot() - lastPitch : 0f;
        float ads = c.adsEased();
        if (rotationInit && ads > 0.01f && Math.abs(dYaw) < 45f && Math.abs(dPitch) < 45f) {
            float zoom = CameraController.INSTANCE.fovMultiplier();
            float mult = Mth.lerp(ads, 1f, (float) (double) ZCombatClientConfig.ADS_SENSITIVITY.get() * zoom);
            if (mult != 1f) {
                float newYaw = lastYaw + dYaw * mult;
                float newPitch = Mth.clamp(lastPitch + dPitch * mult, -90f, 90f);
                p.yRotO += newYaw - p.getYRot();
                p.xRotO += newPitch - p.getXRot();
                p.setYRot(newYaw);
                p.setXRot(newPitch);
                dPitch *= mult;
            }
        }

        // 2. Weapon logic (input, prediction, animation sync).
        c.frame(partial);

        // 3. Recoil moves the real aim, 4. springs and shake.
        RecoilController.INSTANCE.frame(p, dt, now, dPitch);
        WeaponStats stats = p.getMainHandItem().getItem() instanceof AbstractCombatItem item ? item.stats(true) : null;
        WeaponSwayHandler.INSTANCE.frame(p, dt, partial, c.adsEased(), c.sprint(), stats != null ? stats.view : DEFAULT_VIEW);
        CameraShakeManager.INSTANCE.frame(dt);

        lastYaw = p.getYRot();
        lastPitch = p.getXRot();
        rotationInit = true;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        while (ModKeys.SHOULDER.consumeClick()) {
            CameraController.INSTANCE.toggleShoulder();
        }
    }

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        CameraController.INSTANCE.onCameraAngles(event);
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        CameraController.INSTANCE.onFov(event);
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        FirstPersonRenderer.onRenderHand(event);
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            ClientEffects.INSTANCE.renderWorld(event.getPoseStack(), event.getCamera());
        }
    }

    /** Vanilla attack / use are fully replaced while a weapon is held (no block breaking, no item use). */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || !(p.getMainHandItem().getItem() instanceof AbstractCombatItem)) {
            return;
        }
        if (event.isAttack() || event.isUseItem()) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    /** Aiming slows the player down and, like holding the trigger, prevents sprinting. */
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        WeaponClientController c = WeaponClientController.INSTANCE;
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || !(p.getMainHandItem().getItem() instanceof AbstractCombatItem item)) {
            return;
        }
        var input = event.getInput();
        if (c.isAiming()) {
            float slow = item.stats(true) instanceof GunStats g && g.scope ? 0.45f : 0.6f;
            input.forwardImpulse *= slow;
            input.leftImpulse *= slow;
        } else if (c.isTriggerHeld() && item.stats(true) instanceof GunStats) {
            input.forwardImpulse = Math.min(input.forwardImpulse, 0.79f);
        }
    }

    @SubscribeEvent
    public static void onOverlay(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id()) && CombatHud.replacesCrosshair()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientEffects.INSTANCE.clear();
        RecoilController.INSTANCE.reset();
        WeaponSwayHandler.INSTANCE.reset();
        MovementCameraEffects.INSTANCE.reset();
        AnimationCameraLink.INSTANCE.reset();
        rotationInit = false;
    }

    @SuppressWarnings("unused")
    private static boolean isMainHand(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND;
    }
}
