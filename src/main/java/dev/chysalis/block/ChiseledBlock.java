package dev.chysalis.block;

import dev.chysalis.registry.ModComponents;
import dev.chysalis.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * The chiseled block: a 16^3 voxel grid in a block entity. Implements {@link EntityBlock} on a plain
 * {@link Block} (not BaseEntityBlock) because 26.3 removed block codecs.
 * Rendering is done by the block entity renderer; the block model itself is empty.
 */
public class ChiseledBlock extends Block implements EntityBlock {
    public ChiseledBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(dev.chysalis.logic.BitLight.LIGHT, 0));
    }

    @Override
    protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(dev.chysalis.logic.BitLight.LIGHT);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ChiseledBlockEntity(pos, state);
    }

    /** Grass spreads over / dies on dirt and grass bits (cheap check when there is none). */
    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return true;
    }

    @Override
    protected void randomTick(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos,
                              net.minecraft.util.RandomSource random) {
        dev.chysalis.logic.GrassGrowth.tickChiseled(level, pos, random);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        // world generation (mob spawning, features) asks across chunk borders, where block entities can't be read
        // safely (vanilla logs an error per read); a full block is a fine stand-in there
        if (level instanceof net.minecraft.server.level.WorldGenRegion) return Shapes.block();
        return level.getBlockEntity(pos) instanceof ChiseledBlockEntity be ? be.shape() : Shapes.block();
    }

    /** Mining speed follows the block's main material (a carved obsidian block stays hard to mine). */
    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof ChiseledBlockEntity be) {
            BlockState main = be.mainMaterial();
            if (main != null) return main.getDestroyProgress(player, level, pos);
        }
        return super.getDestroyProgress(state, player, level, pos);
    }

    /** Mining drops the block as an item that keeps the whole design. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        BlockEntity be = params.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        if (be instanceof ChiseledBlockEntity cbe && cbe.gridView().filledCount() > 0) {
            ItemStack stack = new ItemStack(ModItems.CHISELED_BLOCK);
            stack.set(ModComponents.VOXELS, cbe.copyGrid());
            return List.of(stack);
        }
        return List.of();
    }
}
