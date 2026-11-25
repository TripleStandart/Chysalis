package dev.chysalis.client;

import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.logic.BitInventory;
import dev.chysalis.logic.ShapeTrade;
import dev.chysalis.voxel.ShapeExpr;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Block Shaper shape menu (spec 12.6, regrouped in 0.2.7): page buttons Smooth / Stepped, collapsible
 * shape groups with a grid of icons, a scrollable list, the current shape highlighted in gold and a
 * hover popup per shape with its bits and what changing the looked-at block would cost.
 */
public class ShaperScreen extends Screen {
    private static final int COLS = 7, GOLD = 0xFFFFC830, HEADER = 16;
    private int left, top, cell, w, h, viewTop, viewBottom, contentH;
    private static int scroll;

    private record Header(String group, int y, int count) {}
    private record Item(String id, int x, int y) {}

    private final List<Header> headers = new ArrayList<>();
    private final List<Item> items = new ArrayList<>();

    /** Looked-at block as shaper input when the menu opened (null: none / not shapeable). */
    private ShapeTrade.Source target;
    private int have;
    private boolean pays;
    private int turn;

    public ShaperScreen() {
        super(Component.translatable("item.chysalis.shaper"));
    }

    @Override
    protected void init() {
        var mc = Minecraft.getInstance();
        target = null;
        if (mc.level != null && mc.player != null) {
            var hit = ClientAim.blockHit();
            if (hit != null) target = ShapeTrade.source(mc.level, hit.getBlockPos(), mc.level.getBlockState(hit.getBlockPos()));
            pays = BitInventory.pays(mc.player);
            have = target == null ? 0 : BitInventory.count(mc.player, target.main());
            turn = ShapeExpr.turnFromYaw(mc.player.getYRot());
        }

        cell = Math.max(30, Math.min(52, (width - 20) / COLS));
        w = cell * COLS + 12;
        h = height - 8;
        left = (width - w) / 2;
        top = 4;
        viewTop = top + 46;
        viewBottom = top + h - 34;

        int pw = (w - 18) / 2;
        Button smooth = Button.builder(pageLabel(true), b -> page(true)).bounds(left + 6, top + 20, pw, 20).build();
        Button stepped = Button.builder(pageLabel(false), b -> page(false)).bounds(left + 12 + pw, top + 20, pw, 20).build();
        smooth.active = !ClientBrush.shaperSmooth;
        stepped.active = ClientBrush.shaperSmooth;
        addRenderableWidget(smooth);
        addRenderableWidget(stepped);
        addRenderableWidget(ClientSkills.naturalButton(dev.chysalis.logic.Skills.Tool.SHAPER, left + w - 126, top, 120, this::rebuildWidgets));

        layout();
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - (viewBottom - viewTop))));

        for (Header hd : headers) {
            int y = hd.y() - scroll;
            if (y < viewTop || y + HEADER > viewBottom) continue;
            boolean open = !ClientBrush.shaperCollapsed.contains(hd.group());
            Component label = Component.literal((open ? "▼ " : "▶ "))
                    .append(Component.translatable("chysalis.shaper.group." + hd.group()))
                    .append(Component.literal("  (" + hd.count() + ")"));
            addRenderableWidget(Button.builder(label, b -> toggle(hd.group()))
                    .bounds(left + 6, y, w - 12, HEADER - 2).build());
        }
        String prefix = ClientBrush.shaperSmooth ? "shaper/smooth_" : "shaper/shaper_";
        int icon = cell - 20;
        for (Item it : items) {
            int y = it.y() - scroll;
            if (y < viewTop || y + cell > viewBottom + 4) continue;
            String id = it.id();
            var b = ClientCompat.spriteButton(it.x() + (cell - icon) / 2, y, icon, icon, prefix + id, prefix + id, bt -> {
                ClientBrush.setShaperShape(id);
                ClientCompat.overlay(Component.translatable("chysalis.msg.shaper", ClientBrush.shapeLabel(id)));
                onClose();
            }, ClientBrush.shapeLabel(id));
            b.setTooltip(Tooltip.create(info(id)));
            var sk = ClientSkills.of(dev.chysalis.logic.Skills.Tool.SHAPER);
            b.active = sk.shape(id) && sk.mode(ClientBrush.shaperSmooth ? "smooth" : "stepped");
            addRenderableWidget(b);
        }
        if (contentH > viewBottom - viewTop) {
            addRenderableWidget(Button.builder(Component.literal("▲"), b -> scrollBy(-cell * 2))
                    .bounds(left + w - 4, viewTop, 14, 20).build());
            addRenderableWidget(Button.builder(Component.literal("▼"), b -> scrollBy(cell * 2))
                    .bounds(left + w - 4, viewBottom - 20, 14, 20).build());
        }
    }

    private void layout() {
        headers.clear();
        items.clear();
        int y = viewTop;
        for (String group : ShapeExpr.GROUPS.keySet()) {
            List<String> ids = ShapeExpr.groupOnPage(group, ClientBrush.shaperSmooth);
            if (ids.isEmpty()) continue;
            headers.add(new Header(group, y, ids.size()));
            y += HEADER;
            if (ClientBrush.shaperCollapsed.contains(group)) continue;
            for (int i = 0; i < ids.size(); i++) {
                items.add(new Item(ids.get(i), left + 6 + (i % COLS) * cell, y + (i / COLS) * cell));
            }
            y += ((ids.size() + COLS - 1) / COLS) * cell + 2;
        }
        contentH = y - viewTop;
    }

    /** Hover popup: bits the shape holds and the cost / refund for the looked-at block. */
    private Component info(String id) {
        boolean smooth = ClientBrush.shaperSmooth && ShapeExpr.get(id) != null && ShapeExpr.get(id).smooth();
        MutableComponent c = ClientBrush.shapeLabel(id).copy().withStyle(ChatFormatting.GOLD);
        int holds = ShapeTrade.targetCount(id, smooth, turn, false);
        c.append("\n");
        if (smooth && !ChysalisConfig.shapesUseBits) {
            c.append(Component.translatable("chysalis.shaper.info.free", ShapeTrade.shapeVoxels(id)).withStyle(ChatFormatting.GRAY));
            if (target != null && target.chiseled() && pays) {
                int d = ShapeTrade.mainDelta(target, holds);
                if (d != 0) c.append("\n").append(deltaLine(d));
            }
            return c;
        }
        c.append(Component.translatable("chysalis.shaper.info.holds", holds).withStyle(ChatFormatting.GRAY));
        c.append("\n");
        if (!pays) {
            c.append(Component.translatable("chysalis.shaper.info.no_cost").withStyle(ChatFormatting.DARK_GRAY));
        } else if (target == null) {
            c.append(Component.translatable("chysalis.shaper.info.look").withStyle(ChatFormatting.DARK_GRAY));
        } else {
            c.append(deltaLine(ShapeTrade.mainDelta(target, holds)));
            Map<?, Integer> others = ShapeTrade.others(target);
            int o = 0;
            for (int n : others.values()) o += n;
            if (o > 0) c.append("\n").append(Component.translatable("chysalis.shaper.info.others", o).withStyle(ChatFormatting.GRAY));
        }
        return c;
    }

    private Component deltaLine(int d) {
        Component mat = target.main().getBlock().getName();
        if (d > 0) {
            boolean ok = have >= d;
            return Component.translatable(ok ? "chysalis.shaper.info.needs_ok" : "chysalis.shaper.info.needs_missing", d, mat, have)
                    .withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED);
        }
        if (d < 0) return Component.translatable("chysalis.shaper.info.gives", -d, mat).withStyle(ChatFormatting.AQUA);
        return Component.translatable("chysalis.shaper.info.even").withStyle(ChatFormatting.GRAY);
    }

    private void toggle(String group) {
        if (!ClientBrush.shaperCollapsed.remove(group)) ClientBrush.shaperCollapsed.add(group);
        ClientBrush.save();
        rebuildWidgets();
    }

    private void scrollBy(int dy) {
        scroll = Math.max(0, Math.min(scroll + dy, Math.max(0, contentH - (viewBottom - viewTop))));
        rebuildWidgets();
    }

    /** Mouse wheel (no @Override so a changed signature cannot break the build; buttons still scroll). */
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) scrollBy((int) (-scrollY * cell));
        return true;
    }

    private Component pageLabel(boolean smooth) {
        return Component.translatable(smooth ? "chysalis.shaper.page_smooth" : "chysalis.shaper.page_stepped");
    }

    private void page(boolean smooth) {
        ClientBrush.shaperSmooth = smooth;
        ClientBrush.save();
        scroll = 0;
        rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        UiDraw.fill(g, left, top, left + w, top + h, 0xC8101018);
        UiDraw.frame(g, left, top, w, h, 0xFF404858);
        String cur = ClientBrush.shaperShape();
        for (Item it : items) {
            int y = it.y() - scroll - 3;
            if (!it.id().equals(cur) || y < viewTop - 3 || y + cell > viewBottom + 4) continue;
            UiDraw.fill(g, it.x() + 1, y, it.x() + cell - 1, y + cell - 1, 0x50FFC830);
            UiDraw.frame(g, it.x() + 1, y, cell - 2, cell - 1, GOLD);
        }
        int pw = (w - 18) / 2;
        int ux = ClientBrush.shaperSmooth ? left + 6 : left + 12 + pw;
        UiDraw.fill(g, ux, top + 41, ux + pw, top + 43, GOLD);
        super.extractRenderState(g, mouseX, mouseY, delta);

        UiDraw.centered(g, font, Component.translatable("chysalis.shaper.title", ClientBrush.shapeLabel(cur)).getString(),
                left + w / 2, top + 7, GOLD);
        int icon = cell - 20;
        for (Item it : items) {
            int y = it.y() - scroll;
            if (y < viewTop || y + cell > viewBottom + 4) continue;
            List<String> lines = UiDraw.wrap(font, ClientBrush.shapeLabel(it.id()).getString(), cell - 2);
            for (int k = 0; k < Math.min(2, lines.size()); k++) {
                UiDraw.centered(g, font, lines.get(k), it.x() + cell / 2, y + icon + 1 + k * 9,
                        it.id().equals(cur) ? GOLD : 0xFFFFFFFF);
            }
        }
        int hy = viewBottom + 4;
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
