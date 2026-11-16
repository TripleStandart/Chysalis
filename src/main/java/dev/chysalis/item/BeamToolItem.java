package dev.chysalis.item;

import dev.chysalis.registry.ModComponents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

/** Beam Tool: places free-angle square beams of any material between two points. */
public class BeamToolItem extends Item {
    public BeamToolItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        BeamSettings s = stack.getOrDefault(ModComponents.BEAM_SETTINGS, BeamSettings.DEFAULT);
        BlockState m = s.materialOrNull();
        tooltip.accept(Component.translatable("item.chysalis.beam_tool.beam", s.width(), s.width(),
                m == null ? Component.translatable("chysalis.beam.no_material") : m.getBlock().getName()).withStyle(ChatFormatting.GOLD));
        tooltip.accept(Component.translatable("item.chysalis.beam_tool.snap",
                Component.translatable("chysalis.beam.snap." + s.snap())).withStyle(ChatFormatting.YELLOW));
        Tips.lines("beam_tool", 2, tooltip);
    }
}
