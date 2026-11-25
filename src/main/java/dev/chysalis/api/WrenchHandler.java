package dev.chysalis.api;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Lets an add-on use the Chysalis Wrench on blocks Chysalis itself cannot turn (anything that is not
 * chiseled or shaped). Called on the server, in registration order; the first handler that returns
 * true takes the click and Chysalis shows no message.
 *
 * @since 0.3.9
 */
@FunctionalInterface
public interface WrenchHandler {
    /** Which wrench action was used: sneak + use mirrors, attack turns back. */
    enum Action { TURN, TURN_BACK, MIRROR }

    boolean onWrench(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state, Direction face, Action action);
}
