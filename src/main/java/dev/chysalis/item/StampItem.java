package dev.chysalis.item;

import dev.chysalis.registry.ModComponents;
import dev.chysalis.voxel.StampPattern;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/** Stamp: copy the carved relief of one side and stamp it onto another side (or reset a side). */
public class StampItem extends Item {
    public StampItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        StampData d = stack.getOrDefault(ModComponents.STAMP, StampData.EMPTY);
        tooltip.accept(Component.translatable(d.reset() ? "item.chysalis.stamp.mode_reset" : "item.chysalis.stamp.mode_carve")
                .withStyle(ChatFormatting.GOLD));
        tooltip.accept((d.hasPattern()
                ? Component.translatable("item.chysalis.stamp.saved", StampPattern.total(d.pattern()))
                : Component.translatable("item.chysalis.stamp.none")).withStyle(ChatFormatting.YELLOW));
        Tips.lines("stamp", 4, tooltip);
    }
}
