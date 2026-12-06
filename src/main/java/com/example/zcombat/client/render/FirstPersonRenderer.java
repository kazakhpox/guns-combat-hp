package com.example.zcombat.client.render;

import com.example.zcombat.client.ClientEffects;
import com.example.zcombat.client.WeaponClientController;
import com.example.zcombat.client.WeaponVisuals;
import com.example.zcombat.client.animation.AnimationPose;
import com.example.zcombat.client.model.BedrockModel;
import com.example.zcombat.client.physics.WeaponSwayHandler;
import com.example.zcombat.common.config.GunStats;
import com.example.zcombat.common.config.ViewStats;
import com.example.zcombat.common.item.weapon.AbstractCombatItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderHandEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Replaces vanilla first-person hand rendering while a Z-Combat weapon is held.
 * Layering (camera space): sway/bob/kick springs -&gt; hip/ADS/sprint pose -&gt; scale -&gt;
 * animated Bedrock model with the player's arms on the right_arm/left_arm bones.
 * ADS aligns the model's aim_point bone with the screen centre.
 */
public final class FirstPersonRenderer {
    private FirstPersonRenderer() {
    }

    public static void onRenderHand(RenderHandEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        ItemStack main = player.getMainHandItem();
        if (!(main.getItem() instanceof AbstractCombatItem item)) {
            return;
        }
        event.setCanceled(true); // two-handed weapons: hide vanilla arms and the off-hand item
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        render(player, item, event.getMultiBufferSource(), event.getPackedLight());
    }

    private static void render(LocalPlayer player, AbstractCombatItem item, MultiBufferSource buffers, int light) {
        WeaponVisuals visuals = WeaponVisuals.of(item);
        BedrockModel model = visuals.model();
        if (model == null) {
            return;
        }
        WeaponClientController c = WeaponClientController.INSTANCE;
        GunStats gun = item.stats(true) instanceof GunStats g ? g : null;
        if (gun != null && gun.scope && c.ads() > 0.92f) {
            return; // looking through the scope: the HUD draws the scope overlay
        }
        ViewStats view = visuals.view();
        float ads = c.adsEased();
        float sprint = c.sprint() * (1f - ads);
        WeaponSwayHandler sway = WeaponSwayHandler.INSTANCE;

        PoseStack ps = new PoseStack();
        ps.translate(sway.pos[0], sway.pos[1], sway.pos[2]);
        // sway rotates around a point in front of the camera so the weapon swings like it has mass
        ps.translate(0, 0, -0.5f);
        ps.mulPose(Axis.YP.rotationDegrees(sway.rot[1]));
        ps.mulPose(Axis.XP.rotationDegrees(sway.rot[0]));
        ps.mulPose(Axis.ZP.rotationDegrees(sway.rot[2]));
        ps.translate(0, 0, 0.5f);

        float scale = view.fpScale;
        Vector3f aim = model.locator("aim_point");
        if (aim == null) {
            aim = new Vector3f(0, 3, 0);
        }
        float px = scale / 16f;
        float[] hip = view.hipOffset;
        float adsX = -aim.x * px, adsY = -aim.y * px, adsZ = -view.adsDepth - aim.z * px;
        ps.translate(Mth.lerp(ads, hip[0], adsX) + view.sprintOffset[0] * sprint,
                Mth.lerp(ads, hip[1], adsY) + view.sprintOffset[1] * sprint,
                Mth.lerp(ads, hip[2], adsZ) + view.sprintOffset[2] * sprint);
        float[] hr = view.hipRotation;
        float[] sr = view.sprintRotation;
        ps.mulPose(Axis.YP.rotationDegrees(hr[1] * (1f - ads) + sr[1] * sprint));
        ps.mulPose(Axis.XP.rotationDegrees(hr[0] * (1f - ads) + sr[0] * sprint));
        ps.mulPose(Axis.ZP.rotationDegrees(hr[2] * (1f - ads) + sr[2] * sprint));
        ps.scale(scale, scale, scale);

        AnimationPose pose = c.pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(visuals.texture()));
        PoseStack.Pose[] anchors = new PoseStack.Pose[3]; // right arm, left arm, muzzle
        model.render(ps, vc, light, OverlayTexture.NO_OVERLAY, pose, (bone, stack) -> {
            switch (bone.name) {
                case "right_arm" -> anchors[0] = copy(stack.last());
                case "left_arm" -> anchors[1] = copy(stack.last());
                case "muzzle" -> anchors[2] = copy(stack.last());
                default -> {
                }
            }
        });
        // Arms use a different render type (skin texture), so they are drawn after the weapon batch.
        HumanoidArm mainArm = player.getMainArm();
        float side = mainArm == HumanoidArm.RIGHT ? 1f : -1f;
        if (anchors[0] != null) {
            ArmRenderer.render(view.armIk ? reachToShoulder(anchors[0], side) : anchors[0], buffers, light, player, mainArm);
        }
        if (anchors[1] != null) {
            ArmRenderer.render(view.armIk ? reachToShoulder(anchors[1], -side) : anchors[1], buffers, light, player, mainArm.getOpposite());
        }
        if (anchors[2] != null && gun != null) {
            renderMuzzleFlash(anchors[2], buffers, c.lastShotTime(), gun);
        }
    }

    private static void renderMuzzleFlash(PoseStack.Pose muzzle, MultiBufferSource buffers, double shotTime, GunStats gun) {
        double age = WeaponClientController.now() - shotTime;
        if (age > 0.05) {
            return;
        }
        Vector3f p = muzzle.pose().transformPosition(new Vector3f());
        float size = (gun.pellets > 1 ? 0.32f : 0.22f) * (1f - (float) age * 8f);
        float angle = (float) ((shotTime * 977.0) % (Math.PI * 2));
        float cs = Mth.cos(angle) * size, sn = Mth.sin(angle) * size;
        Matrix4f id = new Matrix4f();
        VertexConsumer vc = buffers.getBuffer(RenderType.eyes(ClientEffects.FLASH));
        Vec3 a = new Vec3(p.x - cs + sn, p.y - sn - cs, p.z);
        Vec3 b = new Vec3(p.x + cs + sn, p.y + sn - cs, p.z);
        Vec3 cc = new Vec3(p.x + cs - sn, p.y + sn + cs, p.z);
        Vec3 d = new Vec3(p.x - cs - sn, p.y - sn + cs, p.z);
        ClientEffectsAccess.texQuad(vc, id, a, b, cc, d);
    }

    /** Shoulder joints in camera space (blocks), right side; the left one is mirrored. */
    private static final float SHOULDER_X = 0.32f, SHOULDER_Y = -0.46f, SHOULDER_Z = 0.08f;

    /**
     * Re-aims an arm anchor so the arm runs from the hand straight back to the shoulder, whatever the weapon is doing.
     * Swings can then turn the weapon freely in the hand (wrist) while the arm stays anatomically plausible. The twist
     * of the hand around the arm is kept from the bone, so rolling the weapon still turns the forearm.
     */
    private static PoseStack.Pose reachToShoulder(PoseStack.Pose anchor, float side) {
        Matrix4f m = anchor.pose();
        Vector3f hand = m.transformPosition(new Vector3f());
        float scale = m.getColumn(2, new Vector3f()).length();
        Vector3f z = new Vector3f(SHOULDER_X * side, SHOULDER_Y, SHOULDER_Z).sub(hand);
        if (z.lengthSquared() < 1e-6f) {
            return anchor;
        }
        z.normalize();
        Vector3f x = m.getColumn(1, new Vector3f()).normalize().cross(z);
        if (x.lengthSquared() < 1e-4f) {
            x = m.getColumn(0, new Vector3f()).normalize();
            x.sub(new Vector3f(z).mul(x.dot(z)));
        }
        x.normalize();
        Vector3f y = new Vector3f(z).cross(x);
        PoseStack tmp = new PoseStack();
        tmp.last().pose().set(x.x * scale, x.y * scale, x.z * scale, 0f,
                y.x * scale, y.y * scale, y.z * scale, 0f,
                z.x * scale, z.y * scale, z.z * scale, 0f,
                hand.x, hand.y, hand.z, 1f);
        tmp.last().normal().set(x.x, x.y, x.z, y.x, y.y, y.z, z.x, z.y, z.z);
        return tmp.last();
    }

    private static PoseStack.Pose copy(PoseStack.Pose pose) {
        PoseStack tmp = new PoseStack();
        tmp.last().pose().set(pose.pose());
        tmp.last().normal().set(pose.normal());
        return tmp.last();
    }
}
