package dev.chysalis.client;

import dev.chysalis.logic.WandOps;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Chysalis Wand modes (options key or sneak + right-click). */
public class WandScreen extends Screen {
    private static final String[] MODES = {"blocks", "mirror", "surface", "thicken"};
    private int left, top, w, h;

    public WandScreen() {
        super(Component.translatable("item.chysalis.wand"));
    }

    @Override
    protected void init() {
        w = Math.min(width - 10, 300);
        h = 200;
        left = (width - w) / 2;
        top = (height - h) / 2;
        int hw = (w - 14) / 2;
        for (int i = 0; i < WandOps.MODES; i++) {
            int m = i;
            Button b = Button.builder(Component.translatable("chysalis.wand.mode." + MODES[i]), x -> {
                ClientTools.wandMode = m;
                rebuildWidgets();
            }).bounds(left + 6 + (i % 2) * (hw + 2), top + 22 + (i / 2) * 22, hw, 20).build();
            b.active = ClientTools.wandMode != m && ClientSkills.of(dev.chysalis.logic.Skills.Tool.WAND).mode(MODES[i]);
            addRenderableWidget(b);
        }
        addRenderableWidget(ClientSkills.naturalButton(dev.chysalis.logic.Skills.Tool.WAND, left + 6, top + h - 48, w - 12, this::rebuildWidgets));
        addRenderableWidget(Button.builder(Component.translatable("chysalis.brush.close"), x -> onClose())
                .bounds(left + 6, top + h - 26, w - 12, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        UiDraw.fill(g, left, top, left + w, top + h, 0xC0101010);
        UiDraw.frame(g, left, top, w, h, 0xFF555555);
        super.extractRenderState(g, mouseX, mouseY, delta);
        UiDraw.text(g, font, getTitle().getString(), left + 6, top + 7, 0xFFFFC830);
        String help = Component.translatable("chysalis.wand.mode." + MODES[ClientTools.wandMode] + ".tip", ClientBrush.size).getString();
        int y = top + 72;
        for (String line : UiDraw.wrap(font, help, w - 12)) {
            UiDraw.text(g, font, line, left + 6, y, 0xFFE0E0E0);
            y += 11;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
