package dev.chysalis.client.render;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LightLayer;

/**
 * Per-side light for the block-entity fallback renderer: each side takes the light in front of it
 * (a side facing away from a torch stays dark), plus whatever a dynamic-lights mod adds at the block
 * (seen as extra block light in the vanilla light value of the block entity).
 */
final class FaceLight {
    private FaceLight() {}

    /** Packed light per FaceMesher direction (0 +Y, 1 -Y, 2 +X, 3 -X, 4 +Z, 5 -Z). */
    static int[] of(BlockAndTintGetter level, BlockPos pos, int lightCoords) {
        int dynBlock = (lightCoords >> 4) & 0xF;
        int staticBlock = level.getBrightness(LightLayer.BLOCK, pos);
        int extra = Math.max(0, dynBlock - staticBlock);
        int[] out = new int[6];
        for (int d = 0; d < 6; d++) {
            BlockPos n = pos.relative(MaterialAppearance.DIRS[d]);
            int sky = level.getBrightness(LightLayer.SKY, n);
            int block = Math.min(15, level.getBrightness(LightLayer.BLOCK, n) + extra);
            out[d] = sky << 20 | block << 4;
        }
        return out;
    }

    /** Direction index of a normal (largest component). */
    static int dir(float nx, float ny, float nz) {
        float ax = Math.abs(nx), ay = Math.abs(ny), az = Math.abs(nz);
        if (ay >= ax && ay >= az) return ny >= 0 ? 0 : 1;
        if (ax >= az) return nx >= 0 ? 2 : 3;
        return nz >= 0 ? 4 : 5;
    }

    static Direction direction(int d) {
        return MaterialAppearance.DIRS[d];
    }
}
