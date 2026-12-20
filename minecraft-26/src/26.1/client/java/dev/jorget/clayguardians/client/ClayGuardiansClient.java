package dev.jorget.clayguardians.client;

import dev.jorget.clayguardians.ClayGuardians;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import dev.jorget.clayguardians.Guardian;

public final class ClayGuardiansClient implements ClientModInitializer {
    static final ModelLayerLocation LAYER = new ModelLayerLocation(ClayGuardians.id("clay_guardian"), "main");

    @Override public void onInitializeClient() {
        ModelLayerRegistry.registerModelLayer(LAYER, GuardianModel::layer);
        EntityRendererProvider<Guardian> renderer = GuardianRenderer::new;
        EntityRendererRegistry.register(ClayGuardians.GUARDIAN, renderer);
    }
}
