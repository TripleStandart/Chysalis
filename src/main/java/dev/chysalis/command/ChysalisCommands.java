package dev.chysalis.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.chysalis.item.BagContents;
import dev.chysalis.logic.BitInventory;
import dev.chysalis.logic.ChiselRules;
import dev.chysalis.net.ClientCommandPayload;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.registry.ModItems;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.blocks.BlockStateArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;

/**
 * Chat commands (spec 20):
 * <ul>
 *   <li>{@code /chysalis bits <block> [count]} - bits of a material (Luanti /chisel_bits_give), gamemaster</li>
 *   <li>{@code /chysalis tools} - one of every tool, gamemaster</li>
 *   <li>{@code /chysalis tool <name>} - a single tool, gamemaster</li>
 *   <li>{@code /chysalis kit} - every tool plus a Bit Bag filled with test materials, gamemaster</li>
 *   <li>{@code /chysalis pad} - open the Chisel Pad on the aimed block (Luanti /chisel_pad), everyone</li>
 *   <li>{@code /chysalis recipes} - list the recipes (Luanti /chisel_bits_recipes), everyone</li>
 * </ul>
 */
public final class ChysalisCommands {
    private ChysalisCommands() {}

    private static boolean gm(CommandSourceStack src) {
        // VERIFY(26.3): permission API introduced in 1.21.11 ("source.permissions().hasPermission(...)").
        return src.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    public static void init() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            LiteralArgumentBuilder<CommandSourceStack> tool = Commands.literal("tool").requires(ChysalisCommands::gm);
            for (Item item : ModItems.tools()) {
                String name = BuiltInRegistries.ITEM.getKey(item).getPath();
                tool.then(Commands.literal(name).executes(ctx -> giveItems(ctx.getSource(), new ItemStack(item))));
            }
            dispatcher.register(Commands.literal("chysalis")
                    .then(Commands.literal("bits").requires(ChysalisCommands::gm)
                            .then(Commands.argument("block", BlockStateArgument.block(registryAccess))
                                    .executes(ctx -> giveBits(ctx.getSource(),
                                            BlockStateArgument.getBlock(ctx, "block").getState(), 4096))
                                    .then(Commands.argument("count", IntegerArgumentType.integer(1, 4096))
                                            .executes(ctx -> giveBits(ctx.getSource(),
                                                    BlockStateArgument.getBlock(ctx, "block").getState(),
                                                    IntegerArgumentType.getInteger(ctx, "count"))))))
                    .then(Commands.literal("tools").requires(ChysalisCommands::gm)
                            .executes(ctx -> giveItems(ctx.getSource(),
                                    ModItems.tools().stream().map(ItemStack::new).toArray(ItemStack[]::new))))
                    .then(tool)
                    .then(Commands.literal("kit").requires(ChysalisCommands::gm)
                            .executes(ctx -> kit(ctx.getSource())))
                    .then(Commands.literal("pad")
                            .executes(ctx -> {
                                ServerPlayNetworking.send(ctx.getSource().getPlayerOrException(), new ClientCommandPayload("pad"));
                                return 1;
                            }))
                    .then(Commands.literal("lie")
                            .executes(ctx -> {
                                ServerPlayNetworking.send(ctx.getSource().getPlayerOrException(), new ClientCommandPayload("lie"));
                                return 1;
                            }))
                    .then(Commands.literal("undo")
                            .executes(ctx -> {
                                ServerPlayer pl = ctx.getSource().getPlayerOrException();
                                net.minecraft.world.level.block.Block[] restored = new net.minecraft.world.level.block.Block[1];
                                ChiselRules.runAs(pl, pl.blockPosition(), () -> restored[0] = dev.chysalis.logic.UndoLog.undo(pl));
                                if (restored[0] == null) return 0;
                                net.minecraft.world.level.block.Block b = restored[0];
                                ctx.getSource().sendSuccess(() -> Component.translatable("chysalis.msg.undone", b.getName(),
                                        dev.chysalis.logic.BlockRules.id(b)), false);
                                return 1;
                            }))
                    .then(Commands.literal("block").requires(ChysalisCommands::gm)
                            .then(blockRule("allow", Boolean.TRUE, registryAccess))
                            .then(blockRule("deny", Boolean.FALSE, registryAccess))
                            .then(blockRule("auto", null, registryAccess)))
                    .then(Commands.literal("recipes")
                            .executes(ctx -> recipes(ctx.getSource())))
                    .then(Commands.literal("skills")
                            .executes(ctx -> skills(ctx.getSource()))
                            .then(Commands.literal("reload").requires(ChysalisCommands::gm)
                                    .executes(ctx -> {
                                        dev.chysalis.logic.Skills.load();
                                        for (ServerPlayer p : ctx.getSource().getServer().getPlayerList().getPlayers())
                                            dev.chysalis.logic.Skills.sync(p, true);
                                        ctx.getSource().sendSuccess(() -> Component.literal("Chysalis: chysalis-skills.json reloaded"), true);
                                        return 1;
                                    }))));
        });
    }

    /** /chysalis skills: what the player may do with each tool right now. */
    private static int skills(CommandSourceStack src) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        for (dev.chysalis.logic.Skills.Tool t : dev.chysalis.logic.Skills.Tool.values()) {
            var s = dev.chysalis.logic.Skills.of(p, t);
            String line = t.key() + ": " + (s.allowed() ? "allowed" : "LOCKED")
                    + (s.sizes() == null ? "" : ", sizes " + s.sizes())
                    + (s.modes() == null ? "" : ", modes " + s.modes())
                    + (s.shapes() == null ? "" : ", shapes " + s.shapes())
                    + ", natural " + dev.chysalis.logic.Skills.natural(p, t) + "%" + (s.locked() ? " (set by the rules)" : "");
            src.sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }

    /** /chysalis block allow|deny|auto <block>: the owner's override of the automatic detection. */
    private static LiteralArgumentBuilder<CommandSourceStack> blockRule(String name, Boolean rule,
                                                                        net.minecraft.commands.CommandBuildContext registryAccess) {
        return Commands.literal(name).then(Commands.argument("block", BlockStateArgument.block(registryAccess))
                .executes(ctx -> {
                    net.minecraft.world.level.block.Block b = BlockStateArgument.getBlock(ctx, "block").getState().getBlock();
                    dev.chysalis.logic.BlockRules.set(b, rule);
                    ctx.getSource().sendSuccess(() -> Component.translatable("chysalis.msg.block_rule." + name, b.getName()), true);
                    return 1;
                }));
    }

    private static int giveBits(CommandSourceStack source, BlockState state, int count) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Component why = ChiselRules.whyNot(player.level(), player.blockPosition(), state);
        if (why != null) {
            source.sendFailure(Component.translatable("chysalis.msg.give_unknown"));
            return 0;
        }
        BitInventory.give(player, Map.of(state, count));
        source.sendSuccess(() -> Component.translatable("chysalis.msg.gave_bits", count, state.getBlock().getName()), false);
        return count;
    }

    private static int giveItems(CommandSourceStack source, ItemStack... stacks) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        for (ItemStack s : stacks) {
            Component name = s.getHoverName();
            if (!player.getInventory().add(s)) dev.chysalis.logic.ServerCompat.dropAt(player, s);
            source.sendSuccess(() -> Component.translatable("chysalis.msg.gave_item", name), false);
        }
        return stacks.length;
    }

    /** Every tool plus a bag with 6 blocks' worth of stone, oak planks, glass, bricks and grass. */
    private static int kit(CommandSourceStack source) throws CommandSyntaxException {
        ItemStack bag = new ItemStack(ModItems.BIT_BAG);
        BagContents c = BagContents.EMPTY;
        for (var b : new net.minecraft.world.level.block.Block[]{
                Blocks.STONE, Blocks.OAK_PLANKS, Blocks.GLASS, Blocks.BRICKS, Blocks.GRASS_BLOCK}) {
            c = c.withCount(b.defaultBlockState(), 6 * 4096);
        }
        bag.set(ModComponents.BAG, c);
        ItemStack[] stacks = new ItemStack[ModItems.tools().size()];
        for (int i = 0; i < stacks.length; i++) {
            Item item = ModItems.tools().get(i);
            stacks[i] = item == ModItems.BIT_BAG ? bag : new ItemStack(item);
        }
        return giveItems(source, stacks);
    }

    private static int recipes(CommandSourceStack source) {
        String[] lines = {
                "Chisel:        . I / S .",
                "Wrench:        I . I / . I . / . I .",
                "Block Shaper:  I . I / . I . / S . .",
                "Stamp:         I I / . S",
                "Blueprint:     P P / P I",
                "Bit Bag:       L T L / L . L / L L L  (or W S W / W . W / W W W)",
                "Beam Tool:     I . . / S S S / . . I",
                "Crowbar:       I I / . I / . I",
                "Bitcrusher:    I H I / I G I / M C M",
                "Bit Vault:     I B I / B R B / I B I  (B = bit bag, R = barrel)",
                "Wand:          . . A / . C . / S . .  (A = amethyst shard, C = chisel)",
                "Frosted Glass: glass + sand (shapeless)",
                "I = iron ingot, S = stick, P = paper, L = leather, T = string, W = wool,",
                "H = hopper, G = grindstone, M = smooth stone, C = chisel"};
        for (String l : lines) source.sendSuccess(() -> Component.literal(l), false);
        return lines.length;
    }
}
