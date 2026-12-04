package dev.chysalis.block;

import dev.chysalis.item.ShapedData;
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

/** Smooth shaped block made by the Block Shaper (rendered by ShapedBlockRenderer). */
public class ShapedBlock extends Block implements EntityBlock {
    public ShapedBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(dev.chysalis.logic.BitLight.LIGHT, 0));
    }

    @Override
    protected void createBlockStateDefinition(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(dev.chysalis.logic.BitLight.LIGHT);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ShapedBlockEntity(pos, state);
    }

    /** Grass spreads over / dies on dirt and grass bits (cheap check when there is none). */
    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return true;
    }

    @Override
    protected void randomTick(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos,
                              net.minecraft.util.RandomSource random) {
        dev.chysalis.logic.GrassGrowth.tickShaped(level, pos, random);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        // world generation (mob spawning, features) asks across chunk borders, where block entities can't be read
        // safely (vanilla logs an error per read); a full block is a fine stand-in there
        if (level instanceof net.minecraft.server.level.WorldGenRegion) return Shapes.block();
        return level.getBlockEntity(pos) instanceof ShapedBlockEntity be ? be.shape() : Shapes.block();
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof ShapedBlockEntity be) {
            return be.data().material().getDestroyProgress(player, level, pos);
        }
        return super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        BlockEntity be = params.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        if (be instanceof ShapedBlockEntity sbe) {
            ItemStack stack = new ItemStack(ModItems.SHAPED_BLOCK);
            stack.set(ModComponents.SHAPED, new ShapedData(sbe.data().material(), sbe.data().shape(), sbe.data().rough()));
            return List.of(stack);
        }
        return List.of();
    }
}
