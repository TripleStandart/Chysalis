package dev.chysalis.client;

import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Screen axes snapped to world axes when a panel opens (spec 16.1): fwd = dominant horizontal look
 * direction (vertical when looking steeply up / down, |dir.y| &gt; 0.75), right = screen right,
 * up = world up (or the horizontal forward direction when looking vertically).
 */
public record ScreenBasis(Direction right, Direction up, Direction fwd) {
    public static ScreenBasis of(Player player) {
        Vec3 look = player.getLookAngle();
        Direction horiz = player.getDirection();
        if (look.y > 0.75) return new ScreenBasis(horiz.getClockWise(), horiz.getOpposite(), Direction.UP);
        if (look.y < -0.75) return new ScreenBasis(horiz.getClockWise(), horiz, Direction.DOWN);
        return new ScreenBasis(horiz.getClockWise(), Direction.UP, horiz);
    }

    /** 0 = X, 1 = Y, 2 = Z. */
    public static int axis(Direction d) {
        return switch (d.getAxis()) {
            case X -> 0;
            case Y -> 1;
            case Z -> 2;
        };
    }

    public static int sign(Direction d) {
        return d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : -1;
    }
}
