package com.example.zcombat.client;

import com.example.zcombat.ZCombatMod;
import com.example.zcombat.client.camera.CameraController;
import com.example.zcombat.common.combat.CombatUtil;
import com.example.zcombat.common.config.GunStats;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** World-space combat effects: bullet tracers, remote muzzle flashes, third-person recoil timing, hit markers. */
public final class ClientEffects {
    public static final ClientEffects INSTANCE = new ClientEffects();
    public static final ResourceLocation FLASH = ZCombatMod.id("textures/misc/muzzle_flash.png");
    private static final double TRACER_SPEED = 320.0;
    private static final double TRACER_LENGTH = 4.0;

    private record Tracer(Vec3 from, Vec3 to, double born) {
    }

    private record Flash(Vec3 pos, double born, float size) {
    }

    private final List<Tracer> tracers = new ArrayList<>();
    private final List<Flash> flashes = new ArrayList<>();
    private final Map<Integer, Double> shotTimes = new HashMap<>();

    // hit marker state (HUD)
    public double hitTime = -10;
    public byte hitType;

    private ClientEffects() {
    }

    public void localShot(LocalPlayer p, GunStats g, float spread, float[] aim, float partial) {
        Vec3 eye = p.getEyePosition(partial);
        Vec3 dir = CombatUtil.direction(aim[0], aim[1]);
        Vec3 right = dir.cross(new Vec3(0, 1, 0)).normalize();
        boolean firstPerson = Minecraft.getInstance().options.getCameraType().isFirstPerson();
        Vec3 muzzle = firstPerson
                ? eye.add(dir.scale(0.7)).add(right.scale(0.18)).add(0, -0.17, 0)
                : eye.add(dir.scale(1.0)).add(right.scale(0.3)).add(0, -0.25, 0);
        int count = Math.min(3, g.pellets);
        for (int i = 0; i < count; i++) {
            Vec3 d = CombatUtil.applySpread(dir, spread, p.getRandom());
            Vec3 end = eye.add(d.scale(g.range));
            BlockHitResult hit = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            if (hit.getType() != HitResult.Type.MISS) {
                end = hit.getLocation();
            }
            tracers.add(new Tracer(muzzle, end, WeaponClientController.now()));
        }
        if (!firstPerson) {
            flashes.add(new Flash(muzzle, WeaponClientController.now(), 0.45f));
        }
        shotTimes.put(p.getId(), WeaponClientController.now());
    }

    public void remoteShot(Entity shooter, Vec3 muzzle, List<Vec3> ends) {
        double now = WeaponClientController.now();
        int n = 0;
        for (Vec3 end : ends) {
            if (n++ >= 3) {
                break;
            }
            tracers.add(new Tracer(muzzle, end, now));
        }
        flashes.add(new Flash(muzzle, now, 0.5f));
        shotTimes.put(shooter.getId(), now);
    }

    /** 0..1 recoil pulse for an entity's third-person arms. */
    public float recoilPulse(Entity e) {
        Double t = shotTimes.get(e.getId());
        if (t == null) {
            return 0f;
        }
        double age = WeaponClientController.now() - t;
        return age > 0.25 ? 0f : (float) (1.0 - age / 0.25);
    }

    public void onHit(byte type) {
        hitTime = WeaponClientController.now();
        hitType = type;
    }

    /** Renders tracers and remote muzzle flashes (RenderLevelStageEvent AFTER_PARTICLES). */
    public void renderWorld(PoseStack ps, Camera camera) {
        double now = WeaponClientController.now();
        tracers.removeIf(t -> now - t.born > t.from.distanceTo(t.to) / TRACER_SPEED + 0.02);
        flashes.removeIf(f -> now - f.born > 0.06);
        shotTimes.values().removeIf(t -> now - t > 1.0);
        if (tracers.isEmpty() && flashes.isEmpty()) {
            return;
        }
        Vec3 cam = camera.getPosition();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f m = ps.last().pose();
        if (!tracers.isEmpty()) {
            VertexConsumer vc = buffers.getBuffer(RenderType.lightning());
            for (Tracer t : tracers) {
                Vec3 dir = t.to.subtract(t.from);
                double len = dir.length();
                if (len < 0.5) {
                    continue;
                }
                Vec3 n = dir.scale(1 / len);
                double head = Math.min(len, (now - t.born) * TRACER_SPEED + 1.0);
                double tail = Math.max(0, head - TRACER_LENGTH);
                Vec3 a = t.from.add(n.scale(tail));
                Vec3 b = t.from.add(n.scale(head));
                Vec3 toCam = cam.subtract(a.add(b).scale(0.5));
                Vec3 side = n.cross(toCam).normalize().scale(0.018);
                quad(vc, m, a.subtract(side), a.add(side), b.add(side), b.subtract(side), 1f, 0.85f, 0.5f, 0.55f);
            }
            buffers.endBatch(RenderType.lightning());
        }
        if (!flashes.isEmpty()) {
            VertexConsumer vc = buffers.getBuffer(RenderType.eyes(FLASH));
            for (Flash f : flashes) {
                Vec3 toCam = cam.subtract(f.pos).normalize();
                Vec3 up = Math.abs(toCam.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
                Vec3 r = toCam.cross(up).normalize().scale(f.size * 0.5);
                Vec3 u = r.cross(toCam).normalize().scale(f.size * 0.5);
                texQuad(vc, m, f.pos.subtract(r).subtract(u), f.pos.add(r).subtract(u), f.pos.add(r).add(u), f.pos.subtract(r).add(u));
            }
            buffers.endBatch(RenderType.eyes(FLASH));
        }
        ps.popPose();
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float r, float g, float bl, float al) {
        vc.vertex(m, (float) a.x, (float) a.y, (float) a.z).color(r, g, bl, al).endVertex();
        vc.vertex(m, (float) b.x, (float) b.y, (float) b.z).color(r, g, bl, al).endVertex();
        vc.vertex(m, (float) c.x, (float) c.y, (float) c.z).color(r, g, bl, al).endVertex();
        vc.vertex(m, (float) d.x, (float) d.y, (float) d.z).color(r, g, bl, al).endVertex();
    }

    static void texQuad(VertexConsumer vc, Matrix4f m, Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        vertex(vc, m, a, 0, 1);
        vertex(vc, m, b, 1, 1);
        vertex(vc, m, c, 1, 0);
        vertex(vc, m, d, 0, 0);
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, Vec3 p, float u, float v) {
        vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(1f, 1f, 1f, 1f).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0, 1, 0).endVertex();
    }

    public void clear() {
        tracers.clear();
        flashes.clear();
        shotTimes.clear();
    }

    @SuppressWarnings("unused")
    private static void prune(Iterator<?> it) {
    }

    /** Camera-relative helper for the aim origin in the shoulder camera (used by HUD debug). */
    public static Vec3 cameraOrEye(LocalPlayer p, float partial) {
        Vec3 c = CameraController.INSTANCE.cameraPos();
        return c != null ? c : p.getEyePosition(partial);
    }
}
