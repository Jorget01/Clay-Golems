package dev.jorget.clayguardians;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;

public final class ClayGuardians implements ModInitializer {
    public static final String MOD_ID = "clayguardians";
    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(MOD_ID, path); }

    private static final ResourceKey<EntityType<?>> GUARDIAN_KEY =
            ResourceKey.create(Registries.ENTITY_TYPE, id("clay_guardian"));
    public static final EntityType<Guardian> GUARDIAN = Registry.register(BuiltInRegistries.ENTITY_TYPE,
            GUARDIAN_KEY, EntityType.Builder.<Guardian>of(Guardian::new, MobCategory.CREATURE)
                    .sized(0.9f, 1.49f).clientTrackingRange(8).build(GUARDIAN_KEY));

    public static final Item UNFIRED = statue("unfired_guardian", false);
    public static final Item FIRED = statue("fired_guardian", true);
    public static final Item MENDING_SLIP = simple("mending_slip");

    private static Item statue(String path, boolean fired) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(path));
        return Registry.register(BuiltInRegistries.ITEM, key,
                new GuardianFigurine(new Item.Properties().setId(key).stacksTo(16), fired));
    }

    private static Item simple(String path) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(path));
        return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key)));
    }

    @Override public void onInitialize() {
        FabricDefaultAttributeRegistry.register(GUARDIAN, Guardian.attributes());
        CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("tools_and_utilities"))).register(content -> {
            content.accept(UNFIRED);
            content.accept(FIRED);
        });
    }
}
