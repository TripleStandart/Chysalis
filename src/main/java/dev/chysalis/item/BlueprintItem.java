package dev.chysalis.item;

import dev.chysalis.registry.ModComponents;
import dev.chysalis.voxel.VoxelGrid;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

import java.util.ArrayList;
import java.util.List;

/** Blueprint: saves a chiseled block's whole design (component chysalis:voxels) and rebuilds it for bits. */
public class BlueprintItem extends Item {
    public BlueprintItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        VoxelGrid<BlockState> g = stack.get(ModComponents.VOXELS);
        if (g != null) {
            tooltip.accept(Component.translatable("item.chysalis.blueprint.design", g.filledCount()).withStyle(ChatFormatting.GOLD));
            int[] counts = g.counts();
            List<Integer> order = new ArrayList<>();
            for (int i = 1; i < counts.length; i++) order.add(i);
            order.sort((a, b) -> counts[b] - counts[a]);
            for (int k = 0; k < Math.min(4, order.size()); k++) {
                int m = order.get(k);
                tooltip.accept(Component.translatable("item.chysalis.bit_bag.line", counts[m],
                        g.palette().get(m - 1).getBlock().getName()).withStyle(ChatFormatting.GRAY));
            }
            if (order.size() > 4) {
                tooltip.accept(Component.translatable("item.chysalis.blueprint.more", order.size() - 4).withStyle(ChatFormatting.DARK_GRAY));
            }
        } else {
            tooltip.accept(Component.translatable("item.chysalis.blueprint.empty").withStyle(ChatFormatting.YELLOW));
        }
        Tips.lines("blueprint", 4, tooltip);
    }
}
