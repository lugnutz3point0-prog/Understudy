package dev.understudy;

import dev.understudy.entity.MiteEntity;
import dev.understudy.entity.UnderstudyEntity;
import dev.understudy.world.TallyBlock;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.sound.SoundEvent;

public final class ModContent {
    public static final RegistryKey<EntityType<?>> UNDERSTUDY_KEY =
            RegistryKey.of(RegistryKeys.ENTITY_TYPE, UnderstudyMod.id("understudy"));
    public static final RegistryKey<EntityType<?>> MITE_KEY =
            RegistryKey.of(RegistryKeys.ENTITY_TYPE, UnderstudyMod.id("mite"));
    public static final RegistryKey<Block> TALLY_KEY =
            RegistryKey.of(RegistryKeys.BLOCK, UnderstudyMod.id("tally"));

    public static final EntityType<UnderstudyEntity> UNDERSTUDY = register(UNDERSTUDY_KEY,
            EntityType.Builder.create(UnderstudyEntity::new, SpawnGroup.MISC)
                    .dimensions(0.6f, 2.9f).makeFireImmune().maxTrackingRange(10));

    public static final EntityType<MiteEntity> MITE = register(MITE_KEY,
            EntityType.Builder.create(MiteEntity::new, SpawnGroup.MISC)
                    .dimensions(0.4f, 0.25f).maxTrackingRange(6));

    public static final Block TALLY = new TallyBlock(AbstractBlock.Settings.create()
            .noCollision().breakInstantly().replaceable().nonOpaque().dropsNothing().registryKey(TALLY_KEY));

    public static final SoundEvent BREATH = sound("breath");
    public static final SoundEvent CLICK = sound("click");
    public static final SoundEvent CHITTER = sound("chitter");
    public static final SoundEvent DEATH = sound("death");

    private static <T extends Entity> EntityType<T> register(RegistryKey<EntityType<?>> key, EntityType.Builder<T> b) {
        return Registry.register(Registries.ENTITY_TYPE, key, b.build(key));
    }

    private static SoundEvent sound(String name) {
        return Registry.register(Registries.SOUND_EVENT, UnderstudyMod.id(name), SoundEvent.of(UnderstudyMod.id(name)));
    }

    static void register() {
        Registry.register(Registries.BLOCK, TALLY_KEY, TALLY);
        FabricDefaultAttributeRegistry.register(UNDERSTUDY, UnderstudyEntity.createAttributes());
        FabricDefaultAttributeRegistry.register(MITE, MiteEntity.createAttributes());
    }
}
