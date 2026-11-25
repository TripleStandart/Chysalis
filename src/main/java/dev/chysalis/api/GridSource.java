package dev.chysalis.api;

import dev.chysalis.voxel.VoxelGrid;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Builds the bits of a "recipe" chiseled block (see {@link ChysalisApi#placeRecipe}). Must be a pure
 * function of its arguments: it runs on the server and on every client, on any thread (chunk building,
 * collision), possibly more than once, and must return the same grid each time.
 *
 * @since 0.5.0
 */
@FunctionalInterface
public interface GridSource {
    /**
     * @param materials the recipe's materials (index 0 = main material)
     * @param params    the recipe's numbers, meaning defined by the source
     * @return the grid; null or empty means "show the main material as a full block"
     */
    VoxelGrid<BlockState> build(List<BlockState> materials, int[] params);
}
