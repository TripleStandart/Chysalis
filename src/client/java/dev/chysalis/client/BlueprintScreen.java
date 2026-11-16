package dev.chysalis.client;

import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.item.BagContents;
import dev.chysalis.item.BlueprintItem;
import dev.chysalis.net.ToolPayload;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.registry.ModItems;
import dev.chysalis.voxel.VoxelGrid;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Blueprint placement panel (spec 15): a narrow side panel that moves the ghost (D-pad, Out / In in
 * screen directions), turns / tilts / rolls / mirrors the design, places it, clears it, switches side.
 */
public class BlueprintScreen extends Screen {
    /** The open panel (for the ghost preview), or null. */
    public static BlueprintScreen active;

    private final InteractionHand hand;
    private final ScreenBasis basis;
    private BlockPos anchor;
    private int left, top, pw, ph;

    public BlueprintScreen(InteractionHand hand, BlockPos anchor, ScreenBasis basis) {
        super(Component.translatable("item.chysalis.blueprint"));
        this.hand = hand;
        this.anchor = anchor;
        this.basis = basis;
    }

    public BlockPos anchor() {
        return anchor;
    }

    public VoxelGrid<BlockState> design() {
        var p = Minecraft.getInstance().player;
        if (p == null) return null;
        ItemStack s = p.getItemInHand(hand);
        return s.getItem() instanceof BlueprintItem ? s.get(ModComponents.VOXELS) : null;
    }

    private boolean holding() {
        var p = Minecraft.getInstance().player;
        return p != null && p.getItemInHand(hand).getItem() instanceof BlueprintItem;
    }

    private void move(Direction d, int n) {
        anchor = anchor.relative(d, n);
    }

    private void send(int op, int... args) {
        ClientPlayNetworking.send(ToolPayload.simple(op, hand, args));
    }

    @Override
    protected void init() {
        active = this;
        pw = 124;
        ph = 262;
        left = ClientBrush.panelRight ? width - pw - 4 : 4;
        top = Math.max(2, (height - ph) / 2);
        int y = top + 38, bs = 20, dx = left + (pw - 3 * bs) / 2;
        addRenderableWidget(ClientCompat.spriteButton(dx + bs, y, bs, bs, "pad/up_n", "pad/up_h", b -> move(basis.up(), 1), null));
        addRenderableWidget(ClientCompat.spriteButton(dx, y + bs, bs, bs, "pad/left_n", "pad/left_h", b -> move(basis.right(), -1), null));
        addRenderableWidget(ClientCompat.spriteButton(dx + 2 * bs, y + bs, bs, bs, "pad/right_n", "pad/right_h", b -> move(basis.right(), 1), null));
        addRenderableWidget(ClientCompat.spriteButton(dx + bs, y + 2 * bs, bs, bs, "pad/down_n", "pad/down_h", b -> move(basis.up(), -1), null));
        y += 3 * bs + 4;
        int hw = (pw - 14) / 2, x0 = left + 5, x1 = left + 9 + hw;
        addRenderableWidget(Button.builder(Component.translatable("chysalis.pad.out"), b -> move(basis.fwd(), -1))
                .bounds(x0, y, hw, 18).tooltip(Tooltip.create(Component.translatable("chysalis.bp.out.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.pad.in"), b -> move(basis.fwd(), 1))
                .bounds(x1, y, hw, 18).tooltip(Tooltip.create(Component.translatable("chysalis.bp.in.tip"))).build());
        y += 20;
        addRenderableWidget(Button.builder(Component.translatable("chysalis.bp.turn"), b -> send(ToolPayload.BP_ROTATE, 1, 1))
                .bounds(x0, y, hw, 18).tooltip(Tooltip.create(Component.translatable("chysalis.bp.turn.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.bp.tilt"),
                        b -> send(ToolPayload.BP_ROTATE, ScreenBasis.axis(basis.right()), ScreenBasis.sign(basis.right()) > 0 ? 1 : 3))
                .bounds(x1, y, hw, 18).tooltip(Tooltip.create(Component.translatable("chysalis.bp.tilt.tip"))).build());
        y += 20;
        addRenderableWidget(Button.builder(Component.translatable("chysalis.bp.roll"),
                        b -> send(ToolPayload.BP_ROTATE, ScreenBasis.axis(basis.fwd()), ScreenBasis.sign(basis.fwd()) > 0 ? 1 : 3))
                .bounds(x0, y, hw, 18).tooltip(Tooltip.create(Component.translatable("chysalis.bp.roll.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.stamp.mirror"),
                        b -> send(ToolPayload.BP_MIRROR, ScreenBasis.axis(basis.right())))
                .bounds(x1, y, hw, 18).build());
        y += 24;
        addRenderableWidget(Button.builder(Component.translatable("chysalis.bp.place").copy().withColor(0x80FF80), b -> {
                    dev.chysalis.client.anim.ToolAnimations.play(dev.chysalis.client.anim.ToolAnimations.Kind.BLUEPRINT_PLACE, hand);
                    ClientPlayNetworking.send(ToolPayload.at(ToolPayload.BP_PLACE, anchor, net.minecraft.world.phys.Vec3.atCenterOf(anchor), Direction.UP, hand));
                })
                .bounds(x0, y, pw - 10, 20).build());
        y += 24;
        addRenderableWidget(Button.builder(Component.translatable("chysalis.stamp.clear"), b -> send(ToolPayload.BP_CLEAR))
                .bounds(x0, y, hw, 18).tooltip(Tooltip.create(Component.translatable("chysalis.bp.clear.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable(ClientBrush.panelRight ? "chysalis.panel.left" : "chysalis.panel.right"), b -> {
            ClientBrush.panelRight = !ClientBrush.panelRight;
            ClientBrush.save();
            rebuildWidgets();
        }).bounds(x1, y, hw, 18).tooltip(Tooltip.create(Component.translatable("chysalis.panel.tip"))).build());
        y += 20;
        addRenderableWidget(Button.builder(Component.translatable("chysalis.brush.close"), b -> onClose())
                .bounds(x0, y, pw - 10, 18).build());
    }

    @Override
    public void tick() {
        super.tick();
        if (!holding()) onClose(); // switching away from the blueprint closes the panel
    }

    /** Whether the player can pay for the design (always in creative / free mode). */
    public static boolean canAfford(Player p, VoxelGrid<BlockState> design) {
        if (!ChysalisConfig.dropBits || p.isCreative()) return true;
        int[] counts = design.counts();
        for (int i = 1; i < counts.length; i++) {
            if (counts[i] > 0 && countBits(p, design.palette().get(i - 1)) < counts[i]) return false;
        }
        return true;
    }

    public static int countBits(Player p, BlockState mat) {
        var inv = p.getInventory();
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(ModItems.BIT) && mat.equals(s.get(ModComponents.BIT_MATERIAL))) n += s.getCount();
            else if (s.is(ModItems.BIT_BAG)) n += s.getOrDefault(ModComponents.BAG, BagContents.EMPTY).count(mat);
        }
        return n;
    }

    public static boolean spotFree(BlockPos pos) {
        var level = Minecraft.getInstance().level;
        return level != null && level.getBlockState(pos).canBeReplaced();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        UiDraw.fill(g, left, top, left + pw, top + ph, 0xB0000000);
        super.extractRenderState(g, mouseX, mouseY, delta);
        var p = Minecraft.getInstance().player;
        VoxelGrid<BlockState> d = design();
        String l1 = d == null ? Component.translatable("item.chysalis.blueprint.empty").getString()
                : Component.translatable("chysalis.bp.total", d.filledCount()).getString();
        UiDraw.text(g, font, l1, left + 5, top + 5, 0xFFFFC830);
        if (d != null && p != null && !canAfford(p, d)) {
            UiDraw.text(g, font, Component.translatable("chysalis.bp.not_enough").getString(), left + 5, top + 15, 0xFFFF7070);
        }
        boolean free = spotFree(anchor);
        UiDraw.text(g, font, Component.translatable(free ? "chysalis.bp.free" : "chysalis.bp.blocked").getString(),
                left + 5, top + 25, free ? 0xFF80FF80 : 0xFFFF7070);
    }

    @Override
    public void removed() {
        super.removed();
        if (active == this) active = null;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
