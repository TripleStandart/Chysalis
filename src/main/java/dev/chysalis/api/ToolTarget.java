package dev.chysalis.api;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Implemented by an add-on block that has its own right-click action (so Chysalis normally lets the block
 * handle right-clicks) but wants Chysalis' tools to work on it in some states, e.g. a workbench in a
 * "building" mode: bits are placed on it, the chisel and other tools act as on any block.
 * Asked on the client before Chysalis decides whether a right-click is the block's or the tool's.
 * @since 0.3.4
 */
public interface ToolTarget {
    /** True: Chysalis tools act at this click instead of passing the click on to the block. */
    boolean acceptsChysalisTools(BlockState state, BlockGetter level, BlockPos pos, BlockHitResult hit);
}
