package dev.chysalis.item;

import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.logic.ServerCompat;
import dev.chysalis.registry.ModComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Consumer;

/**
 * Bit Bag: stores bits of many materials (capacity setting bag_capacity, default 32 blocks).
 * Carved bits go into bags first; restoring and placing draw from bags too.
 * Right-click a block: place the selected material. Sneak + right-click: bag screen (client side).
 */
public class BitBagItem extends Item {
    public BitBagItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        BagContents bag = stack.getOrDefault(ModComponents.BAG, BagContents.EMPTY);
        tooltip.accept(Component.translatable("item.chysalis.bit_bag.fill", bag.total(), ChysalisConfig.bagCapacity)
                .withStyle(ChatFormatting.GOLD));
        BlockState sel = bag.selectedState();
        int shown = 0;
        for (BagContents.Entry e : bag.entries()) {
            if (shown++ >= 5) {
                tooltip.accept(Component.translatable("item.chysalis.bit_bag.more", bag.entries().size() - 5)
                        .withStyle(ChatFormatting.DARK_GRAY));
                break;
            }
            Component line = Component.translatable("item.chysalis.bit_bag.line", e.count(), e.state().getBlock().getName());
            tooltip.accept(e.state().equals(sel) ? line.copy().withStyle(ChatFormatting.YELLOW)
                    : line.copy().withStyle(ChatFormatting.GRAY));
        }
        Tips.lines("bit_bag", 3, tooltip);
    }
}
