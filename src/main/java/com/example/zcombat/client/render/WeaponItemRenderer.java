package com.example.zcombat.client.render;

import com.example.zcombat.client.WeaponVisuals;
import com.example.zcombat.client.model.BedrockModel;
import com.example.zcombat.common.item.weapon.AbstractCombatItem;
import com.example.zcombat.common.item.weapon.AbstractMeleeWeapon;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Item renderer for weapons outside the custom first-person view: inventory icons, item frames,
 * dropped items and third-person hands. Draws the same Bedrock model (without arms).
 */
public final class WeaponItemRenderer extends BlockEntityWithoutLevelRenderer {
    private static WeaponItemRenderer instance;

    private WeaponItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    public static WeaponItemRenderer get() {
        if (instance == null) {
            instance = new WeaponItemRenderer();
        }
        return instance;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext ctx, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        if (!(stack.getItem() instanceof AbstractCombatItem item)) {
            return;
        }
        WeaponVisuals visuals = WeaponVisuals.of(item);
        BedrockModel model = visuals.model();
        if (model == null) {
            return;
        }
        boolean melee = item instanceof AbstractMeleeWeapon;
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(visuals.texture()));
        ps.pushPose();
        ps.translate(0.5f, 0.5f, 0.5f);
        switch (ctx) {
            case THIRD_PERSON_RIGHT_HAND, THIRD_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND, FIRST_PERSON_LEFT_HAND -> {
                // Item space here: -Z points out of the fist (barrel direction), +Y is "up" for a raised arm.
                if (melee) {
                    ps.mulPose(Axis.XP.rotationDegrees(40f));
                }
                float s = visuals.view().tpScale;
                ps.scale(s, s, s);
                Vector3f grip = model.locator("right_arm");
                if (grip != null) {
                    ps.translate(-grip.x / 16f, -grip.y / 16f + 0.06f, -grip.z / 16f);
                }
            }
            default -> fitToBox(ps, model, ctx, melee, visuals.view().guiScale);
        }
        model.render(ps, vc, light, overlay, null, null);
        ps.popPose();
    }

    /** Side view, centred and scaled to fill the item's unit cube. */
    private static void fitToBox(PoseStack ps, BedrockModel model, ItemDisplayContext ctx, boolean melee, float guiScale) {
        Matrix4f rot = new Matrix4f();
        if (melee) {
            rot.rotateZ((float) Math.toRadians(-45));
        }
        rot.rotateY((float) Math.toRadians(-90));
        if (ctx == ItemDisplayContext.GROUND) {
            rot.rotateX((float) Math.toRadians(0));
        }
        float[] b = model.bounds();
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            Vector3f c = new Vector3f((i & 1) == 0 ? b[0] : b[3], (i & 2) == 0 ? b[1] : b[4], (i & 4) == 0 ? b[2] : b[5]);
            rot.transformPosition(c);
            minX = Math.min(minX, c.x);
            maxX = Math.max(maxX, c.x);
            minY = Math.min(minY, c.y);
            maxY = Math.max(maxY, c.y);
        }
        float extent = Math.max(maxX - minX, maxY - minY) / 16f;
        float s = 0.95f / Math.max(extent, 0.01f) * guiScale;
        if (ctx == ItemDisplayContext.GROUND) {
            s *= 0.5f;
        }
        ps.scale(s, s, s);
        ps.mulPoseMatrix(rot);
        ps.translate(-(b[0] + b[3]) / 32f, -(b[1] + b[4]) / 32f, -(b[2] + b[5]) / 32f);
    }
}
