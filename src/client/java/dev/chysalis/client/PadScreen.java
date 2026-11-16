package dev.chysalis.client;

import dev.chysalis.item.ChiselItem;
import dev.chysalis.logic.ChiselRules;
import dev.chysalis.net.ChiselActionPayload;
import dev.chysalis.net.ToolPayload;
import dev.chysalis.voxel.Brush;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.Voxels;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Chisel Pad, the precision mode (spec 16): the open screen locks the view, a yellow cursor in the
 * world (WorldOverlays) shows what the brush touches, a side panel moves it with buttons, an optional
 * 16 x 16 slice grid lets you click a voxel. The cursor is a global voxel coordinate and can cross
 * block borders.
 */
public class PadScreen extends Screen {
    /** The open pad (for the world cursor), or null. */
    public static PadScreen active;

    private final ScreenBasis basis;
    /** global voxel coordinates (block * 16 + voxel) */
    private int gx, gy, gz;
    private int left, top, pw, cs, gridX, gridY;

    private PadScreen(ScreenBasis basis, int gx, int gy, int gz) {
        super(Component.translatable("chysalis.pad.title"));
        this.basis = basis;
        this.gx = gx;
        this.gy = gy;
        this.gz = gz;
    }

    /** Opens the pad on the voxel under the crosshair; false (with a message) if there is none. */
    public static boolean openAtCrosshair() {
        var mc = Minecraft.getInstance();
        ClientAim.Target t = ClientAim.target();
        if (t == null || mc.player == null || mc.level == null) {
            ClientCompat.overlay(Component.translatable("chysalis.msg.pad_aim"));
            return false;
        }
        BlockState st = mc.level.getBlockState(t.pos());
        Component why = ChiselRules.whyNot(mc.level, t.pos(), st, true);
        if (why != null) {
            ClientCompat.overlay(Component.translatable("chysalis.msg.cant_chisel", why));
            return false;
        }
        ClientCompat.openScreen(new PadScreen(ScreenBasis.of(mc.player),
                t.pos().getX() * 16 + t.vx(), t.pos().getY() * 16 + t.vy(), t.pos().getZ() * 16 + t.vz()));
        return true;
    }

    public BlockPos blockPos() {
        return new BlockPos(Math.floorDiv(gx, 16), Math.floorDiv(gy, 16), Math.floorDiv(gz, 16));
    }

    public int[] local() {
        return new int[]{Math.floorMod(gx, 16), Math.floorMod(gy, 16), Math.floorMod(gz, 16)};
    }

    /** Face pointing at the player (carve / add direction is into the block). */
    public Direction towardPlayer() {
        return basis.fwd().getOpposite();
    }

    /** Voxels the brush would touch (inside the cursor's block), as a 0/1 mask. */
    public byte[] brushMask() {
        int[] l = local();
        int axis = ScreenBasis.axis(basis.fwd());
        int[] set = Brush.indices(l[0], l[1], l[2], axis, ClientBrush.size, ClientBrush.shape);
        if (ClientBrush.extrude > 0) set = Brush.extrude(set, axis);
        byte[] m = new byte[Voxels.SIZE];
        for (int i : set) m[i] = 1;
        return m;
    }

    private void move(Direction d, int n) {
        gx += d.getStepX() * n;
        gy += d.getStepY() * n;
        gz += d.getStepZ() * n;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        active = this;
        boolean grid = ClientBrush.padGrid;
        cs = Math.max(4, Math.min(9, (height - 176) / 16));
        pw = Math.max(150, grid ? 16 * cs + 12 : 150);
        int ph = (grid ? 16 * cs + 14 : 0) + 160;
        left = ClientBrush.panelRight ? width - pw - 4 : 4;
        top = Math.max(2, (height - ph) / 2);
        int y = top + 16;
        if (grid) {
            gridX = left + (pw - 16 * cs) / 2;
            gridY = y;
            for (int r = 0; r < 16; r++)
                for (int c = 0; c < 16; c++) {
                    final int col = c, row = r;
                    addRenderableWidget(ClientCompat.spriteButton(gridX + c * cs, gridY + r * cs, cs, cs, "none", "hover",
                            b -> clickCell(col, row), null));
                }
            y += 16 * cs + 14;
        }
        y += 32; // info lines
        int bs = 20, dx = left + 8;
        addRenderableWidget(ClientCompat.spriteButton(dx + bs, y, bs, bs, "pad/up_n", "pad/up_h", b -> move(basis.up(), 1), null));
        addRenderableWidget(ClientCompat.spriteButton(dx, y + bs, bs, bs, "pad/left_n", "pad/left_h", b -> move(basis.right(), -1), null));
        addRenderableWidget(ClientCompat.spriteButton(dx + bs, y + bs, bs, bs, "pad/brush_n", "pad/brush_h",
                b -> ClientCompat.openScreen(new BrushScreen(this)), Component.translatable("chysalis.bag.brush")));
        addRenderableWidget(ClientCompat.spriteButton(dx + 2 * bs, y + bs, bs, bs, "pad/right_n", "pad/right_h", b -> move(basis.right(), 1), null));
        addRenderableWidget(ClientCompat.spriteButton(dx + bs, y + 2 * bs, bs, bs, "pad/down_n", "pad/down_h", b -> move(basis.up(), -1), null));

        int cx = dx + 3 * bs + 8, cw = left + pw - 8 - cx, hw = (cw - 2) / 2;
        addRenderableWidget(Button.builder(Component.translatable("chysalis.pad.out"), b -> move(basis.fwd(), -1))
                .bounds(cx, y, hw, 20).tooltip(Tooltip.create(Component.translatable("chysalis.pad.out.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.pad.in"), b -> move(basis.fwd(), 1))
                .bounds(cx + hw + 2, y, hw, 20).tooltip(Tooltip.create(Component.translatable("chysalis.pad.in.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.pad.carve").copy().withColor(0xFF7070), b -> carve())
                .bounds(cx, y + 22, cw, 18).tooltip(Tooltip.create(Component.translatable("chysalis.pad.carve.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.pad.add").copy().withColor(0x80FF80), b -> add())
                .bounds(cx, y + 42, cw, 18).tooltip(Tooltip.create(Component.translatable("chysalis.pad.add.tip"))).build());

        int by = y + 3 * bs + 6, bw = (pw - 20) / 3;
        addRenderableWidget(Button.builder(Component.translatable("chysalis.brush.close"), b -> onClose())
                .bounds(left + 6, by, bw, 20).build());
        addRenderableWidget(Button.builder(Component.translatable(grid ? "chysalis.pad.hide_grid" : "chysalis.pad.grid"), b -> {
            ClientBrush.padGrid = !ClientBrush.padGrid;
            ClientBrush.save();
            rebuildWidgets();
        }).bounds(left + 8 + bw, by, bw, 20).build());
        addRenderableWidget(Button.builder(Component.translatable(ClientBrush.panelRight ? "chysalis.panel.left" : "chysalis.panel.right"), b -> {
            ClientBrush.panelRight = !ClientBrush.panelRight;
            ClientBrush.save();
            rebuildWidgets();
        }).bounds(left + 10 + 2 * bw, by, bw, 20).tooltip(Tooltip.create(Component.translatable("chysalis.panel.tip"))).build());
    }

    /** Screen column / row of the grid -> voxel in the cursor's slice. */
    private int[] cellVoxel(int col, int row) {
        int[] l = local();
        int ra = ScreenBasis.axis(basis.right()), ua = ScreenBasis.axis(basis.up());
        l[ra] = ScreenBasis.sign(basis.right()) > 0 ? col : 15 - col;
        l[ua] = ScreenBasis.sign(basis.up()) > 0 ? 15 - row : row;
        return l;
    }

    private void clickCell(int col, int row) {
        int[] v = cellVoxel(col, row);
        BlockPos bp = blockPos();
        gx = bp.getX() * 16 + v[0];
        gy = bp.getY() * 16 + v[1];
        gz = bp.getZ() * 16 + v[2];
        rebuildWidgets();
    }

    private InteractionHand chiselHand() {
        var p = Minecraft.getInstance().player;
        if (p == null) return null;
        for (InteractionHand h : InteractionHand.values()) if (p.getItemInHand(h).getItem() instanceof ChiselItem) return h;
        return null;
    }

    private Vec3 hitPoint() {
        BlockPos bp = blockPos();
        int[] l = local();
        Direction n = towardPlayer();
        return new Vec3(bp.getX() + (l[0] + 0.5 + 0.5 * n.getStepX()) / 16.0,
                bp.getY() + (l[1] + 0.5 + 0.5 * n.getStepY()) / 16.0,
                bp.getZ() + (l[2] + 0.5 + 0.5 * n.getStepZ()) / 16.0);
    }

    private void carve() {
        InteractionHand h = chiselHand();
        if (h == null) {
            ClientCompat.overlay(Component.translatable("chysalis.msg.pad_need_chisel"));
            return;
        }
        var mc = Minecraft.getInstance();
        VoxelGrid<BlockState> g = mc.level == null ? null : ClientAim.grid(mc.level, blockPos());
        if (g == null) {
            ClientCompat.overlay(Component.translatable("chysalis.msg.pad_nothing"));
            return;
        }
        dev.chysalis.client.anim.ToolAnimations.play(dev.chysalis.client.anim.ToolAnimations.Kind.CHISEL_TAP, h);
        ClientPlayNetworking.send(new ChiselActionPayload(blockPos(), hitPoint(), towardPlayer(), ChiselActionPayload.Action.CARVE,
                ClientBrush.size, ClientBrush.shape.ordinal(), ClientBrush.extrude, h));
    }

    private void add() {
        int[] l = local();
        InteractionHand h = chiselHand();
        dev.chysalis.client.anim.ToolAnimations.play(dev.chysalis.client.anim.ToolAnimations.Kind.CHISEL_PRESS,
                h == null ? InteractionHand.MAIN_HAND : h);
        ClientPlayNetworking.send(ToolPayload.at(ToolPayload.PAD_ADD, blockPos(), hitPoint(), towardPlayer(),
                h == null ? InteractionHand.MAIN_HAND : h,
                ClientBrush.size, ClientBrush.shape.ordinal(), ClientBrush.extrude, l[0], l[1], l[2]));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        int ph = (ClientBrush.padGrid ? 16 * cs + 14 : 0) + 160;
        UiDraw.fill(g, left, top, left + pw, top + ph, 0xB0000000);
        super.extractRenderState(g, mouseX, mouseY, delta);
        UiDraw.text(g, font, getTitle().getString(), left + 6, top + 4, 0xFFFFC830);
        var mc = Minecraft.getInstance();
        int y = top + 16;
        int[] l = local();
        if (ClientBrush.padGrid && mc.level != null) {
            VoxelGrid<BlockState> grid = ClientAim.grid(mc.level, blockPos());
            byte[] brush = brushMask();
            int ci = -1;
            for (int r = 0; r < 16; r++)
                for (int c = 0; c < 16; c++) {
                    int[] v = cellVoxel(c, r);
                    int i = Voxels.index(v[0], v[1], v[2]);
                    int x0 = gridX + c * cs, y0 = gridY + r * cs;
                    BlockState m = grid == null ? null : grid.material(i);
                    int color = m == null ? (((c + r) & 1) == 0 ? 0xFF2A2A2A : 0xFF333333)
                            : 0xFF000000 | m.getMapColor(mc.level, blockPos()).col;
                    UiDraw.fill(g, x0, y0, x0 + cs, y0 + cs, color);
                    if (brush[i] != 0) UiDraw.fill(g, x0, y0, x0 + cs, y0 + cs, 0x70FFE030);
                    if (v[0] == l[0] && v[1] == l[1] && v[2] == l[2]) ci = c + 16 * r;
                }
            if (ci >= 0) UiDraw.frame(g, gridX + (ci % 16) * cs - 1, gridY + (ci / 16) * cs - 1, cs + 2, cs + 2, 0xFFFFFFFF);
            y += 16 * cs + 2;
            UiDraw.text(g, font, Component.translatable("chysalis.pad.grid_hint").getString(), left + 6, y, 0xFF999999);
            y += 12;
        }
        int depthAxis = ScreenBasis.axis(basis.fwd());
        int depth = ScreenBasis.sign(basis.fwd()) > 0 ? l[depthAxis] + 1 : 16 - l[depthAxis];
        UiDraw.text(g, font, Component.translatable("chysalis.pad.voxel", l[0], l[1], l[2]).getString(), left + 6, y, 0xFFFFFFFF);
        UiDraw.text(g, font, Component.translatable("chysalis.pad.depth", depth).getString(), left + 6, y + 10, 0xFFFFFFFF);
        UiDraw.text(g, font, Component.translatable("chysalis.brush.extrude", ClientBrush.extrudeName(ClientBrush.extrude)).getString(),
                left + 6, y + 20, 0xFFCCCCCC);
        UiDraw.text(g, font, Component.translatable("chysalis.pad.footer").getString(), left + 6, top + ph - 10, 0xFF888888);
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
