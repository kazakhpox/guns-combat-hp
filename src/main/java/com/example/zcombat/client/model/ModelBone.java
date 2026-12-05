package com.example.zcombat.client.model;

import java.util.ArrayList;
import java.util.List;

/** Bone of a Bedrock model. Pivot in pixels (editor space), rotation in degrees (editor space). */
public final class ModelBone {
    public final String name;
    public final String parentName;
    public final float[] pivot;
    public final float[] rotation;
    final List<ModelCube> cubes = new ArrayList<>();
    final List<ModelBone> children = new ArrayList<>();
    ModelBone parent;

    ModelBone(String name, String parentName, float[] pivot, float[] rotation) {
        this.name = name;
        this.parentName = parentName;
        this.pivot = pivot;
        this.rotation = rotation;
    }

    public List<ModelBone> children() {
        return children;
    }

    public boolean hasCubes() {
        return !cubes.isEmpty();
    }
}
