package dev.chysalis.registry;

import dev.chysalis.Chysalis;
import dev.chysalis.block.BeamBlock;
import dev.chysalis.block.ChiseledBlock;
import dev.chysalis.block.ShapedBlock;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class ModBlocks {
    public static final ResourceKey<Block> CHISELED_KEY = key("chiseled");
    public static final ResourceKey<Block> SHAPED_KEY = key("shaped");
    public static final ResourceKey<Block> BEAM_KEY = key("beam");
    public static final ResourceKey<Block> FROSTED_GLASS_KEY = key("frosted_glass");
    public static final ResourceKey<Block> BITCRUSHER_KEY = key("bitcrusher");
    public static final ResourceKey<Block> BIT_VAULT_KEY = key("bit_vault");

    /** Bit Vault: large bit storage that nearby players build from. */
    public static final dev.chysalis.block.BitVaultBlock BIT_VAULT = Registry.register(BuiltInRegistries.BLOCK,
            BIT_VAULT_KEY, new dev.chysalis.block.BitVaultBlock(BlockBehaviour.Properties.of()
                    .setId(BIT_VAULT_KEY)
                    .mapColor(net.minecraft.world.level.material.MapColor.WOOD)
                    .strength(2.5f, 6.0f)
                    .sound(SoundType.WOOD)));

    /** Bitcrusher: turns chiseled / shaped blocks and add-on pieces back into bits and full blocks. */
    public static final dev.chysalis.block.BitcrusherBlock BITCRUSHER = Registry.register(BuiltInRegistries.BLOCK,
            BITCRUSHER_KEY, new dev.chysalis.block.BitcrusherBlock(BlockBehaviour.Properties.of()
                    .setId(BITCRUSHER_KEY)
                    .mapColor(net.minecraft.world.level.material.MapColor.STONE)
                    .requiresCorrectToolForDrops()
                    .strength(3.5f, 6.0f)
                    .sound(SoundType.STONE)));

    /** Frosted Glass: frameless milky glass for chiseled window frames and patterns. */
    public static final dev.chysalis.block.FrostedGlassBlock FROSTED_GLASS = Registry.register(BuiltInRegistries.BLOCK,
            FROSTED_GLASS_KEY, new dev.chysalis.block.FrostedGlassBlock(BlockBehaviour.Properties
                    .ofFullCopy(net.minecraft.world.level.block.Blocks.GLASS).setId(FROSTED_GLASS_KEY)));

    /** Chiseled / shaped blocks shine with their glowing bits (BitLight). */
    private static final java.util.function.ToIntFunction<net.minecraft.world.level.block.state.BlockState> LIGHT_OF =
            st -> st.hasProperty(dev.chysalis.logic.BitLight.LIGHT) ? st.getValue(dev.chysalis.logic.BitLight.LIGHT) : 0;

    public static final ChiseledBlock CHISELED = Registry.register(BuiltInRegistries.BLOCK, CHISELED_KEY,
            new ChiseledBlock(BlockBehaviour.Properties.of()
                    .setId(CHISELED_KEY)
                    .strength(1.5f, 6.0f)
                    .sound(SoundType.STONE)
                    .noOcclusion()
                    .forceSolidOn()
                    .lightLevel(LIGHT_OF)
                    .dynamicShape()));

    /** Smooth shape from the Block Shaper (hardness 1 like the spec). */
    public static final ShapedBlock SHAPED = Registry.register(BuiltInRegistries.BLOCK, SHAPED_KEY,
            new ShapedBlock(BlockBehaviour.Properties.of()
                    .setId(SHAPED_KEY)
                    .strength(1.0f, 6.0f)
                    .sound(SoundType.STONE)
                    .noOcclusion()
                    .forceSolidOn()
                    .lightLevel(LIGHT_OF)
                    .dynamicShape()));

    /** Invisible beam collision cell; unbreakable except with the Crowbar. */
    public static final BeamBlock BEAM = Registry.register(BuiltInRegistries.BLOCK, BEAM_KEY,
            new BeamBlock(BlockBehaviour.Properties.of()
                    .setId(BEAM_KEY)
                    .strength(-1.0f, 3_600_000.0f)
                    .sound(SoundType.WOOD)
                    .noOcclusion()
                    .forceSolidOn()
                    .dynamicShape()));

    private ModBlocks() {}

    private static ResourceKey<Block> key(String name) {
        return ResourceKey.create(Registries.BLOCK, Chysalis.id(name));
    }

    public static void init() {}
}
