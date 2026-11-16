package dev.chysalis.client;

import dev.chysalis.voxel.ShapeExpr;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Block Shaper shape menu (spec 12.6): page buttons Smooth / Stepped, a 7-column grid of shape icons
 * with labels, the current shape highlighted in gold, a hint per page. Picking a shape closes the menu.
 */
public class ShaperScreen extends Screen {
    private static final int COLS = 7, GOLD = 0xFFFFC830;
    private int left, top, cell, rows, gridTop, w, h;

    public ShaperScreen() {
        super(Component.translatable("item.chysalis.shaper"));
    }

    @Override
    protected void init() {
        List<String> page = ShapeExpr.page(ClientBrush.shaperSmooth);
        rows = (page.size() + COLS - 1) / COLS;
        cell = Math.max(30, Math.min(66, Math.min((width - 20) / COLS, (height - 96) / Math.max(rows, 1))));
        w = cell * COLS + 12;
        h = Math.min(height - 4, rows * cell + 94);
        left = (width - w) / 2;
        top = Math.max(2, (height - h) / 2);
        gridTop = top + 46;

        int pw = (w - 18) / 2;
        Button smooth = Button.builder(pageLabel(true), b -> page(true)).bounds(left + 6, top + 20, pw, 20).build();
        Button stepped = Button.builder(pageLabel(false), b -> page(false)).bounds(left + 12 + pw, top + 20, pw, 20).build();
        smooth.active = !ClientBrush.shaperSmooth;
        stepped.active = ClientBrush.shaperSmooth;
        addRenderableWidget(smooth);
        addRenderableWidget(stepped);

        String prefix = ClientBrush.shaperSmooth ? "shaper/smooth_" : "shaper/shaper_";
        int icon = cell - 20;
        for (int i = 0; i < page.size(); i++) {
            String id = page.get(i);
            int x = left + 6 + (i % COLS) * cell + (cell - icon) / 2;
            int y = gridTop + (i / COLS) * cell;
            addRenderableWidget(ClientCompat.spriteButton(x, y, icon, icon, prefix + id, prefix + id, b -> {
                ClientBrush.setShaperShape(id);
                ClientCompat.overlay(Component.translatable("chysalis.msg.shaper", ClientBrush.shapeLabel(id)));
                onClose();
            }, ClientBrush.shapeLabel(id)));
        }
    }

    private Component pageLabel(boolean smooth) {
        return Component.translatable(smooth ? "chysalis.shaper.page_smooth" : "chysalis.shaper.page_stepped");
    }

    private void page(boolean smooth) {
        ClientBrush.shaperSmooth = smooth;
        ClientBrush.save();
        rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        UiDraw.fill(g, left, top, left + w, top + h, 0xC8101018);
        UiDraw.frame(g, left, top, w, h, 0xFF404858);
        List<String> page = ShapeExpr.page(ClientBrush.shaperSmooth);
        String cur = ClientBrush.shaperShape();
        int idx = page.indexOf(cur);
        if (idx >= 0) {
            int x = left + 6 + (idx % COLS) * cell, y = gridTop + (idx / COLS) * cell - 3;
            UiDraw.fill(g, x + 1, y, x + cell - 1, y + cell - 1, 0x50FFC830);
            UiDraw.frame(g, x + 1, y, cell - 2, cell - 1, GOLD);
        }
        // the active page button gets a gold underline (inactive buttons render greyed)
        int pw = (w - 18) / 2;
        int ux = ClientBrush.shaperSmooth ? left + 6 : left + 12 + pw;
        UiDraw.fill(g, ux, top + 41, ux + pw, top + 43, GOLD);
        super.extractRenderState(g, mouseX, mouseY, delta);

        UiDraw.centered(g, font, Component.translatable("chysalis.shaper.title", ClientBrush.shapeLabel(cur)).getString(),
                left + w / 2, top + 7, GOLD);
        int icon = cell - 20;
        for (int i = 0; i < page.size(); i++) {
            String id = page.get(i);
            int x = left + 6 + (i % COLS) * cell + cell / 2;
            int y = gridTop + (i / COLS) * cell + icon + 1;
            List<String> lines = UiDraw.wrap(font, ClientBrush.shapeLabel(id).getString(), cell - 2);
            for (int k = 0; k < Math.min(2, lines.size()); k++) {
                UiDraw.centered(g, font, lines.get(k), x, y + k * 9, id.equals(cur) ? GOLD : 0xFFFFFFFF);
            }
        }
        int hy = gridTop + rows * cell + 2;
        String hint = Component.translatable(ClientBrush.shaperSmooth ? "chysalis.shaper.hint_smooth" : "chysalis.shaper.hint_stepped").getString();
        for (String line : UiDraw.wrap(font, hint, w - 12)) {
            if (hy > top + h - 9) break;
            UiDraw.text(g, font, line, left + 6, hy, 0xFF9A9A9A);
            hy += 10;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
