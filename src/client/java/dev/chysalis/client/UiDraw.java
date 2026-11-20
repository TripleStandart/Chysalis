package dev.chysalis.client;

import dev.chysalis.Chysalis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;

import java.util.ArrayList;
import java.util.List;

/**
 * The few GUI drawing calls the screens need, in one place (26.2 renamed GuiGraphics to
 * GuiGraphicsExtractor and Screen#render to extractRenderState; see Fabric docs "Drawing to the GUI 26.2").
 */
public final class UiDraw {
    private UiDraw() {}

    /** Colour square for a material: its map colour, or a glassy grey for materials without one (glass). */
    public static int swatch(net.minecraft.world.level.block.state.BlockState state) {
        int col = state.getMapColor(net.minecraft.client.Minecraft.getInstance().level, net.minecraft.core.BlockPos.ZERO).col;
        return col == 0 ? 0xFFB4C8D2 : 0xFF000000 | col;
    }

    public static void fill(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int argb) {
        g.fill(x0, y0, x1, y1, argb);
    }

    public static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h, int argb) {
        g.fill(x, y, x + w, y + 1, argb);
        g.fill(x, y + h - 1, x + w, y + h, argb);
        g.fill(x, y, x + 1, y + h, argb);
        g.fill(x + w - 1, y, x + w, y + h, argb);
    }

    public static void text(GuiGraphicsExtractor g, Font font, String s, int x, int y, int argb) {
        g.text(font, s, x, y, argb, true);
    }

    public static void centered(GuiGraphicsExtractor g, Font font, String s, int cx, int y, int argb) {
        g.text(font, s, cx - font.width(s) / 2, y, argb, true);
    }

    /** Sprite from textures/gui/sprites/&lt;path&gt;.png of this mod, stretched to w x h. */
    public static void sprite(GuiGraphicsExtractor g, String path, int x, int y, int w, int h) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, Chysalis.id(path), x, y, w, h);
    }

    /** Greedy word wrap by pixel width. */
    public static List<String> wrap(Font font, String s, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : s.split(" ")) {
            String t = line.isEmpty() ? word : line + " " + word;
            if (font.width(t) > width && !line.isEmpty()) {
                out.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(t);
            }
        }
        if (!line.isEmpty()) out.add(line.toString());
        return out;
    }
}
