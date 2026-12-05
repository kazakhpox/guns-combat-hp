package com.example.zcombat.client.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Parser for Blockbench "Bedrock Geometry" files (format 1.12+).
 * <p>
 * Bedrock stores X mirrored relative to the editor: a cube's editor-space "from" is
 * (-(origin.x + size.x), origin.y, origin.z), pivots are (-x, y, z) and rotations (-x, -y, z).
 * Everything is converted here, so the renderer works in editor space (+X right, +Y up, -Z forward).
 */
public final class BedrockModelParser {
    private BedrockModelParser() {
    }

    public static BedrockModel parse(JsonObject root) {
        JsonArray geos = root.getAsJsonArray("minecraft:geometry");
        JsonObject geo = geos.get(0).getAsJsonObject();
        JsonObject desc = geo.getAsJsonObject("description");
        int tw = desc != null && desc.has("texture_width") ? desc.get("texture_width").getAsInt() : 64;
        int th = desc != null && desc.has("texture_height") ? desc.get("texture_height").getAsInt() : 64;
        BedrockModel model = new BedrockModel(tw, th);

        JsonArray bones = geo.has("bones") ? geo.getAsJsonArray("bones") : new JsonArray();
        for (JsonElement el : bones) {
            JsonObject b = el.getAsJsonObject();
            String name = b.get("name").getAsString();
            String parent = b.has("parent") ? b.get("parent").getAsString() : null;
            float[] pivot = vec(b, "pivot", 0, 0, 0);
            pivot[0] = -pivot[0];
            float[] rot = vec(b, "rotation", 0, 0, 0);
            rot[0] = -rot[0];
            rot[1] = -rot[1];
            ModelBone bone = new ModelBone(name, parent, pivot, rot);
            if (b.has("cubes")) {
                for (JsonElement c : b.getAsJsonArray("cubes")) {
                    bone.cubes.add(parseCube(c.getAsJsonObject(), tw, th));
                }
            }
            model.bones.put(name, bone);
        }
        for (ModelBone bone : model.bones.values()) {
            ModelBone parent = bone.parentName != null ? model.bones.get(bone.parentName) : null;
            if (parent != null) {
                bone.parent = parent;
                parent.children.add(bone);
            } else {
                model.roots.add(bone);
            }
        }
        return model;
    }

    private static ModelCube parseCube(JsonObject c, int tw, int th) {
        float[] origin = vec(c, "origin", 0, 0, 0);
        float[] size = vec(c, "size", 0, 0, 0);
        float inflate = c.has("inflate") ? c.get("inflate").getAsFloat() : 0f;
        boolean mirror = c.has("mirror") && c.get("mirror").getAsBoolean();

        float x0 = -(origin[0] + size[0]) - inflate, y0 = origin[1] - inflate, z0 = origin[2] - inflate;
        float x1 = -origin[0] + inflate, y1 = origin[1] + size[1] + inflate, z1 = origin[2] + size[2] + inflate;

        Matrix4f rotation = null;
        if (c.has("rotation")) {
            float[] r = vec(c, "rotation", 0, 0, 0);
            float[] p = vec(c, "pivot", 0, 0, 0);
            float rx = -r[0], ry = -r[1], rz = r[2];
            float px = -p[0], py = p[1], pz = p[2];
            rotation = new Matrix4f().translate(px, py, pz)
                    .rotateZ((float) Math.toRadians(rz)).rotateY((float) Math.toRadians(ry)).rotateX((float) Math.toRadians(rx))
                    .translate(-px, -py, -pz);
        }

        // face -> 4 corners (TL, TR, BR, BL as seen from outside) and outward normal
        float[][][] corners = {
                {{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}}, // north (-z)
                {{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}}, // east (+x)
                {{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}}, // south (+z)
                {{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}}, // west (-x)
                {{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}}, // up (+y)
                {{x0, y0, z1}, {x1, y0, z1}, {x1, y0, z0}, {x0, y0, z0}}, // down (-y)
        };
        float[][] normals = {{0, 0, -1}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}};
        String[] names = {"north", "east", "south", "west", "up", "down"};
        float[][] uvRects = uvRects(c, size, names);

        List<float[][]> quads = new ArrayList<>();
        List<float[]> quadNormals = new ArrayList<>();
        for (int f = 0; f < 6; f++) {
            float[] uv = uvRects[f];
            if (uv == null) {
                continue;
            }
            float u0 = uv[0] / tw, v0 = uv[1] / th, u1 = (uv[0] + uv[2]) / tw, v1 = (uv[1] + uv[3]) / th;
            if (mirror) {
                float t = u0;
                u0 = u1;
                u1 = t;
            }
            float[][] q = new float[4][];
            float[][] uvs = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
            for (int i = 0; i < 4; i++) {
                Vector3f p = new Vector3f(corners[f][i][0], corners[f][i][1], corners[f][i][2]);
                if (rotation != null) {
                    rotation.transformPosition(p);
                }
                q[i] = new float[]{p.x / 16f, p.y / 16f, p.z / 16f, uvs[i][0], uvs[i][1]};
            }
            Vector3f n = new Vector3f(normals[f][0], normals[f][1], normals[f][2]);
            if (rotation != null) {
                rotation.transformDirection(n);
            }
            quads.add(q);
            quadNormals.add(new float[]{n.x, n.y, n.z});
        }
        return new ModelCube(quads.toArray(new float[0][][]), quadNormals.toArray(new float[0][]));
    }

    /** UV rectangles {u, v, w, h} per face (north, east, south, west, up, down); null = face absent. */
    private static float[][] uvRects(JsonObject c, float[] size, String[] names) {
        float[][] out = new float[6][];
        JsonElement uvEl = c.get("uv");
        float sx = size[0], sy = size[1], sz = size[2];
        if (uvEl != null && uvEl.isJsonObject()) {
            JsonObject faces = uvEl.getAsJsonObject();
            for (int f = 0; f < 6; f++) {
                if (faces.has(names[f])) {
                    JsonObject face = faces.getAsJsonObject(names[f]);
                    float[] uv = vec2(face, "uv");
                    float[] uvSize = face.has("uv_size") ? vec2(face, "uv_size") : new float[]{0, 0};
                    out[f] = new float[]{uv[0], uv[1], uvSize[0], uvSize[1]};
                }
            }
        } else {
            // Box UV (Blockbench layout): east | north | west | south ; up / down on top
            float u = 0, v = 0;
            if (uvEl != null && uvEl.isJsonArray()) {
                u = uvEl.getAsJsonArray().get(0).getAsFloat();
                v = uvEl.getAsJsonArray().get(1).getAsFloat();
            }
            float fx = (float) Math.floor(sx), fy = (float) Math.floor(sy), fz = (float) Math.floor(sz);
            out[1] = new float[]{u, v + fz, fz, fy};                  // east
            out[0] = new float[]{u + fz, v + fz, fx, fy};             // north
            out[3] = new float[]{u + fz + fx, v + fz, fz, fy};        // west
            out[2] = new float[]{u + fz + fx + fz, v + fz, fx, fy};   // south
            out[4] = new float[]{u + fz, v, fx, fz};                  // up
            out[5] = new float[]{u + fz + fx, v + fz, fx, -fz};       // down (flipped)
        }
        return out;
    }

    static float[] vec(JsonObject o, String key, float x, float y, float z) {
        if (o.has(key) && o.get(key).isJsonArray()) {
            JsonArray a = o.getAsJsonArray(key);
            return new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
        }
        return new float[]{x, y, z};
    }

    private static float[] vec2(JsonObject o, String key) {
        JsonArray a = o.getAsJsonArray(key);
        return new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat()};
    }
}
