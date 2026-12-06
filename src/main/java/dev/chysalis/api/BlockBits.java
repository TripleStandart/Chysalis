package dev.chysalis.api;

import net.minecraft.world.level.block.state.BlockState;

/**
 * Bits of a plain (non-chiseled) block of an add-on whose shape lives in its block state, e.g. Ripen's
 * generated terrain. Chysalis tools treat such a block like a chiseled block made of {@link #material}
 * bits in the shape of {@link #mask}: the first edit turns it into a normal chiseled block, with no extra
 * click and no block entity before that. Must be a pure function of the state (any thread).
 *
 * @since 0.6.0
 */
public interface BlockBits {
    /** The material the bits are made of. */
    BlockState material(BlockState state);

    /** 4096 voxels, 1 = solid, index {@code x + 16 * (y + 16 * z)}. */
    byte[] mask(BlockState state);

    /**
     * The mask of the block at a position, for shapes that depend on the neighbours (e.g. Ripen's rounded leaves).
     * Defaults to {@link #mask(BlockState)}. Called on the server thread with a live level.
     *
     * @since 0.7.1
     */
    default byte[] mask(net.minecraft.world.level.BlockGetter level, net.minecraft.core.BlockPos pos, BlockState state) {
        return mask(state);
    }
}
