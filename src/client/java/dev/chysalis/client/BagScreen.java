package dev.chysalis.client;

import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.item.BagContents;
import dev.chysalis.item.BitBagItem;
import dev.chysalis.net.ToolPayload;
import dev.chysalis.registry.ModComponents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Bit Bag screen (spec 9): materials sorted by count with Use / Take, Store all bits, Brush, Close.
 * Acts on the bag in the hand that was used to open it; refreshes when the server updates the bag.
 */
public class BagScreen extends Screen {
    private static final int ROWS = 7, ROW_H = 22;
    private final InteractionHand hand;
    private BagContents shown;
    private int scroll;
    private int left, top, w, h;

    public BagScreen(InteractionHand hand) {
        super(Component.translatable("item.chysalis.bit_bag"));
        this.hand = hand;
    }

    private BagContents bag() {
        var p = Minecraft.getInstance().player;
        if (p == null) return BagContents.EMPTY;
        ItemStack s = p.getItemInHand(hand);
        return s.getItem() instanceof BitBagItem ? s.getOrDefault(ModComponents.BAG, BagContents.EMPTY) : null;
    }

    @Override
    protected void init() {
        shown = bag();
        if (shown == null) {
            onClose();
            return;
        }
        w = Math.min(width - 10, 300);
        h = Math.min(height - 10, 40 + ROWS * ROW_H + 60);
        left = (width - w) / 2;
        top = (height - h) / 2;
        int n = shown.entries().size();
        scroll = Math.max(0, Math.min(scroll, n - ROWS));
        BlockState sel = shown.selectedState();
        for (int r = 0; r < Math.min(ROWS, n - scroll); r++) {
            BagContents.Entry e = shown.entries().get(scroll + r);
            int y = top + 24 + r * ROW_H;
            int id = Block.getId(e.state());
            boolean isSel = e.state().equals(sel);
            Button use = Button.builder(Component.translatable(isSel ? "chysalis.bag.selected" : "chysalis.bag.use"),
                    b -> send(ToolPayload.BAG_USE, id)).bounds(left + w - 112, y, 54, 20).build();
            use.active = !isSel;
            addRenderableWidget(use);
            addRenderableWidget(Button.builder(Component.translatable("chysalis.bag.take"),
                    b -> send(ToolPayload.BAG_TAKE, id)).bounds(left + w - 56, y, 50, 20).build());
        }
        if (n > ROWS) {
            addRenderableWidget(Button.builder(Component.literal("^"), b -> { scroll = Math.max(0, scroll - ROWS); rebuildWidgets(); })
                    .bounds(left + w - 130, top + 24, 14, 20).build());
            addRenderableWidget(Button.builder(Component.literal("v"), b -> { scroll = Math.min(n - ROWS, scroll + ROWS); rebuildWidgets(); })
                    .bounds(left + w - 130, top + 24 + (ROWS - 1) * ROW_H, 14, 20).build());
        }
        int by = top + 30 + ROWS * ROW_H;
        int bw = (w - 16) / 3;
        addRenderableWidget(Button.builder(Component.translatable("chysalis.bag.store"), b -> send(ToolPayload.BAG_STORE))
                .bounds(left + 6, by, bw, 20)
                .tooltip(Tooltip.create(Component.translatable("chysalis.bag.store.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.bag.brush"), b -> ClientCompat.openScreen(new BrushScreen(this)))
                .bounds(left + 8 + bw, by, bw, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.brush.close"), b -> onClose())
                .bounds(left + 10 + 2 * bw, by, bw, 20).build());
    }

    private void send(int op, int... args) {
        ClientPlayNetworking.send(ToolPayload.simple(op, hand, args));
    }

    @Override
    public void tick() {
        super.tick();
        BagContents now = bag();
        if (now == null) onClose();
        else if (!now.equals(shown)) rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (shown == null) return;
        UiDraw.fill(g, left, top, left + w, top + h, 0xC0101010);
        UiDraw.frame(g, left, top, w, h, 0xFF555555);
        UiDraw.fill(g, left + 4, top + 20, left + w - 4, top + 26 + ROWS * ROW_H, 0xA0000000);
        super.extractRenderState(g, mouseX, mouseY, delta);
        UiDraw.text(g, font, Component.translatable("chysalis.bag.title", shown.total(), ChysalisConfig.bagCapacity).getString(),
                left + 6, top + 7, 0xFFFFC830);
        int n = shown.entries().size();
        if (n == 0) {
            int y = top + 30;
            for (String line : UiDraw.wrap(font, Component.translatable("chysalis.bag.empty_hint").getString(), w - 20)) {
                UiDraw.text(g, font, line, left + 10, y, 0xFFCCCCCC);
                y += 11;
            }
        }
        BlockState sel = shown.selectedState();
        for (int r = 0; r < Math.min(ROWS, n - scroll); r++) {
            BagContents.Entry e = shown.entries().get(scroll + r);
            int y = top + 24 + r * ROW_H;
            int color = 0xFF000000 | e.state().getMapColor(Minecraft.getInstance().level, net.minecraft.core.BlockPos.ZERO).col;
            UiDraw.fill(g, left + 8, y + 3, left + 22, y + 17, color);
            UiDraw.frame(g, left + 8, y + 3, 14, 14, 0xFF000000);
            String label = e.state().getBlock().getName().getString() + " x " + e.count()
                    + (e.state().equals(sel) ? "   [" + Component.translatable("chysalis.bag.selected").getString() + "]" : "");
            int maxW = w - 160;
            while (font.width(label) > maxW && label.length() > 4) label = label.substring(0, label.length() - 2);
            UiDraw.text(g, font, label, left + 26, y + 6, e.state().equals(sel) ? 0xFFFFE070 : 0xFFFFFFFF);
        }
        int fy = top + 54 + ROWS * ROW_H;
        for (String line : UiDraw.wrap(font, Component.translatable("chysalis.bag.footer").getString(), w - 12)) {
            if (fy > top + h - 9) break;
            UiDraw.text(g, font, line, left + 6, fy, 0xFF999999);
            fy += 10;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
