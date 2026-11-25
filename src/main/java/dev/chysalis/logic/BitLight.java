package dev.chysalis.logic;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

import java.util.Map;

/**
 * Light from glowing bits (glowstone, sea lanterns, lamps ...): a chiseled or shaped block shines with the
 * brightest of its materials, dimmer when only a few of those bits are left (one bit: about 2, an eighth of
 * a block or more: the material's full light).
 */
public final class BitLight {
    /** Block light of chiseled and shaped blocks (0..15), kept in sync with their bits. */
    public static final IntegerProperty LIGHT = IntegerProperty.create("light", 0, 15);

    private BitLight() {}

    public static int of(Map<BlockState, Integer> bits) {
        int best = 0;
        for (var e : bits.entrySet()) {
            int emission = e.getKey().getLightEmission();
            if (emission <= 0 || e.getValue() <= 0) continue;
            double share = Math.min(1.0, Math.cbrt(e.getValue() / 4096.0) * 2.0);
            best = Math.max(best, Math.min(emission, (int) Math.ceil(emission * share)));
        }
        return best;
    }
}
