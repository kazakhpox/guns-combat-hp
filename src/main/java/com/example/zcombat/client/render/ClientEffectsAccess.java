package com.example.zcombat.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Small textured-quad helper shared by first-person effects. */
final class ClientEffectsAccess {
    private ClientEffectsAccess() {
    }

    static void texQuad(VertexConsumer vc, Matrix4f m, Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        v(vc, m, a, 0, 1);
        v(vc, m, b, 1, 1);
        v(vc, m, c, 1, 0);
        v(vc, m, d, 0, 0);
    }

    private static void v(VertexConsumer vc, Matrix4f m, Vec3 p, float u, float vv) {
        vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(1f, 1f, 1f, 1f).uv(u, vv)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0, 0, 1).endVertex();
    }
}
