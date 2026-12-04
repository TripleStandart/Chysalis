package dev.chysalis.registry;

import dev.chysalis.Chysalis;
import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.item.BagContents;
import dev.chysalis.item.BeamSettings;
import dev.chysalis.item.BeamToolItem;
import dev.chysalis.item.BitBagItem;
import dev.chysalis.item.BitItem;
import dev.chysalis.item.BlockShaperItem;
import dev.chysalis.item.BlueprintItem;
import dev.chysalis.item.ChiselItem;
import dev.chysalis.item.ChiseledBlockItem;
import dev.chysalis.item.CrowbarItem;
import dev.chysalis.item.ShapedBlockItem;
import dev.chysalis.item.StampData;
import dev.chysalis.item.StampItem;
import dev.chysalis.item.WrenchItem;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

import java.util.List;
import java.util.function.Function;

public final class ModItems {
    public static final ChiselItem CHISEL = register("chisel", ChiselItem::new,
            new Item.Properties().durability(ChysalisConfig.chiselUses));
    public static final WrenchItem WRENCH = register("wrench", WrenchItem::new,
            new Item.Properties().durability(ChysalisConfig.wrenchUses));
    public static final dev.chysalis.item.WandItem WAND = register("wand", dev.chysalis.item.WandItem::new,
            new Item.Properties().stacksTo(1));
    /** 64 per stack (vanilla limit); bulk storage is the Bit Bag (decision: C&B-style bag-first design). */
    public static final BitItem BIT = register("bit", BitItem::new, new Item.Properties().stacksTo(99)); // 99 is the most an item stack can hold
    public static final BitBagItem BIT_BAG = register("bit_bag", BitBagItem::new,
            new Item.Properties().stacksTo(1).component(ModComponents.BAG, BagContents.EMPTY));
    public static final ChiseledBlockItem CHISELED_BLOCK = register("chiseled",
            p -> new ChiseledBlockItem(ModBlocks.CHISELED, p),
            new Item.Properties().stacksTo(64).useBlockDescriptionPrefix());
    public static final BlockShaperItem SHAPER = register("shaper", BlockShaperItem::new,
            new Item.Properties().durability(ChysalisConfig.shaperUses));
    public static final ShapedBlockItem SHAPED_BLOCK = register("shaped",
            p -> new ShapedBlockItem(ModBlocks.SHAPED, p),
            new Item.Properties().stacksTo(64).useBlockDescriptionPrefix());
    public static final StampItem STAMP = register("stamp", StampItem::new,
            new Item.Properties().stacksTo(1).component(ModComponents.STAMP, StampData.EMPTY));
    public static final BlueprintItem BLUEPRINT = register("blueprint", BlueprintItem::new,
            new Item.Properties().stacksTo(1));
    public static final BeamToolItem BEAM_TOOL = register("beam_tool", BeamToolItem::new,
            new Item.Properties().stacksTo(1).component(ModComponents.BEAM_SETTINGS, BeamSettings.DEFAULT));
    public static final CrowbarItem CROWBAR = register("crowbar", CrowbarItem::new,
            new Item.Properties().durability(ChysalisConfig.crowbarUses));

    public static final net.minecraft.world.item.BlockItem FROSTED_GLASS = register("frosted_glass",
            p -> new net.minecraft.world.item.BlockItem(ModBlocks.FROSTED_GLASS, p),
            new Item.Properties().useBlockDescriptionPrefix());

    public static final net.minecraft.world.item.BlockItem BITCRUSHER = register("bitcrusher",
            p -> new net.minecraft.world.item.BlockItem(ModBlocks.BITCRUSHER, p) {
                @Override
                public void appendHoverText(net.minecraft.world.item.ItemStack stack, TooltipContext context,
                                            net.minecraft.world.item.component.TooltipDisplay display,
                                            java.util.function.Consumer<net.minecraft.network.chat.Component> tooltip,
                                            net.minecraft.world.item.TooltipFlag flag) {
                    dev.chysalis.item.Tips.lines("bitcrusher", 4, tooltip);
                }
            },
            new Item.Properties().useBlockDescriptionPrefix());

    public static final net.minecraft.world.item.BlockItem BIT_VAULT = register("bit_vault",
            p -> new net.minecraft.world.item.BlockItem(ModBlocks.BIT_VAULT, p) {
                @Override
                public void appendHoverText(net.minecraft.world.item.ItemStack stack, TooltipContext context,
                                            net.minecraft.world.item.component.TooltipDisplay display,
                                            java.util.function.Consumer<net.minecraft.network.chat.Component> tooltip,
                                            net.minecraft.world.item.TooltipFlag flag) {
                    BagContents c = stack.get(ModComponents.VAULT);
                    if (c != null && c.total() > 0) {
                        tooltip.accept(net.minecraft.network.chat.Component.translatable("item.chysalis.bit_vault.holds",
                                c.total(), c.entries().size()).withStyle(net.minecraft.ChatFormatting.GOLD));
                    }
                    dev.chysalis.item.Tips.lines("bit_vault", 4, tooltip);
                }
            },
            new Item.Properties().stacksTo(1).useBlockDescriptionPrefix());

    private ModItems() {}

    private static <T extends Item> T register(String name, Function<Item.Properties, T> factory, Item.Properties props) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Chysalis.id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.setId(key)));
    }

    /** Every tool, in creative-tab order (also used by /chysalis tools). */
    public static List<Item> tools() {
        return List.of(CHISEL, WRENCH, WAND, BIT_BAG, SHAPER, STAMP, BLUEPRINT, BEAM_TOOL, CROWBAR);
    }

    public static void init() {}
}
