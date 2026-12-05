package com.example.zcombat.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Baked cube: up to six quads with positions already in block units (editor space,
 * y up, -z forward), including the cube's own pivot/rotation and inflate.
 */
public final class ModelCube {
    /** [quad][vertex] -> {x, y, z, u, v} */
    final float[][][] quads;
    /** [quad] -> {nx, ny, nz} */
    final float[][] normals;

    ModelCube(float[][][] quads, float[][] normals) {
        this.quads = quads;
        this.normals = normals;
    }

    public void render(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay, float r, float g, float b, float a) {
        Matrix4f m = pose.pose();
        Matrix3f n = pose.normal();
        Vector4f pos = new Vector4f();
        Vector3f nor = new Vector3f();
        for (int q = 0; q < quads.length; q++) {
            float[] qn = normals[q];
            n.transform(nor.set(qn[0], qn[1], qn[2]));
            for (float[] v : quads[q]) {
                m.transform(pos.set(v[0], v[1], v[2], 1f));
                consumer.vertex(pos.x(), pos.y(), pos.z(), r, g, b, a, v[3], v[4], overlay, light, nor.x(), nor.y(), nor.z());
            }
        }
    }

    /** Visits every vertex position (block units, model space before bone transforms). */
    void forEachVertex(java.util.function.Consumer<float[]> action) {
        for (float[][] q : quads) {
            for (float[] v : q) {
                action.accept(v);
            }
        }
    }
}
