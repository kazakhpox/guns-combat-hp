package com.example.zcombat.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;

/**
 * Draws the local player's real arm (current skin, Steve or Alex width, sleeve layer)
 * anchored to a weapon bone. In the bone frame the hand sits at the origin and the arm
 * extends backwards along +Z towards the shoulder.
 */
public final class ArmRenderer {
    private ArmRenderer() {
    }

    public static void render(PoseStack.Pose anchor, MultiBufferSource buffers, int light, AbstractClientPlayer player, HumanoidArm side) {
        EntityRenderer<? super AbstractClientPlayer> r = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player);
        if (!(r instanceof PlayerRenderer renderer)) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model = renderer.getModel();
        boolean right = side == HumanoidArm.RIGHT;
        boolean slim = "slim".equals(player.getModelName());
        ModelPart arm = right ? model.rightArm : model.leftArm;
        ModelPart sleeve = right ? model.rightSleeve : model.leftSleeve;

        PoseStack ps = new PoseStack();
        ps.last().pose().set(anchor.pose());
        ps.last().normal().set(anchor.normal());
        // Arm space (entity model, Y towards the hand) -> bone space (hand at origin, shoulder at +Z).
        ps.mulPose(Axis.XP.rotationDegrees(-90f));
        float centreX = (right ? 1f : -1f) * (slim ? 0.5f : 1f);
        ps.translate(centreX / 16f, -10f / 16f, 0f);

        resetPart(arm);
        resetPart(sleeve);
        arm.visible = true;
        sleeve.visible = player.isModelPartShown(right ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE);
        ResourceLocation skin = player.getSkinTextureLocation();
        arm.render(ps, buffers.getBuffer(RenderType.entitySolid(skin)), light, OverlayTexture.NO_OVERLAY);
        sleeve.render(ps, buffers.getBuffer(RenderType.entityTranslucent(skin)), light, OverlayTexture.NO_OVERLAY);
    }

    private static void resetPart(ModelPart part) {
        part.setPos(0f, 0f, 0f);
        part.setRotation(0f, 0f, 0f);
        part.xScale = part.yScale = part.zScale = 1f;
    }
}
