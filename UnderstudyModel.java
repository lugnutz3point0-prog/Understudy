package dev.understudy.client;

import dev.understudy.core.Animator;
import dev.understudy.core.Rig;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.EntityModel;

import java.util.Map;

public class UnderstudyModel extends EntityModel<UnderstudyRenderState> {
    private final Map<String, ModelPart> parts;

    public UnderstudyModel(ModelPart root) {
        super(root);
        parts = Models.index(root, Rig.understudy());
    }

    @Override
    public void setAngles(UnderstudyRenderState state) {
        super.setAngles(state); // resets to the rest pose
        Models.apply(parts, Animator.understudy(state.anim));
    }
}
