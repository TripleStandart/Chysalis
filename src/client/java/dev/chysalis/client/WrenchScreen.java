package dev.chysalis.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Wrench options (options key): Turn / Move mode, move step, and the box selection. */
public class WrenchScreen extends Screen {
    private static final int[] STEPS = {1, 2, 4, 8};
    private int left, top, w, h;

    public WrenchScreen() {
        super(Component.translatable("item.chysalis.wrench"));
    }

    @Override
    protected void init() {
        w = Math.min(width - 10, 280);
        h = 168;
        left = (width - w) / 2;
        top = (height - h) / 2;
        int y = top + 22;
        int hw = (w - 14) / 2;
        for (ClientTools.WrenchMode m : ClientTools.WrenchMode.values()) {
            Button b = Button.builder(Component.translatable("chysalis.wrench.mode." + m.name().toLowerCase(java.util.Locale.ROOT)),
                    x -> { ClientTools.wrenchMode = m; rebuildWidgets(); })
                    .bounds(left + 6 + m.ordinal() * (hw + 2), y, hw, 20)
                    .tooltip(Tooltip.create(Component.translatable("chysalis.wrench.mode." + m.name().toLowerCase(java.util.Locale.ROOT) + ".tip"))).build();
            b.active = ClientTools.wrenchMode != m;
            addRenderableWidget(b);
        }
        y += 34;
        int sw = (w - 12 - 6) / STEPS.length;
        for (int i = 0; i < STEPS.length; i++) {
            int s = STEPS[i];
            Button b = Button.builder(Component.translatable("chysalis.wrench.step", s), x -> { ClientTools.wrenchStep = s; rebuildWidgets(); })
                    .bounds(left + 6 + i * (sw + 2), y, sw, 20).build();
            b.active = ClientTools.wrenchStep != s;
            addRenderableWidget(b);
        }
        y += 58;
        Button clear = Button.builder(Component.translatable("chysalis.wrench.clear"), x -> {
            ClientTools.selA = ClientTools.selB = null;
            rebuildWidgets();
        }).bounds(left + 6, y, hw, 20).build();
        clear.active = ClientTools.selA != null;
        addRenderableWidget(clear);
        addRenderableWidget(Button.builder(Component.translatable("chysalis.brush.close"), x -> onClose())
                .bounds(left + 8 + hw, y, hw, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        UiDraw.fill(g, left, top, left + w, top + h, 0xC0101010);
        UiDraw.frame(g, left, top, w, h, 0xFF555555);
        super.extractRenderState(g, mouseX, mouseY, delta);
        UiDraw.text(g, font, getTitle().getString(), left + 6, top + 7, 0xFFFFC830);
        UiDraw.text(g, font, Component.translatable("chysalis.wrench.step_label").getString(), left + 6, top + 46, 0xFFCCCCCC);
        String sel;
        if (ClientTools.selA == null) sel = Component.translatable("chysalis.wrench.sel_none").getString();
        else if (ClientTools.selB == null) sel = Component.translatable("chysalis.wrench.sel_one").getString();
        else {
            var box = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(ClientTools.selA, ClientTools.selB);
            sel = Component.translatable("chysalis.msg.sel_box", box.getXSpan(), box.getYSpan(), box.getZSpan()).getString();
        }
        int y = top + 82;
        for (String line : UiDraw.wrap(font, sel, w - 12)) {
            UiDraw.text(g, font, line, left + 6, y, 0xFFFFFFFF);
            y += 11;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
