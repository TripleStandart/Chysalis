package dev.chysalis.item;

import dev.chysalis.registry.ModComponents;
import dev.chysalis.voxel.VoxelGrid;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Consumer;

/**
 * A picked-up chiseled block. The design travels in the {@code chysalis:voxels} component and is
 * restored by {@code ChiseledBlockEntity#applyImplicitComponents} when vanilla places the block.
 */
public class ChiseledBlockItem extends BlockItem {
    public ChiseledBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    /** An item without a design would place an invisible, shapeless block: refuse. */
    @Override
    public InteractionResult place(BlockPlaceContext context) {
        if (context.getItemInHand().get(ModComponents.VOXELS) == null) return InteractionResult.FAIL;
        return super.place(context);
    }

    /** "Chiseled &lt;main material&gt;" (spec 10). */
    @Override
    public Component getName(ItemStack stack) {
        VoxelGrid<BlockState> g = stack.get(ModComponents.VOXELS);
        BlockState main = g == null ? null : g.dominantMaterial();
        return main == null ? super.getName(stack) : Component.translatable("item.chysalis.chiseled.named", main.getBlock().getName());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        VoxelGrid<BlockState> g = stack.get(ModComponents.VOXELS);
        if (g == null) return;
        BlockState main = g.dominantMaterial();
        if (main != null) {
            tooltip.accept(Component.translatable("item.chysalis.chiseled.main", main.getBlock().getName())
                    .withStyle(ChatFormatting.GRAY));
        }
        tooltip.accept(Component.translatable("item.chysalis.chiseled.bits", g.filledCount(), g.palette().size())
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
