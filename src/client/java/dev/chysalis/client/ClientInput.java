package dev.chysalis.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.chysalis.Chysalis;
import dev.chysalis.block.ChiseledBlockEntity;
import dev.chysalis.client.anim.ToolAnimations;
import dev.chysalis.client.anim.ToolAnimations.Kind;
import dev.chysalis.client.render.ClientBeams;
import dev.chysalis.item.BeamSettings;
import dev.chysalis.item.BeamToolItem;
import dev.chysalis.item.BitBagItem;
import dev.chysalis.item.BitItem;
import dev.chysalis.item.BlockShaperItem;
import dev.chysalis.item.BlueprintItem;
import dev.chysalis.item.ChiselItem;
import dev.chysalis.item.CrowbarItem;
import dev.chysalis.item.StampItem;
import dev.chysalis.item.WrenchItem;
import dev.chysalis.logic.ChiselRules;
import dev.chysalis.logic.ToolGuards;
import dev.chysalis.net.BeamSyncPayload;
import dev.chysalis.net.ChiselActionPayload;
import dev.chysalis.net.ChiselActionPayload.Action;
import dev.chysalis.net.ClientCommandPayload;
import dev.chysalis.net.ToolPayload;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.voxel.Brush;
import dev.chysalis.voxel.ShapeExpr;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Turns clicks into tool actions (PC controls of the spec, sections 6 - 19). Aux1 = the sprint key.
 * Left clicks go through Fabric's ClientPreAttackCallback (also fires when aiming at air and while the
 * button is held), right clicks through UseBlockCallback / UseItemCallback. Fabric fires the use
 * callbacks on both logical sides, so they check {@code level.isClientSide()}; returning FAIL on the
 * client cancels vanilla handling without a packet. Right-clicking an interactive block without
 * sneaking always does the block's own action (spec 3.5).
 */
public final class ClientInput {
    /** Ticks between repeated carves while the attack button is held. */
    private static final int CARVE_REPEAT_TICKS = 5;
    private static long lastAttackTick = -1000;
    /** Game tick in which a use callback already handled the click (block and item callbacks can both fire). */
    private static long handledUseTick = -1000;
    private static Object lastLevel;
    private static Item lastMainItem;

    public static KeyMapping optionsKey;
    public static KeyMapping lieKey;

    private ClientInput() {}

    private static volatile boolean lieRequested;
    private static int lieCheck;

    /** Lie down / stand up (key or /chysalis lie toggles, jump stands up). */
    private static void lieTick(net.minecraft.client.Minecraft mc) {
        var p = mc.player;
        if (p == null) return;
        boolean lying = dev.chysalis.logic.LyingDown.isLying(p);
        boolean toggle = lieRequested;
        lieRequested = false;
        while (lieKey.consumeClick()) toggle = !toggle;
        if (lying && lieCheck > 0 && --lieCheck == 0 && p.getPose() != net.minecraft.world.entity.Pose.SWIMMING
                && dev.chysalis.logic.LyingDown.applies(p)) {
            Chysalis.LOG.warn("Chysalis: lying down was requested but the pose is {} (pose hook not applied?)", p.getPose());
        }
        if (lying && (mc.options.keyJump.isDown() || p.getAbilities().flying || p.isPassenger() || p.isSleeping())) toggle = true;
        if (!toggle) return;
        lying = !lying;
        lieCheck = lying ? 10 : 0;
        dev.chysalis.logic.LyingDown.set(p, lying);
        if (lying) p.setPose(net.minecraft.world.entity.Pose.SWIMMING);
        ClientPlayNetworking.send(new dev.chysalis.net.LiePayload(lying));
        ClientCompat.overlay(Component.translatable(lying ? "chysalis.msg.lie_down" : "chysalis.msg.stand_up"));
    }

    public static void init() {
        KeyMapping.Category category = KeyMapping.Category.register(Chysalis.id("main"));
        optionsKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.chysalis.options", InputConstants.KEY_G, category));
        lieKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.chysalis.lie_down", InputConstants.KEY_Z, category));
        ClientTickEvents.END_CLIENT_TICK.register(ClientInput::lieTick);

        ClientTickEvents.END_CLIENT_TICK.register(ClientInput::tick);

        ClientPlayNetworking.registerGlobalReceiver(BeamSyncPayload.TYPE, (payload, context) -> ClientBeams.set(payload.beams()));
        ClientPlayNetworking.registerGlobalReceiver(dev.chysalis.net.SkillsPayload.TYPE, (payload, context) -> ClientSkills.receive(payload.json()));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> ClientSkills.clear());
        ClientPlayNetworking.registerGlobalReceiver(ClientCommandPayload.TYPE, (payload, context) -> {
            if ("lie".equals(payload.what())) {
                lieRequested = true;
            } else if ("pad".equals(payload.what())) {
                if (!PadScreen.openAtCrosshair()) ClientCompat.overlay(Component.translatable("chysalis.msg.pad_cmd_aim"));
            }
        });

        ClientPreAttackCallback.EVENT.register((client, player, clickCount) -> {
            if (player == null || player.isSpectator() || ClientCompat.currentScreen() != null) return false;
            Item item = player.getMainHandItem().getItem();
            if (!ToolGuards.isLeftClickTool(item)) return false;
            long now = player.level().getGameTime();
            if (clickCount > 0) {
                lastAttackTick = now;
                leftClick(player, item);
            } else if (item instanceof ChiselItem && ClientCompat.attackHeld() && !player.isShiftKeyDown() && !ClientCompat.aux1()
                    && (now - lastAttackTick >= CARVE_REPEAT_TICKS || now < lastAttackTick)) {
                lastAttackTick = now;
                leftClick(player, item);
            }
            return true; // never mine with a tool
        });

        // backstop: no block breaking with tools even if the pre-attack hook did not cancel
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
            if (!level.isClientSide()) return InteractionResult.PASS;
            return ToolGuards.isLeftClickTool(player.getItemInHand(hand).getItem()) ? InteractionResult.FAIL : InteractionResult.PASS;
        });

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!level.isClientSide() || player.isSpectator()) return InteractionResult.PASS;
            InteractionResult r = useOnBlock(player, level, hand, hit);
            if (r != InteractionResult.PASS) handledUseTick = level.getGameTime();
            return r;
        });

        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (!level.isClientSide() || player.isSpectator()) return InteractionResult.PASS;
            if (handledUseTick == level.getGameTime()) return InteractionResult.PASS;
            return useInAir(player, hand);
        });
    }

    // ------------------------------------------------------------------------------------------------

    private static void tick(Minecraft mc) {
        if (mc.level != lastLevel) {
            lastLevel = mc.level;
            ClientBeams.clear();
            ChiselGate.onJoin();
            ClientTools.beamStart = null;
            if (mc.level != null) ClientPlayNetworking.send(ToolPayload.simple(ToolPayload.BEAM_SYNC, InteractionHand.MAIN_HAND));
        }
        Player p = mc.player;
        if (p == null) return;
        if (ClientTools.beamStart != null && findHand(p, BeamToolItem.class) == null) ClientTools.beamStart = null;
        Item main = p.getMainHandItem().getItem();
        if (main != lastMainItem) {
            if (lastMainItem != null && (ToolGuards.isLeftClickTool(main) || main instanceof BitBagItem)) {
                ToolAnimations.play(Kind.DRAW, InteractionHand.MAIN_HAND);
            }
            lastMainItem = main;
        }
        while (optionsKey.consumeClick()) {
            if (ClientCompat.currentScreen() == null) options(p);
        }
    }

    private static InteractionHand findHand(Player p, Class<? extends Item> type) {
        for (InteractionHand h : InteractionHand.values()) if (type.isInstance(p.getItemInHand(h).getItem())) return h;
        return null;
    }

    /** Options key (spec 19). */
    private static void options(Player p) {
        for (InteractionHand h : InteractionHand.values()) {
            Item item = p.getItemInHand(h).getItem();
            if (item instanceof ChiselItem || item instanceof BitItem) openTool(h, new BrushScreen());
            else if (item instanceof BitBagItem) openTool(h, new BagScreen(h));
            else if (item instanceof BlockShaperItem) openTool(h, new ShaperScreen());
            else if (item instanceof StampItem) openTool(h, new StampScreen(h));
            else if (item instanceof BeamToolItem) openTool(h, new BeamScreen(h));
            else if (item instanceof BlueprintItem) openBlueprintPanel(p, h, ClientAim.blockHit());
            else if (item instanceof WrenchItem) openTool(h, new WrenchScreen());
            else if (item instanceof dev.chysalis.item.WandItem) openTool(h, new WandScreen());
            else continue;
            return;
        }
    }

    // ---- wrench box selection, move and turn

    private static boolean inSelection(BlockPos pos) {
        if (ClientTools.selA == null) return false;
        BlockPos b = ClientTools.selB != null ? ClientTools.selB : ClientTools.selA;
        return net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(ClientTools.selA, b).isInside(pos);
    }

    private static void selectCorner(BlockPos pos) {
        if (ClientTools.selA == null || ClientTools.selB != null) {
            ClientTools.selA = pos.immutable();
            ClientTools.selB = null;
            flash("chysalis.msg.sel_first");
            return;
        }
        ClientTools.selB = pos.immutable();
        var box = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(ClientTools.selA, ClientTools.selB);
        int lim = dev.chysalis.config.ChysalisConfig.wrenchMaxBlocks;
        if (box.getXSpan() > lim || box.getYSpan() > lim || box.getZSpan() > lim) {
            flash("chysalis.msg.region_too_big", lim);
        } else {
            flash("chysalis.msg.sel_box", box.getXSpan(), box.getYSpan(), box.getZSpan());
        }
    }

    private static int[] withSelection(BlockPos clicked, int... args) {
        if (!inSelection(clicked)) return args;
        int[] sel = ClientTools.selection();
        int[] out = java.util.Arrays.copyOf(args, args.length + sel.length);
        System.arraycopy(sel, 0, out, args.length, sel.length);
        return out;
    }

    /** sign 1: push away from you (into the clicked face), -1: pull towards you. Sneak: a whole block. */
    private static void wrenchMove(BlockHitResult hit, InteractionHand hand, boolean sneak, int sign) {
        Direction f = hit.getDirection();
        int step = (sneak ? 16 : ClientTools.wrenchStep) * -sign;
        ToolAnimations.play(sign > 0 ? Kind.WRENCH_TURN : Kind.WRENCH_BACK, hand);
        ClientPlayNetworking.send(ToolPayload.at(ToolPayload.WRENCH_MOVE, hit.getBlockPos(), hit.getLocation(), hit.getDirection(), hand,
                withSelection(hit.getBlockPos(), f.getStepX() * step, f.getStepY() * step, f.getStepZ() * step)));
    }

    private static void wrenchRegion(BlockHitResult hit, InteractionHand hand, int times, boolean mirror) {
        ToolAnimations.play(mirror ? Kind.WRENCH_FLIP : times == 1 ? Kind.WRENCH_TURN : Kind.WRENCH_BACK, hand);
        ClientPlayNetworking.send(ToolPayload.at(ToolPayload.WRENCH_REGION, hit.getBlockPos(), hit.getLocation(), hit.getDirection(), hand,
                withSelection(hit.getBlockPos(), hit.getDirection().getAxis().ordinal(), times, mirror ? 1 : 0)));
    }

    /** Opens a tool's menu with the inspect animation (the tool is lifted and looked at behind the menu). */
    private static void openTool(InteractionHand hand, net.minecraft.client.gui.screens.Screen screen) {
        ToolAnimations.play(Kind.INSPECT, hand);
        ClientCompat.openScreen(screen);
    }

    private static void flash(String key, Object... args) {
        ClientCompat.overlay(Component.translatable(key, args));
    }

    // ------------------------------------------------------------------------------------------------
    // Left click
    // ------------------------------------------------------------------------------------------------

    private static void leftClick(Player player, Item item) {
        InteractionHand hand = InteractionHand.MAIN_HAND;
        BlockHitResult hit = item instanceof BeamToolItem ? ClientAim.blockHit(6.0)
                : item instanceof BlueprintItem || item instanceof CrowbarItem ? ClientAim.blockHit(5.0) : ClientAim.blockHit();
        boolean sneak = player.isShiftKeyDown(), aux = ClientCompat.aux1();

        if (item instanceof ChiselItem) {
            if (sneak) {
                var sk = ClientSkills.of(dev.chysalis.logic.Skills.Tool.CHISEL);
                Brush.Shape sh = ClientBrush.shape;
                for (int i = 0; i < Brush.Shape.values().length; i++) {
                    sh = sh.next();
                    if (sk.shape(sh.name())) break;
                }
                ClientBrush.shape = sh;
                ClientBrush.save();
                ClientCompat.overlay(ClientBrush.summary());
            } else if (aux) {
                var sk = ClientSkills.of(dev.chysalis.logic.Skills.Tool.CHISEL);
                int sz = ClientBrush.size;
                for (int i = 0; i < Brush.SIZES.length; i++) {
                    sz = Brush.nextSize(sz);
                    if (sk.size(sz)) break;
                }
                ClientBrush.size = sz;
                ClientBrush.save();
                ClientCompat.overlay(ClientBrush.summary());
            } else if (hit != null) {
                send(hit, Action.CARVE, hand);
            }
        } else if (item instanceof WrenchItem) {
            if (hit == null) return;
            if (isBeam(player.level(), hit.getBlockPos())) {
                tool(ToolPayload.BEAM_WRENCH, hit, hand, aux ? -4 : -1, 0);
            } else if (aux) {
                ClientTools.selA = ClientTools.selB = null;
                flash("chysalis.msg.sel_cleared");
            } else if (ClientTools.wrenchMode == ClientTools.WrenchMode.MOVE) {
                wrenchMove(hit, hand, player.isShiftKeyDown(), -1);
            } else if (inSelection(hit.getBlockPos())) {
                wrenchRegion(hit, hand, 3, false);
            } else {
                send(hit, Action.ROTATE_BACK, hand);
            }
        } else if (item instanceof BlockShaperItem) {
            if (sneak) {
                List<String> page = ShapeExpr.page(ClientBrush.shaperSmooth);
                int i = page.indexOf(ClientBrush.shaperShape());
                String next = page.get(Math.floorMod(i + 1, page.size()));
                ClientBrush.setShaperShape(next);
                flash("chysalis.msg.shaper", ClientBrush.shapeLabel(next));
            } else if (hit != null) {
                tool(ToolPayload.SHAPE, hit, hand, ShapeExpr.STEPPED_PAGE.indexOf(ClientBrush.shaperShape()), ClientBrush.shaperSmooth ? 1 : 0);
            }
        } else if (item instanceof StampItem) {
            if (aux) {
                ClientPlayNetworking.send(ToolPayload.simple(ToolPayload.STAMP_TURN, hand));
                ToolAnimations.play(Kind.WRENCH_TURN, hand);
                flash("chysalis.msg.stamp_turned");
            } else if (hit != null) {
                tool(ToolPayload.STAMP_COPY, hit, hand);
            } else {
                flash("chysalis.msg.stamp_copy_hint");
            }
        } else if (item instanceof BlueprintItem) {
            if (aux) {
                ClientPlayNetworking.send(ToolPayload.simple(ToolPayload.BP_ROTATE, hand, 1, 1));
                ToolAnimations.play(Kind.BLUEPRINT_FLIP, hand);
                flash("chysalis.msg.bp_turned");
            } else if (hit != null) {
                tool(ToolPayload.BP_COPY, hit, hand);
            } else {
                flash("chysalis.msg.bp_copy_hint");
            }
        } else if (item instanceof BeamToolItem) {
            if (ClientTools.beamStart != null) {
                ClientTools.beamStart = null;
                flash("chysalis.msg.beam_cancelled");
            } else {
                openTool(hand, new BeamScreen(hand));
            }
        } else if (item instanceof CrowbarItem) {
            if (hit != null && isBeam(player.level(), hit.getBlockPos())) tool(ToolPayload.BEAM_BREAK, hit, hand);
        }
    }

    // ------------------------------------------------------------------------------------------------
    // Right click
    // ------------------------------------------------------------------------------------------------

    private static InteractionResult useOnBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        Item item = stack.getItem();
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        boolean sneak = player.isShiftKeyDown(), aux = ClientCompat.aux1();
        boolean ours = item instanceof ChiselItem || item instanceof BitItem || item instanceof BitBagItem
                || item instanceof WrenchItem || item instanceof BlockShaperItem || item instanceof StampItem
                || item instanceof BlueprintItem || item instanceof BeamToolItem || item instanceof dev.chysalis.item.WandItem;
        if (!ours) return InteractionResult.PASS;
        boolean toolTarget = state.getBlock() instanceof dev.chysalis.api.ToolTarget t && t.acceptsChysalisTools(state, level, pos, hit);
        if (!sneak && !toolTarget && ChiselRules.isInteractive(state)) return InteractionResult.PASS; // doors, chests, ... keep working

        if (item instanceof ChiselItem) {
            if (sneak) openTool(hand, new BrushScreen());
            else if (aux) PadScreen.openAtCrosshair();
            else if (ChiselRules.isChiseled(state) && level.getBlockEntity(pos) instanceof ChiseledBlockEntity) send(hit, Action.RESTORE, hand);
            else if (!state.isAir() && ChiselRules.whyNot(level, pos, state, true) == null) send(hit, Action.RESTORE, hand); // grow a plain block
            else return InteractionResult.PASS;
        } else if (item instanceof BitItem) {
            if (aux) {
                ClientPlayNetworking.send(ToolPayload.simple(ToolPayload.BIT_COMPACT, hand));
                ToolAnimations.play(Kind.STAMP_PRESS, hand);
            } else if (sneak) openTool(hand, new BrushScreen());
            else send(hit, Action.PLACE, hand);
        } else if (item instanceof BitBagItem) {
            if (sneak) openTool(hand, new BagScreen(hand));
            else if (aux) openTool(hand, new BrushScreen());
            else send(hit, Action.PLACE, hand);
        } else if (item instanceof WrenchItem) {
            if (isBeam(level, pos)) tool(ToolPayload.BEAM_WRENCH, hit, hand, aux ? 4 : 1, sneak ? 1 : 0);
            else if (aux) selectCorner(pos);
            else if (ClientTools.wrenchMode == ClientTools.WrenchMode.MOVE) wrenchMove(hit, hand, sneak, 1);
            else if (inSelection(pos)) wrenchRegion(hit, hand, 1, sneak);
            else send(hit, sneak ? Action.MIRROR : Action.ROTATE, hand);
        } else if (item instanceof dev.chysalis.item.WandItem) {
            if (sneak) openTool(hand, new WandScreen());
            else {
                ToolAnimations.play(Kind.STAMP_PRESS, hand);
                tool(ToolPayload.WAND, hit, hand, ClientTools.wandMode, ClientBrush.size);
            }
        } else if (item instanceof BlockShaperItem) {
            openTool(hand, new ShaperScreen());
        } else if (item instanceof StampItem) {
            if (sneak) openTool(hand, new StampScreen(hand));
            else tool(ToolPayload.STAMP_APPLY, hit, hand);
        } else if (item instanceof BlueprintItem) {
            if (sneak) openBlueprintPanel(player, hand, hit);
            else if (stack.get(ModComponents.VOXELS) == null) flash("chysalis.msg.bp_empty");
            else {
                BlockPos at = placeTarget(level, hit);
                ToolAnimations.play(Kind.BLUEPRINT_PLACE, hand);
                ClientPlayNetworking.send(ToolPayload.at(ToolPayload.BP_PLACE, at, net.minecraft.world.phys.Vec3.atCenterOf(at), hit.getDirection(), hand));
            }
        } else if (item instanceof BeamToolItem) {
            beamClick(player, stack, sneak);
        }
        return InteractionResult.FAIL;
    }

    private static InteractionResult useInAir(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        Item item = stack.getItem();
        boolean sneak = player.isShiftKeyDown(), aux = ClientCompat.aux1();
        if (item instanceof ChiselItem) {
            if (sneak) openTool(hand, new BrushScreen());
            else if (aux) PadScreen.openAtCrosshair();
            else return InteractionResult.PASS;
        } else if (item instanceof BitItem) {
            if (aux) ClientPlayNetworking.send(ToolPayload.simple(ToolPayload.BIT_COMPACT, hand));
            else if (sneak) openTool(hand, new BrushScreen());
            else return InteractionResult.PASS;
        } else if (item instanceof BitBagItem) {
            if (sneak) openTool(hand, new BagScreen(hand));
            else if (aux) openTool(hand, new BrushScreen());
            else return InteractionResult.PASS;
        } else if (item instanceof BlockShaperItem) {
            openTool(hand, new ShaperScreen());
        } else if (item instanceof dev.chysalis.item.WandItem) {
            openTool(hand, new WandScreen());
        } else if (item instanceof StampItem) {
            openTool(hand, new StampScreen(hand));
        } else if (item instanceof BlueprintItem) {
            if (sneak) openBlueprintPanel(player, hand, ClientAim.blockHit(5.0));
            else flash(stack.get(ModComponents.VOXELS) == null ? "chysalis.msg.bp_empty" : "chysalis.msg.bp_aim");
        } else if (item instanceof BeamToolItem) {
            beamClick(player, stack, sneak);
        } else {
            return InteractionResult.PASS;
        }
        return InteractionResult.FAIL;
    }

    private static void beamClick(Player player, ItemStack stack, boolean sneak) {
        if (sneak) {
            if (ClientTools.beamStart != null) flash("chysalis.msg.beam_cancelled");
            ClientTools.beamStart = null;
            return;
        }
        BeamSettings s = stack.getOrDefault(ModComponents.BEAM_SETTINGS, BeamSettings.DEFAULT);
        double[] aim = ClientTools.beamAim(s.snap());
        if (aim == null) return;
        InteractionHand hand = player.getMainHandItem() == stack ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (ClientTools.beamStart == null) {
            ClientTools.beamStart = aim;
            ToolAnimations.play(Kind.PLACE, hand);
            flash("chysalis.msg.beam_start");
            return;
        }
        double[] a = ClientTools.beamStart;
        ClientTools.beamStart = null;
        ToolAnimations.play(Kind.BEAM_SHOOT, hand);
        ClientPlayNetworking.send(new ToolPayload(ToolPayload.BEAM_PLACE, BlockPos.containing(aim[0], aim[1], aim[2]),
                new Vec3(aim[0], aim[1], aim[2]), Direction.UP, hand, new int[0],
                new double[]{a[0], a[1], a[2], aim[0], aim[1], aim[2]}));
    }

    private static void openBlueprintPanel(Player p, InteractionHand hand, BlockHitResult hit) {
        if (p.getItemInHand(hand).get(ModComponents.VOXELS) == null) {
            flash("chysalis.msg.bp_copy_first");
            return;
        }
        if (hit == null) {
            flash("chysalis.msg.bp_aim");
            return;
        }
        openTool(hand, new BlueprintScreen(hand, placeTarget(p.level(), hit), ScreenBasis.of(p)));
    }

    /** The replaceable block clicked, or the block in front of the clicked face. */
    static BlockPos placeTarget(Level level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        return level.getBlockState(pos).canBeReplaced() ? pos : pos.relative(hit.getDirection());
    }

    private static boolean isBeam(Level level, BlockPos pos) {
        return ChiselRules.isBeam(level.getBlockState(pos));
    }

    private static void send(BlockHitResult hit, Action action, InteractionHand hand) {
        if (action == Action.CARVE) ChiselGate.run(hit.getBlockPos(), () -> sendNow(hit, action, hand));
        else sendNow(hit, action, hand);
    }

    private static void sendNow(BlockHitResult hit, Action action, InteractionHand hand) {
        ToolAnimations.play(switch (action) {
            case CARVE -> Kind.CHISEL_TAP;
            case RESTORE -> Kind.CHISEL_PRESS;
            case PLACE -> Kind.PLACE;
            case ROTATE -> Kind.WRENCH_TURN;
            case ROTATE_BACK -> Kind.WRENCH_BACK;
            case MIRROR -> Kind.WRENCH_FLIP;
        }, hand);
        ClientPlayNetworking.send(new ChiselActionPayload(hit.getBlockPos(), hit.getLocation(), hit.getDirection(), action,
                ClientBrush.size, ClientBrush.shape.ordinal(), ClientBrush.extrude, hand));
    }

    private static void tool(int op, BlockHitResult hit, InteractionHand hand, int... args) {
        boolean converts = op == ToolPayload.SHAPE || op == ToolPayload.STAMP_COPY || op == ToolPayload.STAMP_APPLY
                || op == ToolPayload.BEAM_PICK;
        if (converts) ChiselGate.run(hit.getBlockPos(), () -> toolNow(op, hit, hand, args));
        else toolNow(op, hit, hand, args);
    }

    private static void toolNow(int op, BlockHitResult hit, InteractionHand hand, int... args) {
        Kind kind = switch (op) {
            case ToolPayload.SHAPE -> Kind.SHAPER_SCRAPE;
            case ToolPayload.STAMP_COPY -> Kind.STAMP_LIFT;
            case ToolPayload.STAMP_APPLY -> Kind.STAMP_PRESS;
            case ToolPayload.BP_COPY -> Kind.BLUEPRINT_FLIP;
            case ToolPayload.BEAM_WRENCH -> args.length > 1 && args[1] != 0 ? Kind.WRENCH_FLIP
                    : args.length > 0 && args[0] < 0 ? Kind.WRENCH_BACK : Kind.WRENCH_TURN;
            case ToolPayload.BEAM_BREAK -> Kind.CROWBAR_PRY;
            default -> null;
        };
        if (kind != null) ToolAnimations.play(kind, hand);
        ClientPlayNetworking.send(ToolPayload.at(op, hit.getBlockPos(), hit.getLocation(), hit.getDirection(), hand, args));
    }
}
