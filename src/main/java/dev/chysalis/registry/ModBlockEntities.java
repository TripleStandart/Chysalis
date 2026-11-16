package dev.chysalis.registry;

import dev.chysalis.Chysalis;
import dev.chysalis.block.BeamBlockEntity;
import dev.chysalis.block.ChiseledBlockEntity;
import dev.chysalis.block.ShapedBlockEntity;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {
    public static final BlockEntityType<ChiseledBlockEntity> CHISELED = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, Chysalis.id("chiseled"),
            FabricBlockEntityTypeBuilder.create(ChiseledBlockEntity::new, ModBlocks.CHISELED).build());

    public static final BlockEntityType<ShapedBlockEntity> SHAPED = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, Chysalis.id("shaped"),
            FabricBlockEntityTypeBuilder.create(ShapedBlockEntity::new, ModBlocks.SHAPED).build());

    public static final BlockEntityType<BeamBlockEntity> BEAM = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, Chysalis.id("beam"),
            FabricBlockEntityTypeBuilder.create(BeamBlockEntity::new, ModBlocks.BEAM).build());

    private ModBlockEntities() {}

    public static void init() {}
}
