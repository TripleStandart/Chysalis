package dev.chysalis.client.compat;

import dev.chysalis.Chysalis;
import dev.chysalis.block.ChiseledBlock;
import dev.chysalis.block.ChiseledBlockEntity;
import dev.chysalis.block.ShapedBlock;
import dev.chysalis.block.ShapedBlockEntity;
import dev.chysalis.logic.ShapeTrade;
import dev.chysalis.voxel.VoxelGrid;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.config.IPluginConfig;

import java.util.ArrayList;
import java.util.List;

/**
 * Jade integration (optional, "jade" entrypoint): looking at a chiseled block lists its bits per
 * material (mixed blocks included); a shaped block shows its material and shape. Client side only:
 * the block entities already sync their data for rendering.
 */
public class JadePlugin implements IWailaPlugin {
    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(Bits.INSTANCE, ChiseledBlock.class);
        registration.registerBlockComponent(Bits.INSTANCE, ShapedBlock.class);
    }

    enum Bits implements IBlockComponentProvider {
        INSTANCE;

        private static final Identifier UID = Chysalis.id("bits");
        private static final int MAX_LINES = 8;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (accessor.getBlockEntity() instanceof ChiseledBlockEntity be) {
                VoxelGrid<BlockState> g = be.gridView();
                int[] counts = g.counts();
                List<Integer> order = new ArrayList<>();
                for (int i = 1; i < counts.length; i++) if (counts[i] > 0) order.add(i);
                order.sort((a, b) -> counts[b] - counts[a]);
                tooltip.add(Component.translatable("chysalis.jade.total", g.filledCount(), order.size())
                        .withStyle(ChatFormatting.GRAY));
                int shown = 0;
                for (int i : order) {
                    if (shown++ >= MAX_LINES && !accessor.showDetails()) {
                        tooltip.add(Component.translatable("chysalis.jade.more", order.size() - MAX_LINES)
                                .withStyle(ChatFormatting.DARK_GRAY));
                        break;
                    }
                    tooltip.add(Component.translatable("chysalis.jade.line", counts[i], g.palette().get(i - 1).getBlock().getName()));
                }
            } else if (accessor.getBlockEntity() instanceof ShapedBlockEntity be && be.data() != null) {
                tooltip.add(Component.translatable("chysalis.jade.shaped",
                        Component.translatable("chysalis.shape." + be.data().shape()),
                        be.data().material().getBlock().getName()).withStyle(ChatFormatting.GRAY));
                tooltip.add(Component.translatable("chysalis.jade.line", ShapeTrade.smoothValue(be.data().shape()),
                        be.data().material().getBlock().getName()));
            }
        }

        @Override
        public Identifier getUid() {
            return UID;
        }
    }
}
