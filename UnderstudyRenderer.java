package dev.understudy.client;

import dev.understudy.UnderstudyMod;
import dev.understudy.core.Animator;
import dev.understudy.entity.UnderstudyEntity;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.MobEntityRenderer;
import net.minecraft.client.render.entity.feature.EyesFeatureRenderer;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

public class UnderstudyRenderer extends MobEntityRenderer<UnderstudyEntity, UnderstudyRenderState, UnderstudyModel> {
    static final EntityModelLayer LAYER = new EntityModelLayer(UnderstudyMod.id("understudy"), "main");
    private static final Identifier TEXTURE = UnderstudyMod.id("textures/entity/understudy.png");
    private static final RenderLayer EYES = RenderLayers.eyes(UnderstudyMod.id("textures/entity/understudy_eyes.png"));

    public UnderstudyRenderer(EntityRendererFactory.Context context) {
        super(context, new UnderstudyModel(context.getPart(LAYER)), 0.5f);
        addFeature(new EyesFeatureRenderer<UnderstudyRenderState, UnderstudyModel>(this) {
            @Override
            public RenderLayer getEyesTexture() {
                return EYES;
            }
        });
    }

    @Override
    public UnderstudyRenderState createRenderState() {
        return new UnderstudyRenderState();
    }

    @Override
    public void updateRenderState(UnderstudyEntity entity, UnderstudyRenderState state, float tickDelta) {
        super.updateRenderState(entity, state, tickDelta);
        Animator.Input in = state.anim;
        in.age = state.age;
        in.limbPhase = state.limbSwingAnimationProgress;
        in.limbSpeed = state.limbSwingAmplitude;
        in.headYaw = (float) Math.toRadians(MathHelper.wrapDegrees(state.relativeHeadYaw));
        in.headPitch = (float) Math.toRadians(state.pitch);
        in.stalk = MathHelper.lerp(tickDelta, entity.lastStalkBlend, entity.stalkBlend);
        in.stare = MathHelper.lerp(tickDelta, entity.lastStareBlend, entity.stareBlend);
        in.crouch = MathHelper.lerp(tickDelta, entity.lastCrouchBlend, entity.crouchBlend);
        in.climb = MathHelper.lerp(tickDelta, entity.lastClimbBlend, entity.climbBlend);
        in.awareness = entity.awareness();
        in.attack = entity.swingAge < 0 ? -1
                : Math.min(1, (entity.swingAge + tickDelta) / UnderstudyEntity.SWING_TICKS);
        in.dying = entity.isDying() ? entity.dyingTicks() + tickDelta : -1;
    }

    @Override
    public Identifier getTexture(UnderstudyRenderState state) {
        return TEXTURE;
    }
}
