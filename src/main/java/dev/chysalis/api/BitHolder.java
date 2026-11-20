package dev.chysalis.api;

import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;

/**
 * For add-on block entities made of bits (e.g. Unfurl's chiseled doors): reports the bits of this block,
 * so {@link ChysalisApi#mainMaterial} and {@link ChysalisApi#bitCounts} (and through them Propagate and
 * other add-ons) treat it like a chiseled block.
 * @since 0.3.5
 */
public interface BitHolder {
    /** Bits per material of this block (world block only, not other parts of a multi-block piece). */
    Map<BlockState, Integer> chysalisBits();
}
