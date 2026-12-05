package com.example.zcombat.client.hud;

import com.example.zcombat.ZCombatMod;
import com.example.zcombat.client.ClientEffects;
import com.example.zcombat.client.WeaponClientController;
import com.example.zcombat.client.camera.CameraController;
import com.example.zcombat.client.input.ModKeys;
import com.example.zcombat.common.config.GunStats;
import com.example.zcombat.common.config.MeleeStats;
import com.example.zcombat.common.config.WeaponStats;
import com.example.zcombat.common.config.ZCombatClientConfig;
import com.example.zcombat.common.item.weapon.AbstractCombatItem;
import com.example.zcombat.common.item.weapon.AbstractGunItem;
import com.example.zcombat.common.item.weapon.WeaponNbt;
import com.example.zcombat.common.network.S2CHitFeedbackPacket;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/** Combat HUD: dynamic crosshair, ammo counter, reload / chambering state, hit markers, sniper scope. */
public final class CombatHud implements IGuiOverlay {
    public static final CombatHud INSTANCE = new CombatHud();
    private static final ResourceLocation SCOPE = ZCombatMod.id("textures/gui/scope.png");

    private CombatHud() {
    }

    /** Whether our crosshair replaces the vanilla one right now. */
    public static boolean replacesCrosshair() {
        LocalPlayer p = Minecraft.getInstance().player;
        return p != null && ZCombatClientConfig.DYNAMIC_CROSSHAIR.get()
                && p.getMainHandItem().getItem() instanceof AbstractGunItem gun && gun.gunStats(true) != null;
    }

    @Override
    public void render(ForgeGui gui, GuiGraphics g, float partial, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.options.hideGui || p.isSpectator()) {
            return;
        }
        ItemStack stack = p.getMainHandItem();
        WeaponStats stats = stack.getItem() instanceof AbstractCombatItem item ? item.stats(true) : null;
        WeaponClientController c = WeaponClientController.INSTANCE;
        int cx = width / 2, cy = height / 2;
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();

        if (stats instanceof GunStats gs && stack.getItem() instanceof AbstractGunItem gun) {
            float ads = c.ads();
            if (gs.scope && ads > 0.92f) {
                drawScope(g, width, height);
            }
            boolean scoped = gs.scope && ads > 0.92f;
            boolean shoulder = !firstPerson && CameraController.INSTANCE.isShoulderActive();
            boolean showCross = (firstPerson || shoulder) && !scoped && ZCombatClientConfig.DYNAMIC_CROSSHAIR.get()
                    && c.sprint() < 0.5f && (ads < 0.5f || shoulder);
            if (showCross) {
                drawCrosshair(g, cx, cy, height, c.currentSpread(p, gs));
            } else if (shoulder && !scoped) {
                g.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xCCFFFFFF);
            }
            drawAmmo(g, mc.font, stack, gun, gs, c, width, height, p);
        } else if (stats instanceof MeleeStats ms) {
            if (!firstPerson && CameraController.INSTANCE.isShoulderActive()) {
                g.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xCCFFFFFF);
            }
            float[] st = c.meleeState(ms);
            if (st[0] != 0) {
                float total = ms.totalTicks();
                float elapsed = switch ((int) st[0]) {
                    case 1 -> st[1] * ms.windupTicks;
                    case 2 -> ms.windupTicks + st[1] * ms.swingTicks;
                    default -> ms.windupTicks + ms.swingTicks + st[1] * ms.recoveryTicks;
                };
                int w = 24;
                int filled = (int) (w * Mth.clamp(elapsed / total, 0, 1));
                g.fill(cx - w / 2, cy + 10, cx + w / 2, cy + 12, 0x66000000);
                g.fill(cx - w / 2, cy + 10, cx - w / 2 + filled, cy + 12, 0xCCE0E0E0);
            }
        }
        if (stats != null) {
            drawHitMarker(g, cx, cy);
        }
    }

    private static void drawCrosshair(GuiGraphics g, int cx, int cy, int height, float spreadDeg) {
        float fov = CameraController.INSTANCE.lastFov();
        double px = Math.tan(Math.toRadians(spreadDeg)) / Math.tan(Math.toRadians(fov / 2f)) * (height / 2.0);
        int gap = (int) Math.round(Mth.clamp(px, 2, height / 3.0)) + 1;
        int len = 5;
        int col = 0xDDFFFFFF, shadow = 0x66000000;
        // shadow
        g.fill(cx - gap - len - 1, cy - 1, cx - gap + 1, cy + 2, shadow);
        g.fill(cx + gap - 1, cy - 1, cx + gap + len + 1, cy + 2, shadow);
        g.fill(cx - 1, cy - gap - len - 1, cx + 2, cy - gap + 1, shadow);
        g.fill(cx - 1, cy + gap - 1, cx + 2, cy + gap + len + 1, shadow);
        // lines
        g.fill(cx - gap - len, cy, cx - gap, cy + 1, col);
        g.fill(cx + gap, cy, cx + gap + len, cy + 1, col);
        g.fill(cx, cy - gap - len, cx + 1, cy - gap, col);
        g.fill(cx, cy + gap, cx + 1, cy + gap + len, col);
        g.fill(cx, cy, cx + 1, cy + 1, 0xAAFFFFFF);
    }

    private static void drawHitMarker(GuiGraphics g, int cx, int cy) {
        if (!ZCombatClientConfig.HITMARKERS.get()) {
            return;
        }
        ClientEffects fx = ClientEffects.INSTANCE;
        double age = WeaponClientController.now() - fx.hitTime;
        double life = fx.hitType == S2CHitFeedbackPacket.KILL ? 0.45 : 0.25;
        if (age > life) {
            return;
        }
        int alpha = (int) (255 * (1.0 - age / life));
        int rgb = switch (fx.hitType) {
            case S2CHitFeedbackPacket.KILL -> 0xFF3030;
            case S2CHitFeedbackPacket.HEADSHOT -> 0xFFD040;
            default -> 0xFFFFFF;
        };
        int col = (alpha << 24) | rgb;
        int in = 4, out = fx.hitType == S2CHitFeedbackPacket.KILL ? 10 : 8;
        for (int i = in; i < out; i++) {
            g.fill(cx - i, cy - i, cx - i + 1, cy - i + 1, col);
            g.fill(cx + i, cy - i, cx + i + 1, cy - i + 1, col);
            g.fill(cx - i, cy + i, cx - i + 1, cy + i + 1, col);
            g.fill(cx + i, cy + i, cx + i + 1, cy + i + 1, col);
        }
    }

    private static void drawAmmo(GuiGraphics g, Font font, ItemStack stack, AbstractGunItem gun, GunStats gs,
                                 WeaponClientController c, int width, int height, LocalPlayer p) {
        int ammo = c.displayAmmo(stack);
        int reserve = AbstractGunItem.countAmmo(p, gs);
        String reserveText = reserve == Integer.MAX_VALUE ? "∞" : Integer.toString(reserve);
        String big = Integer.toString(ammo);
        int x = width - 12;
        int y = height - 34;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(2f, 2f, 1f);
        int ammoColor = ammo == 0 ? 0xFF5050 : ammo <= Math.max(1, gs.magazine / 4) ? 0xFFC040 : 0xFFFFFF;
        g.drawString(font, big, -font.width(big), 0, ammoColor, true);
        g.pose().popPose();
        String small = "/ " + reserveText;
        g.drawString(font, small, x - font.width(small), y + 18, 0xB0B0B0, true);
        Component name = stack.getHoverName();
        g.drawString(font, name, x - font.width(name), y - 12, 0xE0E0E0, true);

        Component state = null;
        float progress = -1;
        if (gun.isReloading(stack)) {
            state = Component.translatable("hud.zcombat.reloading");
            long start = WeaponNbt.getLong(stack, WeaponNbt.PHASE_START);
            long end = WeaponNbt.getLong(stack, WeaponNbt.PHASE_END);
            if (end > start) {
                progress = Mth.clamp((p.level().getGameTime() + Minecraft.getInstance().getFrameTime() - start) / (float) (end - start), 0, 1);
            }
        } else if (gun.isCycling(stack)) {
            state = Component.translatable("hud.zcombat.cycling");
        } else if (c.showNoAmmoHint() || (ammo == 0 && reserve == 0)) {
            state = Component.translatable("hud.zcombat.no_ammo", ModKeys.RELOAD.getTranslatedKeyMessage());
        }
        if (state != null) {
            int sw = font.width(state);
            int sx = width / 2 - sw / 2, sy = height / 2 + 22;
            g.drawString(font, state, sx, sy, 0xFFE0A0, true);
            if (progress >= 0) {
                g.fill(sx, sy + 10, sx + sw, sy + 12, 0x66000000);
                g.fill(sx, sy + 10, sx + (int) (sw * progress), sy + 12, 0xCCFFE0A0);
            }
        }
    }

    private static void drawScope(GuiGraphics g, int width, int height) {
        int size = height;
        int x = (width - size) / 2;
        RenderSystem.enableBlend();
        g.blit(SCOPE, x, 0, 0, 0, size, size, size, size);
        g.fill(0, 0, x, height, 0xFF000000);
        g.fill(x + size, 0, width, height, 0xFF000000);
        RenderSystem.disableBlend();
    }
}
