package dev.chysalis.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * One-time question for a block the detection can't classify: what was noticed, and three answers
 * (chisel it and remember / never for this block / not now).
 */
public class ConfirmChiselScreen extends Screen {
    private final Block block;
    private final List<String> flags;
    private final Consumer<Boolean> answer;
    private int left, top, w, h;

    public ConfirmChiselScreen(Block block, List<String> flags, Consumer<Boolean> answer) {
        super(Component.translatable("chysalis.confirm.title", block.getName()));
        this.block = block;
        this.flags = flags;
        this.answer = answer;
    }

    private List<String> lines() {
        List<String> out = new ArrayList<>(UiDraw.wrap(font, Component.translatable("chysalis.confirm.intro").getString(), w - 16));
        out.add("");
        for (String f : flags) {
            String text = f.startsWith("code:")
                    ? Component.translatable("chysalis.flag.code", f.substring(5)).getString()
                    : Component.translatable("chysalis.flag." + f).getString();
            List<String> wrapped = UiDraw.wrap(font, "- " + text, w - 16);
            out.addAll(wrapped);
        }
        out.add("");
        out.addAll(UiDraw.wrap(font, Component.translatable("chysalis.confirm.outro").getString(), w - 16));
        return out;
    }

    @Override
    protected void init() {
        w = Math.min(width - 10, 300);
        h = Math.min(height - 6, 44 + lines().size() * 10 + 30);
        left = (width - w) / 2;
        top = (height - h) / 2;
        int bw = (w - 20) / 3, y = top + h - 26;
        addRenderableWidget(Button.builder(Component.translatable("chysalis.confirm.yes"), b -> {
            onClose();
            answer.accept(true);
        }).bounds(left + 6, y, bw, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.confirm.never"), b -> {
            onClose();
            answer.accept(false);
        }).bounds(left + 10 + bw, y, bw, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.confirm.later"), b -> onClose())
                .bounds(left + 14 + 2 * bw, y, bw, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        UiDraw.fill(g, left, top, left + w, top + h, 0xE0101010);
        UiDraw.frame(g, left, top, w, h, 0xFFFFC830);
        super.extractRenderState(g, mouseX, mouseY, delta);
        UiDraw.centered(g, font, getTitle().getString(), left + w / 2, top + 8, 0xFFFFC830);
        int y = top + 26;
        for (String line : lines()) {
            if (y > top + h - 38) break;
            UiDraw.text(g, font, line, left + 8, y, 0xFFE0E0E0);
            y += 10;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
