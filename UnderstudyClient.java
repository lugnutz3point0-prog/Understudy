package dev.understudy.client;

import dev.understudy.ModContent;
import dev.understudy.core.Rig;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.render.BlockRenderLayer;

public final class UnderstudyClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityModelLayerRegistry.registerModelLayer(UnderstudyRenderer.LAYER, () -> Models.build(Rig.understudy()));
        EntityModelLayerRegistry.registerModelLayer(MiteRenderer.LAYER, () -> Models.build(Rig.mite()));
        EntityRendererRegistry.register(ModContent.UNDERSTUDY, UnderstudyRenderer::new);
        EntityRendererRegistry.register(ModContent.MITE, MiteRenderer::new);
        BlockRenderLayerMap.putBlock(ModContent.TALLY, BlockRenderLayer.CUTOUT);
    }
}
