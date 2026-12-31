package dev.understudy.client;

import dev.understudy.core.Animator;
import dev.understudy.core.Rig;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Builds vanilla ModelParts from a {@link Rig} and applies poses to them. No custom renderer, so shaders work. */
final class Models {
    static TexturedModelData build(Rig rig) {
        ModelData data = new ModelData();
        Map<String, ModelPartData> parts = new HashMap<>();
        for (Rig.Bone b : rig.bones.values()) {
            ModelPartBuilder builder = ModelPartBuilder.create();
            for (Rig.Box x : b.boxes) builder.uv(x.u(), x.v()).cuboid(x.x(), x.y(), x.z(), x.w(), x.h(), x.d());
            ModelPartData parent = b.parent == null ? data.getRoot() : parts.get(b.parent);
            parts.put(b.name, parent.addChild(b.name, builder,
                    ModelTransform.of(b.px, b.py, b.pz, b.rx, b.ry, b.rz)));
        }
        return TexturedModelData.of(data, rig.texWidth, rig.texHeight);
    }

    static Map<String, ModelPart> index(ModelPart root, Rig rig) {
        Map<String, ModelPart> parts = new LinkedHashMap<>();
        for (Rig.Bone b : rig.bones.values()) {
            parts.put(b.name, (b.parent == null ? root : parts.get(b.parent)).getChild(b.name));
        }
        return parts;
    }

    static void apply(Map<String, ModelPart> parts, Animator.Pose pose) {
        pose.all().forEach((name, o) -> {
            ModelPart p = parts.get(name);
            if (p == null) return;
            p.pitch += o[0];
            p.yaw += o[1];
            p.roll += o[2];
            p.originX += o[3];
            p.originY += o[4];
            p.originZ += o[5];
        });
    }
}
