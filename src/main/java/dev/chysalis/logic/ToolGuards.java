package dev.chysalis.logic;

import dev.chysalis.item.BeamToolItem;
import dev.chysalis.item.BlockShaperItem;
import dev.chysalis.item.BlueprintItem;
import dev.chysalis.item.ChiselItem;
import dev.chysalis.item.CrowbarItem;
import dev.chysalis.item.StampItem;
import dev.chysalis.item.WrenchItem;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;

/**
 * Left-clicking with a Chysalis tool is a tool action, never block breaking.
 * This server-side guard stops vanilla mining; the client side sends the action (ClientInput) and
 * cancels the attack so no break packet is sent. Callbacks fire on both logical sides (also in
 * singleplayer), so each one checks which side it runs on.
 */
public final class ToolGuards {
    private ToolGuards() {}

    public static boolean isLeftClickTool(Item item) {
        return item instanceof ChiselItem || item instanceof WrenchItem || item instanceof BlockShaperItem
                || item instanceof StampItem || item instanceof BlueprintItem || item instanceof BeamToolItem
                || item instanceof CrowbarItem;
    }

    public static void init() {
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
            if (level.isClientSide()) return InteractionResult.PASS;
            return isLeftClickTool(player.getItemInHand(hand).getItem()) ? InteractionResult.FAIL : InteractionResult.PASS;
        });
    }
}
