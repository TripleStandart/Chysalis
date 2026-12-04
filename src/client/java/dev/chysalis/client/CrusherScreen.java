package dev.chysalis.client;

import dev.chysalis.block.BitcrusherBlockEntity;
import dev.chysalis.item.BagContents;
import dev.chysalis.net.ToolPayload;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Objects;

/**
 * Bitcrusher screen: what is being crushed (progress bar), stored bits per material with "Take" (up to a
 * block's worth, into bags first), the full blocks made so far, and the two switches (make full blocks,
 * bottom gives bits). Reads the synced block entity every frame.
 */
public class CrusherScreen extends Screen {
    private static final int ROWS = 6, ROW_H = 22;
    private final BlockPos pos;
    private int left, top, w, h, scroll;
    private Object shownKey;

    public CrusherScreen(BlockPos pos) {
        super(Component.translatable("block.chysalis.bitcrusher"));
        this.pos = pos.immutable();
    }

    private BitcrusherBlockEntity be() {
        var mc = Minecraft.getInstance();
        return mc.level != null && mc.level.getBlockEntity(pos) instanceof BitcrusherBlockEntity b ? b : null;
    }

    /** What the buttons depend on: rebuild when it changes. */
    private Object key(BitcrusherBlockEntity b) {
        List<Object> k = new java.util.ArrayList<>();
        for (BagContents.Entry e : b.stored()) k.add(e.state());
        k.add(b.makesBlocks());
        k.add(b.bitsOut());
        k.add(b.soundMode());
        k.add(b.outputCount() > 0);
        k.add(b.input().isEmpty());
        return k;
    }

    @Override
    protected void init() {
        BitcrusherBlockEntity b = be();
        if (b == null) {
            onClose();
            return;
        }
        shownKey = key(b);
        w = Math.min(width - 10, 300);
        h = Math.min(height - 10, 70 + ROWS * ROW_H + 84);
        left = (width - w) / 2;
        top = (height - h) / 2;
        List<BagContents.Entry> rows = b.stored();
        int n = rows.size();
        scroll = Math.max(0, Math.min(scroll, n - ROWS));
        int listTop = top + 52;
        for (int r = 0; r < Math.min(ROWS, n - scroll); r++) {
            BagContents.Entry e = rows.get(scroll + r);
            int id = Block.getId(e.state());
            addRenderableWidget(Button.builder(Component.translatable("chysalis.bag.take"), x -> send(ToolPayload.CRUSHER_BITS, id))
                    .bounds(left + w - 56, listTop + r * ROW_H, 50, 20)
                    .tooltip(Tooltip.create(Component.translatable("chysalis.crusher.take_bits.tip"))).build());
        }
        if (n > ROWS) {
            addRenderableWidget(Button.builder(Component.literal("^"), x -> { scroll = Math.max(0, scroll - ROWS); rebuildWidgets(); })
                    .bounds(left + w - 74, listTop, 14, 20).build());
            addRenderableWidget(Button.builder(Component.literal("v"), x -> { scroll = Math.min(n - ROWS, scroll + ROWS); rebuildWidgets(); })
                    .bounds(left + w - 74, listTop + (ROWS - 1) * ROW_H, 14, 20).build());
        }
        Button input = Button.builder(Component.translatable("chysalis.crusher.take_input"), x -> send(ToolPayload.CRUSHER_INPUT))
                .bounds(left + w - 80, top + 22, 74, 20).build();
        input.active = !b.input().isEmpty();
        addRenderableWidget(input);
        int by = listTop + ROWS * ROW_H + 6;
        int hw = (w - 14) / 2;
        Button blocks = Button.builder(Component.translatable("chysalis.crusher.take_blocks", b.outputCount()), x -> send(ToolPayload.CRUSHER_BLOCKS))
                .bounds(left + 6, by, hw, 20).build();
        blocks.active = b.outputCount() > 0;
        addRenderableWidget(blocks);
        addRenderableWidget(Button.builder(Component.translatable("chysalis.brush.close"), x -> onClose())
                .bounds(left + 8 + hw, by, hw, 20).build());
        by += 24;
        addRenderableWidget(Button.builder(Component.translatable(b.makesBlocks() ? "chysalis.crusher.make_on" : "chysalis.crusher.make_off"),
                        x -> send(ToolPayload.CRUSHER_TOGGLE, 0))
                .bounds(left + 6, by, hw, 20)
                .tooltip(Tooltip.create(Component.translatable("chysalis.crusher.make.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable(b.bitsOut() ? "chysalis.crusher.out_bits" : "chysalis.crusher.out_blocks"),
                        x -> send(ToolPayload.CRUSHER_TOGGLE, 1))
                .bounds(left + 8 + hw, by, hw, 20)
                .tooltip(Tooltip.create(Component.translatable("chysalis.crusher.out.tip"))).build());
        by += 24;
        addRenderableWidget(Button.builder(Component.translatable("chysalis.crusher.sound_" + b.soundMode()),
                        x -> send(ToolPayload.CRUSHER_TOGGLE, 2))
                .bounds(left + 6, by, w - 12, 20)
                .tooltip(Tooltip.create(Component.translatable("chysalis.crusher.sound.tip"))).build());
    }

    private void send(int op, int... args) {
        ClientPlayNetworking.send(new ToolPayload(op, pos, Vec3.atCenterOf(pos), Direction.UP, InteractionHand.MAIN_HAND, args, new double[0]));
    }

    @Override
    public void tick() {
        super.tick();
        BitcrusherBlockEntity b = be();
        var p = Minecraft.getInstance().player;
        if (b == null || p == null || p.distanceToSqr(Vec3.atCenterOf(pos)) > 64) onClose();
        else if (!Objects.equals(key(b), shownKey)) rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        BitcrusherBlockEntity b = be();
        if (b == null) return;
        UiDraw.fill(g, left, top, left + w, top + h, 0xC0101010);
        UiDraw.frame(g, left, top, w, h, 0xFF555555);
        int listTop = top + 52;
        UiDraw.fill(g, left + 4, listTop - 4, left + w - 4, listTop + ROWS * ROW_H, 0xA0000000);
        super.extractRenderState(g, mouseX, mouseY, delta);
        UiDraw.text(g, font, getTitle().getString(), left + 6, top + 7, 0xFFFFC830);
        ItemStack in = b.input();
        String what = in.isEmpty() ? Component.translatable("chysalis.crusher.idle").getString()
                : in.getHoverName().getString() + " x " + in.getCount();
        while (font.width(what) > w - 100 && what.length() > 4) what = what.substring(0, what.length() - 2);
        UiDraw.text(g, font, what, left + 8, top + 24, in.isEmpty() ? 0xFF909090 : 0xFFFFFFFF);
        int barW = w - 100;
        UiDraw.fill(g, left + 8, top + 36, left + 8 + barW, top + 40, 0xFF303030);
        UiDraw.fill(g, left + 8, top + 36, left + 8 + (int) (barW * b.progress()), top + 40, 0xFF60C060);
        List<BagContents.Entry> rows = b.stored();
        int n = rows.size();
        if (n == 0) {
            int y = listTop + 6;
            for (String line : UiDraw.wrap(font, Component.translatable("chysalis.crusher.empty_hint").getString(), w - 20)) {
                UiDraw.text(g, font, line, left + 10, y, 0xFFCCCCCC);
                y += 11;
            }
        }
        for (int r = 0; r < Math.min(ROWS, n - scroll); r++) {
            BagContents.Entry e = rows.get(scroll + r);
            int y = listTop + r * ROW_H;
            UiDraw.fill(g, left + 8, y + 3, left + 22, y + 17, UiDraw.swatch(e.state()));
            UiDraw.frame(g, left + 8, y + 3, 14, 14, 0xFF000000);
            // bar: share of a full block (4096 bits)
            int bx0 = left + 26, bx1 = left + w - 80;
            float f = Math.min(1f, e.count() / 4096f);
            UiDraw.fill(g, bx0, y + 14, bx1, y + 17, 0xFF303030);
            UiDraw.fill(g, bx0, y + 14, bx0 + (int) ((bx1 - bx0) * f), y + 17,
                    BitcrusherBlockEntity.compactable(e.state()) ? 0xFFE0B040 : 0xFF8090A0);
            String label = e.state().getBlock().getName().getString() + "  " + e.count();
            while (font.width(label) > bx1 - bx0 && label.length() > 4) label = label.substring(0, label.length() - 2);
            UiDraw.text(g, font, label, bx0, y + 3, 0xFFFFFFFF);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
