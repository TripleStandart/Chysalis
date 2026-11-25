package dev.chysalis.item;

import dev.chysalis.block.ShapedBlockEntity;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.voxel.ShapeExpr;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;

/**
 * A carried shaped block. Placing it orients the shape by the placer's facing (high side away from them),
 * upside down when placed against the underside of a block.
 */
public class ShapedBlockItem extends BlockItem {
    public ShapedBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        ShapedData sd = context.getItemInHand().get(ModComponents.SHAPED);
        if (sd == null) return InteractionResult.FAIL;
        int turn = ShapeExpr.turnFromYaw(context.getRotation());
        boolean flip = context.getClickedFace() == Direction.DOWN;
        InteractionResult r = super.place(context);
        if (!context.getLevel().isClientSide()
                && context.getLevel().getBlockEntity(context.getClickedPos()) instanceof ShapedBlockEntity be) {
            // an imperfect (naturally chiseled) shape stays as imperfect, with a new pattern each time
            be.setData(new ShapedBlockEntity.Data(sd.material(), sd.shape(), turn, flip, sd.rough(),
                    sd.rough() > 0 ? context.getLevel().getRandom().nextInt() : 0));
        }
        return r;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, net.minecraft.world.item.component.TooltipDisplay display,
                                java.util.function.Consumer<Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
        ShapedData sd = stack.get(ModComponents.SHAPED);
        if (sd != null && sd.rough() > 0) {
            tooltip.accept(Component.translatable("chysalis.shaped.rough", sd.rough()).withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }

    @Override
    public Component getName(ItemStack stack) {
        ShapedData sd = stack.get(ModComponents.SHAPED);
        if (sd == null) return super.getName(stack);
        return Component.translatable("item.chysalis.shaped.named",
                Component.translatable("chysalis.shape." + sd.shape()), sd.material().getBlock().getName());
    }
}
