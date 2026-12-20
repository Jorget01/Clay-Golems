package dev.jorget.clayguardians.client;

import dev.jorget.clayguardians.ClayGuardians;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class ClayGuardiansClient implements ClientModInitializer {
    static final ModelLayerLocation LAYER = new ModelLayerLocation(ClayGuardians.id("clay_guardian"), "main");

    @Override public void onInitializeClient() {
        EntityModelLayerRegistry.registerModelLayer(LAYER, GuardianModel::layer);
        EntityRendererRegistry.register(ClayGuardians.GUARDIAN, GuardianRenderer::new);
    }
}
