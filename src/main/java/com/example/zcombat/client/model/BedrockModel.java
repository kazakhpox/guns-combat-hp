package com.example.zcombat.client.model;

import com.example.zcombat.client.animation.AnimationPose;
import com.example.zcombat.client.animation.BonePose;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Renderable Blockbench Bedrock geometry.
 * <p>
 * Bone transform order (per bone, applied to the PoseStack):
 * translate(pivot) -&gt; rotate Z, Y, X (Bedrock "ZYX" Euler, i.e. X is applied to the vertex first)
 * -&gt; scale -&gt; translate(-pivot). Animation translations are added before the pivot step.
 */
public final class BedrockModel {
    public static final float PX = 1f / 16f;

    public final int textureWidth;
    public final int textureHeight;
    final Map<String, ModelBone> bones = new LinkedHashMap<>();
    final List<ModelBone> roots = new ArrayList<>();
    private float[] bounds; // minX, minY, minZ, maxX, maxY, maxZ in pixels

    BedrockModel(int textureWidth, int textureHeight) {
        this.textureWidth = textureWidth;
        this.textureHeight = textureHeight;
    }

    @Nullable
    public ModelBone bone(String name) {
        return bones.get(name);
    }

    /** Called for every bone in its pivot frame (after rotation, before the cubes are drawn). */
    @FunctionalInterface
    public interface BoneVisitor {
        void visit(ModelBone bone, PoseStack poseStack);
    }

    public void render(PoseStack ps, VertexConsumer consumer, int light, int overlay, @Nullable AnimationPose pose,
                       @Nullable BoneVisitor visitor) {
        for (ModelBone root : roots) {
            renderBone(root, ps, consumer, light, overlay, pose, visitor);
        }
    }

    private void renderBone(ModelBone bone, PoseStack ps, VertexConsumer consumer, int light, int overlay,
                            @Nullable AnimationPose pose, @Nullable BoneVisitor visitor) {
        BonePose anim = pose != null ? pose.get(bone.name) : null;
        if (anim != null && anim.hidden) {
            return;
        }
        ps.pushPose();
        applyTransform(bone, anim, ps);
        if (visitor != null) {
            visitor.visit(bone, ps);
        }
        ps.translate(-bone.pivot[0] * PX, -bone.pivot[1] * PX, -bone.pivot[2] * PX);
        PoseStack.Pose last = ps.last();
        for (ModelCube cube : bone.cubes) {
            cube.render(last, consumer, light, overlay, 1f, 1f, 1f, 1f);
        }
        for (ModelBone child : bone.children) {
            renderBone(child, ps, consumer, light, overlay, pose, visitor);
        }
        ps.popPose();
    }

    private static void applyTransform(ModelBone bone, @Nullable BonePose anim, PoseStack ps) {
        float px = bone.pivot[0], py = bone.pivot[1], pz = bone.pivot[2];
        float rx = bone.rotation[0], ry = bone.rotation[1], rz = bone.rotation[2];
        if (anim != null) {
            px += anim.position[0];
            py += anim.position[1];
            pz += anim.position[2];
            rx += anim.rotation[0];
            ry += anim.rotation[1];
            rz += anim.rotation[2];
        }
        ps.translate(px * PX, py * PX, pz * PX);
        if (rz != 0) ps.mulPose(Axis.ZP.rotationDegrees(rz));
        if (ry != 0) ps.mulPose(Axis.YP.rotationDegrees(ry));
        if (rx != 0) ps.mulPose(Axis.XP.rotationDegrees(rx));
        if (anim != null && (anim.scale[0] != 1 || anim.scale[1] != 1 || anim.scale[2] != 1)) {
            ps.scale(anim.scale[0], anim.scale[1], anim.scale[2]);
        }
    }

    /**
     * Position of a bone's pivot in model space (pixels) for the bind pose, or null.
     * Used for locators such as aim_point and muzzle.
     */
    @Nullable
    public Vector3f locator(String name) {
        ModelBone bone = bones.get(name);
        if (bone == null) {
            return null;
        }
        List<ModelBone> chain = new ArrayList<>();
        for (ModelBone b = bone; b != null; b = b.parent) {
            chain.add(0, b);
        }
        PoseStack ps = new PoseStack();
        for (ModelBone b : chain) {
            applyTransform(b, null, ps);
            if (b != bone) {
                ps.translate(-b.pivot[0] * PX, -b.pivot[1] * PX, -b.pivot[2] * PX);
            }
        }
        Matrix4f m = ps.last().pose();
        Vector3f out = m.transformPosition(new Vector3f());
        return out.mul(16f);
    }

    /** Axis-aligned bounds of all cubes (bind pose, ignoring bone rotations) in pixels. */
    public float[] bounds() {
        if (bounds == null) {
            final float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (ModelBone bone : bones.values()) {
                for (ModelCube c : bone.cubes) {
                    c.forEachVertex(v -> {
                        for (int i = 0; i < 3; i++) {
                            b[i] = Math.min(b[i], v[i] * 16f);
                            b[i + 3] = Math.max(b[i + 3], v[i] * 16f);
                        }
                    });
                }
            }
            bounds = b[0] > b[3] ? new float[]{-8, -8, -8, 8, 8, 8} : b;
        }
        return bounds;
    }
}
