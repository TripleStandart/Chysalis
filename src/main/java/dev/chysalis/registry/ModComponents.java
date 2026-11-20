package dev.chysalis.registry;

import dev.chysalis.Chysalis;
import dev.chysalis.block.ChiselCodecs;
import dev.chysalis.item.BagContents;
import dev.chysalis.item.BeamSettings;
import dev.chysalis.item.ShapedData;
import dev.chysalis.item.StampData;
import dev.chysalis.voxel.VoxelGrid;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Item data components (26.x replaces item NBT with typed components). */
public final class ModComponents {
    /** Material of a bit item. */
    public static final DataComponentType<BlockState> BIT_MATERIAL = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, Chysalis.id("bit_material"),
            DataComponentType.<BlockState>builder()
                    .persistent(BlockState.CODEC)
                    .networkSynchronized(ByteBufCodecs.idMapper(Block.BLOCK_STATE_REGISTRY))
                    .build());

    /** Full voxel design carried by a picked-up chiseled block. Treated as immutable: copy before editing. */
    public static final DataComponentType<VoxelGrid<BlockState>> VOXELS = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, Chysalis.id("voxels"),
            DataComponentType.<VoxelGrid<BlockState>>builder()
                    .persistent(ChiselCodecs.GRID)
                    .networkSynchronized(ChiselCodecs.GRID_STREAM)
                    .build());

    /** Bit Bag contents. */
    public static final DataComponentType<BagContents> BAG = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, Chysalis.id("bag"),
            DataComponentType.<BagContents>builder()
                    .persistent(BagContents.CODEC)
                    .networkSynchronized(BagContents.STREAM_CODEC)
                    .build());

    /** Stamp pattern + mode. */
    public static final DataComponentType<StampData> STAMP = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, Chysalis.id("stamp"),
            DataComponentType.<StampData>builder()
                    .persistent(StampData.CODEC)
                    .networkSynchronized(StampData.STREAM_CODEC)
                    .build());

    /** Beam Tool material, width and snapping. */
    public static final DataComponentType<BeamSettings> BEAM_SETTINGS = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, Chysalis.id("beam_settings"),
            DataComponentType.<BeamSettings>builder()
                    .persistent(BeamSettings.CODEC)
                    .networkSynchronized(BeamSettings.STREAM_CODEC)
                    .build());

    /** Material and shape of a carried Shaped Block. */
    public static final DataComponentType<ShapedData> SHAPED = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, Chysalis.id("shaped"),
            DataComponentType.<ShapedData>builder()
                    .persistent(ShapedData.CODEC)
                    .networkSynchronized(ShapedData.STREAM_CODEC)
                    .build());

    /** Bits kept in a picked-up Bit Vault (entries + chosen output material). */
    public static final DataComponentType<BagContents> VAULT = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, Chysalis.id("vault"),
            DataComponentType.<BagContents>builder()
                    .persistent(BagContents.CODEC)
                    .networkSynchronized(BagContents.STREAM_CODEC)
                    .build());

    private ModComponents() {}

    public static void init() {}
}
