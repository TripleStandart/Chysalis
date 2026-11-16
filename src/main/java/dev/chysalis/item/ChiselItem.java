package dev.chysalis.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/**
 * Chisel: left-click carves voxels with the current brush, right-click restores voxels inside the block.
 * All interaction is driven client-side (dev.chysalis.client.ClientInput) and validated on the server
 * (dev.chysalis.logic.ChiselOps); the item class itself only carries durability and the tooltip.
 */
public class ChiselItem extends Item {
    public ChiselItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        Tips.lines("chisel", 5, tooltip);
    }
}
