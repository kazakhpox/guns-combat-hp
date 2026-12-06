package com.example.zcombat.client;

import com.example.zcombat.client.animation.AnimationPlayer;
import com.example.zcombat.client.animation.AnimationPose;
import com.example.zcombat.client.animation.BedrockAnimation;
import com.example.zcombat.client.camera.CameraController;
import com.example.zcombat.client.camera.AnimationCameraLink;
import com.example.zcombat.client.camera.MovementCameraEffects;
import com.example.zcombat.client.camera.CameraShakeManager;
import com.example.zcombat.client.input.ModKeys;
import com.example.zcombat.client.physics.RecoilController;
import com.example.zcombat.client.physics.WeaponSwayHandler;
import com.example.zcombat.common.combat.MeleeCombat;
import com.example.zcombat.common.combat.SpreadModel;
import com.example.zcombat.common.config.GunStats;
import com.example.zcombat.common.config.MeleeStats;
import com.example.zcombat.common.config.WeaponStats;
import com.example.zcombat.common.config.ZCombatClientConfig;
import com.example.zcombat.common.item.weapon.AbstractCombatItem;
import com.example.zcombat.common.item.weapon.AbstractGunItem;
import com.example.zcombat.common.item.weapon.AbstractMeleeWeapon;
import com.example.zcombat.common.item.weapon.ManualActionGunItem;
import com.example.zcombat.common.item.weapon.WeaponNbt;
import com.example.zcombat.common.item.weapon.WeaponNbt.ReloadPhase;
import com.example.zcombat.common.network.C2SWeaponActionPacket;
import com.example.zcombat.common.network.C2SWeaponActionPacket.Action;
import com.example.zcombat.common.network.ModNetwork;
import com.example.zcombat.common.registry.ModSounds;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Client-side brain of the local player's weapon. Runs every frame:
 * reads input, predicts actions with zero latency (animation, sound, recoil, camera),
 * sends requests to the server and keeps animations in sync with the server-authoritative NBT.
 */
public final class WeaponClientController {
    public static final WeaponClientController INSTANCE = new WeaponClientController();

    private final AnimationPlayer base = new AnimationPlayer();
    private final AnimationPlayer overlay = new AnimationPlayer();

    {
        base.setCueListener(id -> AnimationCameraLink.INSTANCE.onCue(id.getPath()));
    }
    private AnimationPose pose = new AnimationPose();

    private int heldSlot = -1;
    @Nullable
    private Item heldItem;
    private double drawEnd;
    private double lastFrame = now();

    // aiming / sprint blending
    private float ads;
    private boolean aiming;
    private float sprint;

    // gun prediction
    private double nextShotTime;
    private int localAmmo;
    private int lastNbtAmmo;
    private boolean localChambered;
    private boolean lastNbtChambered;
    private double lastLocalShot = -10;
    private double bufferedClickUntil;
    /** Reload pressed while the weapon was still being drawn: performed as soon as the draw ends. */
    private boolean reloadQueued;
    private float bloom;
    private boolean triggerHeld;

    // NBT sync
    private int lastPhase;
    private long lastPhaseStart;
    private long lastCycleStart;
    private double reloadPredictedAt = -10;

    // melee
    private double swingStart = -10;
    private double swingLength = 0.5;
    private boolean queuedSwing;
    /** Next swing uses the backhand animation (weapons that have one alternate forehand and backhand). */
    private boolean backhandNext;
    private double shoveReady;

    // effects
    private double lastShotTime = -10;
    private double noAmmoHintUntil;

    private WeaponClientController() {
    }

    public static double now() {
        return Util.getNanos() / 1.0e9;
    }

    // ------------------------------------------------------------------------------------ queries

    public float ads() {
        return ads;
    }

    public boolean isAiming() {
        return aiming;
    }

    public float sprint() {
        return sprint;
    }

    /** Name of the animation on the base layer (draw, reload, inspect, swing...), or "" when idle. */
    public String baseAnimationName() {
        String n = base.currentName();
        return n == null ? "" : n;
    }

    public AnimationPose pose() {
        return pose;
    }

    public double lastShotTime() {
        return lastShotTime;
    }

    public float bloom() {
        return bloom;
    }

    public boolean showNoAmmoHint() {
        return now() < noAmmoHintUntil;
    }

    /** Ammo for the HUD, including local prediction. */
    public int displayAmmo(ItemStack stack) {
        if (!(stack.getItem() instanceof AbstractGunItem gun)) {
            return 0;
        }
        if (gun instanceof ManualActionGunItem m) {
            return m.getAmmo(stack) + (predictedChambered(stack) ? 1 : 0);
        }
        return Math.min(localAmmo, gun.getAmmo(stack));
    }

    /** Melee: normalized swing info {phase 0..3 (idle, windup, swing, recovery), progress in phase}. */
    public float[] meleeState(MeleeStats stats) {
        double t = (now() - swingStart) * 20.0; // ticks
        if (t < 0 || t >= stats.totalTicks()) {
            return new float[]{0, 0};
        }
        if (t < stats.windupTicks) {
            return new float[]{1, (float) (t / Math.max(1, stats.windupTicks))};
        }
        t -= stats.windupTicks;
        if (t < stats.swingTicks) {
            return new float[]{2, (float) (t / stats.swingTicks)};
        }
        t -= stats.swingTicks;
        return new float[]{3, (float) (t / Math.max(1, stats.recoveryTicks))};
    }

    /** Current spread in degrees (same formula as the server) for the crosshair. */
    public float currentSpread(LocalPlayer p, GunStats g) {
        Vec3 v = p.getDeltaMovement();
        double speed = Math.sqrt(v.x * v.x + v.z * v.z);
        return SpreadModel.spread(g, aiming && ads > 0.5f, p.isCrouching(), speed, !p.onGround(), bloom);
    }

    // ------------------------------------------------------------------------------------ frame

    /** Called at the start of every rendered frame (after the mouse turned the player). */
    public void frame(float partial) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        double now = now();
        float dt = (float) Mth.clamp(now - lastFrame, 0, 0.1);
        lastFrame = now;
        if (p == null || mc.level == null) {
            heldSlot = -1;
            heldItem = null;
            return;
        }
        ItemStack stack = p.getMainHandItem();
        updateEquip(p, stack, now);
        boolean canAct = mc.screen == null && p.isAlive() && !p.isSpectator() && mc.mouseHandler.isMouseGrabbed();

        if (!(stack.getItem() instanceof AbstractCombatItem item) || item.stats(true) == null) {
            aiming = false;
            ads = approach(ads, 0, dt / 0.15f);
            sprint = approach(sprint, 0, dt / 0.2f);
            pose = new AnimationPose();
            return;
        }
        WeaponStats stats = item.stats(true);
        WeaponVisuals visuals = WeaponVisuals.of(item);

        int attackClicks = 0;
        while (mc.options.keyAttack.consumeClick()) {
            attackClicks++;
        }
        int useClicks = 0;
        while (mc.options.keyUse.consumeClick()) {
            useClicks++;
        }
        boolean reload = false, shove = false, inspect = false;
        while (ModKeys.RELOAD.consumeClick()) reload = true;
        while (ModKeys.SHOVE.consumeClick()) shove = true;
        while (ModKeys.INSPECT.consumeClick()) inspect = true;
        boolean attackDown = canAct && mc.options.keyAttack.isDown();
        boolean useDown = canAct && mc.options.keyUse.isDown();
        if (!canAct) {
            attackClicks = useClicks = 0;
            reload = shove = inspect = false;
        }

        if (shove) {
            doShove(p, visuals, now);
        }
        if (stats instanceof GunStats g && stack.getItem() instanceof AbstractGunItem gun) {
            syncGun(p, stack, gun, g, visuals, now, partial);
            boolean busy = gun.isReloading(stack) || gun.isCycling(stack) || base.isPlaying("cycle", now)
                    || isReloadAnim(base.currentName()) && base.isPlaying(now);
            aiming = useDown && now >= drawEnd && !busy && !base.isPlaying("shove", now);
            if (aiming && p.isSprinting()) {
                p.setSprinting(false);
            }
            if (reload && now < drawEnd) {
                reloadQueued = true;
            } else if (reload || (reloadQueued && now >= drawEnd)) {
                reloadQueued = false;
                requestReload(p, stack, gun, g, visuals, now);
            }
            if (inspect && !base.isPlaying(now) && !aiming) {
                base.play(visuals.animation("inspect"), now, 0, 0);
            }
            boolean wantFire = attackClicks > 0 || (gun.isAutomatic() && attackDown) || (now < bufferedClickUntil);
            if (wantFire) {
                boolean fired = tryFire(p, stack, gun, g, visuals, now, partial, attackClicks > 0);
                if (!fired && attackClicks > 0 && !gun.isAutomatic()) {
                    bufferedClickUntil = now + 0.15;
                } else if (fired) {
                    bufferedClickUntil = 0;
                }
            }
            triggerHeld = attackDown;
            float adsTime = g.adsTicks / 20f;
            ads = approach(ads, aiming ? 1 : 0, dt / adsTime);
            bloom = Math.max(0, bloom - g.bloomRecovery * 20f * dt);
        } else if (stats instanceof MeleeStats m) {
            aiming = false;
            ads = 0;
            if (useClicks > 0 && !shove) {
                doShove(p, visuals, now);
            }
            if (inspect && !base.isPlaying(now)) {
                base.play(visuals.animation("inspect"), now, 0, 0);
            }
            if (attackClicks > 0 || attackDown || queuedSwing) {
                trySwing(p, m, visuals, now, attackClicks > 0);
            }
            triggerHeld = attackDown;
        }
        sprint = approach(sprint, p.isSprinting() && !aiming ? 1 : 0, dt / 0.22f);

        AnimationPose newPose = base.sample(now);
        newPose.add(overlay.sample(now), 1f);
        pose = newPose;
    }

    public boolean isTriggerHeld() {
        return triggerHeld;
    }

    private void updateEquip(LocalPlayer p, ItemStack stack, double now) {
        int slot = p.getInventory().selected;
        Item item = stack.getItem();
        if (slot == heldSlot && item == heldItem) {
            return;
        }
        heldSlot = slot;
        heldItem = item;
        base.stop(now);
        overlay.stop(now);
        ads = 0;
        aiming = false;
        bloom = 0;
        reloadQueued = false;
        swingStart = -10;
        queuedSwing = false;
        bufferedClickUntil = 0;
        if (item instanceof AbstractCombatItem combat && combat.stats(true) != null) {
            WeaponStats stats = combat.stats(true);
            float draw = stats.drawTicks / 20f;
            drawEnd = now + draw;
            base.play(WeaponVisuals.of(combat).animation("draw"), now, draw, 0);
            if (item instanceof AbstractGunItem gun) {
                localAmmo = lastNbtAmmo = gun.getAmmo(stack);
                lastPhase = gun.getReloadPhase(stack).ordinal();
                lastPhaseStart = WeaponNbt.getLong(stack, WeaponNbt.PHASE_START);
                lastCycleStart = WeaponNbt.getLong(stack, WeaponNbt.CYCLE_START);
                lastNbtChambered = localChambered = WeaponNbt.getBool(stack, WeaponNbt.CHAMBERED);
            }
            nextShotTime = drawEnd;
        }
    }

    // ------------------------------------------------------------------------------------ guns

    private boolean predictedChambered(ItemStack stack) {
        return WeaponNbt.getBool(stack, WeaponNbt.CHAMBERED) && localChambered;
    }

    private boolean predictedHasRound(ItemStack stack, AbstractGunItem gun) {
        if (gun instanceof ManualActionGunItem) {
            return predictedChambered(stack);
        }
        return Math.min(localAmmo, gun.getAmmo(stack)) > 0;
    }

    private void syncGun(LocalPlayer p, ItemStack stack, AbstractGunItem gun, GunStats g, WeaponVisuals v, double now, float partial) {
        int nbtAmmo = gun.getAmmo(stack);
        if (nbtAmmo > lastNbtAmmo || now - lastLocalShot > 0.6) {
            localAmmo = nbtAmmo;
        } else {
            localAmmo = Math.min(localAmmo, nbtAmmo);
        }
        lastNbtAmmo = nbtAmmo;
        boolean nbtChambered = WeaponNbt.getBool(stack, WeaponNbt.CHAMBERED);
        if ((nbtChambered && !lastNbtChambered) || now - lastLocalShot > 0.6) {
            localChambered = nbtChambered;
        }
        lastNbtChambered = nbtChambered;

        long gameTime = p.level().getGameTime();
        ReloadPhase phase = gun.getReloadPhase(stack);
        long phaseStart = WeaponNbt.getLong(stack, WeaponNbt.PHASE_START);
        if (phase.ordinal() != lastPhase || phaseStart != lastPhaseStart) {
            float elapsed = (float) Math.max(0, (gameTime + partial - phaseStart) / 20.0);
            switch (phase) {
                case MAGAZINE -> {
                    if (!(base.isPlaying("reload", now) && now - base.startTime() < 1.5)) {
                        base.play(v.animation("reload"), now, g.reloadTicks / 20f, Math.min(elapsed, g.reloadTicks / 40f));
                    }
                }
                case START -> {
                    if (!(base.isPlaying("reload_start", now) && now - base.startTime() < 1.0)) {
                        base.play(v.animation("reload_start"), now, g.reloadStartTicks / 20f, 0);
                    }
                }
                case INSERT -> base.play(v.animation("reload_insert"), now, g.reloadInsertTicks / 20f, 0);
                case END -> base.play(v.animation("reload_end"), now, g.reloadEndTicks / 20f, 0);
                case NONE -> {
                    if (isReloadAnim(base.currentName()) && base.remaining(now) > 0.2) {
                        base.stop(now); // cancelled or interrupted by firing
                    }
                }
            }
            lastPhase = phase.ordinal();
            lastPhaseStart = phaseStart;
        } else if (phase == ReloadPhase.NONE && isReloadAnim(base.currentName()) && base.isPlaying(now)
                && now - reloadPredictedAt > 0.75 && now - base.startTime() > 0.75 && base.startTime() == reloadPredictedAt) {
            base.stop(now); // server never confirmed the predicted reload
        }

        long cycleStart = WeaponNbt.getLong(stack, WeaponNbt.CYCLE_START);
        long cycleEnd = WeaponNbt.getLong(stack, WeaponNbt.CYCLE_END);
        if (cycleEnd != 0 && cycleStart != lastCycleStart) {
            lastCycleStart = cycleStart;
            float elapsed = (float) Math.max(0, (gameTime + partial - cycleStart) / 20.0);
            base.play(v.animation("cycle"), now, g.cycleTicks / 20f, Math.min(elapsed, g.cycleTicks / 40f));
        }
    }

    private static boolean isReloadAnim(@Nullable String name) {
        return name != null && name.startsWith("reload");
    }

    private void requestReload(LocalPlayer p, ItemStack stack, AbstractGunItem gun, GunStats g, WeaponVisuals v, double now) {
        if (now < drawEnd || gun.isReloading(stack) || gun.isCycling(stack) || (isReloadAnim(base.currentName()) && base.isPlaying(now))) {
            return;
        }
        if (gun.getAmmo(stack) >= g.magazine) {
            return;
        }
        if (AbstractGunItem.countAmmo(p, g) <= 0) {
            noAmmoHintUntil = now + 2.0;
            return;
        }
        send(p, Action.RELOAD, false, p.getYRot(), p.getXRot());
        aiming = false;
        reloadPredictedAt = now;
        if (g.perRoundReload) {
            base.play(v.animation("reload_start"), now, g.reloadStartTicks / 20f, 0);
        } else {
            base.play(v.animation("reload"), now, g.reloadTicks / 20f, 0);
        }
        reloadPredictedAt = base.startTime();
    }

    private boolean tryFire(LocalPlayer p, ItemStack stack, AbstractGunItem gun, GunStats g, WeaponVisuals v,
                            double now, float partial, boolean clicked) {
        if (now < drawEnd || base.isPlaying("shove", now)) {
            return false;
        }
        if (sprint > 0.35f) {
            p.setSprinting(false);
            return false;
        }
        ReloadPhase phase = gun.getReloadPhase(stack);
        boolean reloadAnim = isReloadAnim(base.currentName()) && base.isPlaying(now);
        if (phase == ReloadPhase.MAGAZINE || phase == ReloadPhase.END || (reloadAnim && !g.perRoundReload)) {
            return false;
        }
        if (phase == ReloadPhase.START || phase == ReloadPhase.INSERT || reloadAnim) {
            if (!predictedHasRound(stack, gun)) {
                if (clicked) {
                    send(p, Action.FIRE, aiming, p.getYRot(), p.getXRot()); // asks the server to close the action
                }
                return clicked;
            }
            base.stop(now);
        }
        if (gun.isCycling(stack) || base.isPlaying("cycle", now)) {
            return false;
        }
        if (!predictedHasRound(stack, gun)) {
            if (clicked) {
                playLocal(p, ModSounds.DRY_FIRE.get(), 0.7f, 1f);
                if (gun.getAmmo(stack) <= 0) {
                    requestReload(p, stack, gun, g, v, now);
                }
            }
            return clicked;
        }
        float interval = g.shotInterval() / 20f;
        if (now < nextShotTime) {
            return false;
        }
        nextShotTime = (now - nextShotTime < interval) ? nextShotTime + interval : now + interval;

        // --- local prediction
        localAmmo = Math.min(localAmmo, gun.getAmmo(stack)) - 1;
        localChambered = false;
        lastLocalShot = now;
        lastShotTime = now;
        base.stop(now); // interrupts inspect
        overlay.play(v.animation("fire"), now, 0, 0);

        float[] aim = CameraController.INSTANCE.aimRotation(p, partial);
        send(p, Action.FIRE, aiming, aim[0], aim[1]);

        SoundEvent sound = ModSounds.byName(g.fireSound);
        if (sound != null) {
            playLocal(p, sound, 1.0f, 0.95f + p.getRandom().nextFloat() * 0.1f);
        }
        boolean steady = aiming && ads > 0.5f;
        RecoilController.INSTANCE.onShot(g, steady, p.isCrouching());
        WeaponSwayHandler.INSTANCE.onShot(g, steady);
        CameraShakeManager.INSTANCE.addTrauma(g.cameraShake * (steady ? 0.6f : 1f) * (float) (double) ZCombatClientConfig.CAMERA_SHAKE.get());
        CameraController.INSTANCE.onShot(g, steady);
        ClientEffects.INSTANCE.localShot(p, g, currentSpread(p, g), aim, partial);
        bloom = Math.min(g.maxBloom, bloom + g.bloomPerShot);
        return true;
    }

    // ------------------------------------------------------------------------------------ melee

    private void trySwing(LocalPlayer p, MeleeStats m, WeaponVisuals v, double now, boolean clicked) {
        queuedSwing = false;
        if (now < drawEnd || base.isPlaying("shove", now)) {
            return;
        }
        double total = m.totalTicks() / 20.0;
        double since = now - swingStart;
        if (since < total - 0.02) {
            if (clicked && total - since < 0.2) {
                queuedSwing = true; // buffer the next swing near the end of recovery
            }
            return;
        }
        // Chained swings alternate forehand and backhand; a pause starts the next combo with a forehand again.
        if (since > total + 0.6) {
            backhandNext = false;
        }
        BedrockAnimation backhand = v.animation("swing_alt");
        boolean useBackhand = backhandNext && backhand != null;
        backhandNext = backhand != null && !useBackhand;
        swingStart = now;
        swingLength = total;
        base.play(useBackhand ? backhand : v.animation("swing"), now, (float) total, 0);
        playLocal(p, m.heavy ? ModSounds.SWING_HEAVY.get() : ModSounds.SWING_LIGHT.get(), 0.8f, 1f);
        send(p, Action.MELEE, false, p.getYRot(), p.getXRot());
        if (p.isSprinting() && m.heavy) {
            p.setSprinting(false);
        }
    }

    private void doShove(LocalPlayer p, WeaponVisuals v, double now) {
        if (now < shoveReady || now < drawEnd) {
            return;
        }
        shoveReady = now + MeleeCombat.SHOVE_COOLDOWN / 20.0;
        base.play(v.animation("shove"), now, 0, 0);
        aiming = false;
        send(p, Action.SHOVE, false, p.getYRot(), p.getXRot());
        WeaponSwayHandler.INSTANCE.onShove();
        CameraShakeManager.INSTANCE.addTrauma(0.15f);
    }

    // ------------------------------------------------------------------------------------ helpers

    private void send(LocalPlayer p, Action action, boolean aim, float yaw, float pitch) {
        ModNetwork.CHANNEL.sendToServer(new C2SWeaponActionPacket(action, p.getInventory().selected, yaw, pitch, aim));
        MovementCameraEffects.INSTANCE.notifyAction();
    }

    private static void playLocal(LocalPlayer p, SoundEvent sound, float volume, float pitch) {
        p.level().playLocalSound(p.getX(), p.getEyeY(), p.getZ(), sound, SoundSource.PLAYERS, volume, pitch, false);
    }

    private static float approach(float value, float target, float step) {
        return value < target ? Math.min(target, value + step) : Math.max(target, value - step);
    }

    /** Smoothstep of the ADS progress used for positioning. */
    public float adsEased() {
        float t = ads;
        return t * t * (3f - 2f * t);
    }

    public Component debugText() {
        return Component.literal(String.format("ads=%.2f sprint=%.2f anim=%s", ads, sprint, base.currentName()));
    }

    /** Whether the local player is mid-swing with a melee weapon. */
    public boolean isSwinging() {
        return now() - swingStart < swingLength;
    }
}
