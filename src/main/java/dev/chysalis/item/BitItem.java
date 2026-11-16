package dev.chysalis.item;

import dev.chysalis.registry.ModComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Consumer;

/**
 * One item type for all bits; the material lives in the {@code chysalis:bit_material} component, so
 * stacks of the same material merge. 4096 bits = one block. Right-click places voxels with the brush.
 */
public class BitItem extends Item {
    public BitItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        BlockState mat = stack.get(ModComponents.BIT_MATERIAL);
        return mat == null ? super.getName(stack)
                : Component.translatable("item.chysalis.bit.of", mat.getBlock().getName());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        Tips.lines("bit", 4, tooltip);
    }
}
