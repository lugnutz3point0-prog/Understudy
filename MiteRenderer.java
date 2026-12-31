package dev.understudy.client;

import dev.understudy.UnderstudyMod;
import dev.understudy.core.Animator;
import dev.understudy.core.Rig;
import dev.understudy.entity.MiteEntity;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.EyesFeatureRenderer;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.util.Identifier;

import java.util.Map;

public class MiteRenderer extends MobEntityRenderer<MiteEntity, MiteRenderer.State, MiteRenderer.Model> {
    static final EntityModelLayer LAYER = new EntityModelLayer(UnderstudyMod.id("mite"), "main");
    private static final Identifier TEXTURE = UnderstudyMod.id("textures/entity/mite.png");
    private static final RenderLayer EYES = RenderLayers.eyes(UnderstudyMod.id("textures/entity/mite_eyes.png"));

    public static class State extends LivingEntityRenderState {
        float emerge = 1;
    }

    public static class Model extends EntityModel<State> {
        private final Map<String, ModelPart> parts;

        Model(ModelPart root) {
            super(root);
            parts = Models.index(root, Rig.mite());
        }

        @Override
        public void setAngles(State state) {
            super.setAngles(state);
            Models.apply(parts, Animator.mite(state.age, state.limbSwingAnimationProgress,
                    state.limbSwingAmplitude, state.emerge));
        }
    }

    public MiteRenderer(EntityRendererFactory.Context context) {
        super(context, new Model(context.getPart(LAYER)), 0.15f);
        addFeature(new EyesFeatureRenderer<State, Model>(this) {
            @Override
            public RenderLayer getEyesTexture() {
                return EYES;
            }
        });
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void updateRenderState(MiteEntity entity, State state, float tickDelta) {
        super.updateRenderState(entity, state, tickDelta);
        state.emerge = Math.min(1, state.age / MiteEntity.EMERGE_TICKS);
    }

    @Override
    public Identifier getTexture(State state) {
        return TEXTURE;
    }
}
