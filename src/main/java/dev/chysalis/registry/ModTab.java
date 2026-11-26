package dev.chysalis.registry;

import dev.chysalis.Chysalis;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

public final class ModTab {
    public static final ResourceKey<CreativeModeTab> KEY =
            ResourceKey.create(Registries.CREATIVE_MODE_TAB, Chysalis.id("main"));

    private ModTab() {}

    public static void init() {
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, KEY, FabricCreativeModeTab.builder()
                .title(Component.translatable("itemGroup.chysalis"))
                .icon(() -> new ItemStack(ModItems.CHISEL))
                .displayItems((params, output) -> {
                    for (var tool : ModItems.tools()) output.accept(tool);
                    output.accept(ModItems.FROSTED_GLASS);
                    output.accept(ModItems.BITCRUSHER);
                    output.accept(ModItems.BIT_VAULT);
                    // a few sample bit stacks so creative players can try placing right away
                    for (var block : new net.minecraft.world.level.block.Block[]{
                            Blocks.STONE, Blocks.OAK_PLANKS, Blocks.GLASS, Blocks.GRASS_BLOCK, Blocks.GOLD_BLOCK}) {
                        ItemStack bits = new ItemStack(ModItems.BIT); // creative tabs only take single items (26.3)
                        bits.set(ModComponents.BIT_MATERIAL, block.defaultBlockState());
                        output.accept(bits);
                    }
                })
                .build());
    }
}
