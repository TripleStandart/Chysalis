package dev.chysalis.client;

import dev.chysalis.item.StampData;
import dev.chysalis.item.StampItem;
import dev.chysalis.net.ToolPayload;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.voxel.StampPattern;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** Stamp panel (spec 14): pattern preview (brighter = shallower) and Mode / Turn / Mirror / Clear / Close. */
public class StampScreen extends Screen {
    private final InteractionHand hand;
    private StampData shown;
    private int left, top, w, h, px, py, pix;

    public StampScreen(InteractionHand hand) {
        super(Component.translatable("item.chysalis.stamp"));
        this.hand = hand;
    }

    private StampData data() {
        var p = Minecraft.getInstance().player;
        if (p == null) return null;
        ItemStack s = p.getItemInHand(hand);
        return s.getItem() instanceof StampItem ? s.getOrDefault(ModComponents.STAMP, StampData.EMPTY) : null;
    }

    @Override
    protected void init() {
        shown = data();
        if (shown == null) {
            onClose();
            return;
        }
        pix = Math.max(5, Math.min(9, (height - 80) / 16));
        w = 16 * pix + 130;
        h = 16 * pix + 54;
        left = (width - w) / 2;
        top = (height - h) / 2;
        px = left + 8;
        py = top + 22;
        int bx = px + 16 * pix + 10, bw = w - (bx - left) - 8;
        int y = py;
        addRenderableWidget(Button.builder(Component.translatable(shown.textures() ? "chysalis.stamp.kind_texture" : "chysalis.stamp.kind_pattern"),
                        b -> send(ToolPayload.STAMP_KIND))
                .bounds(bx, y - 20, bw, 18).tooltip(Tooltip.create(Component.translatable("chysalis.stamp.kind.tip"))).build());
        if (shown.textures()) {
            int st = shown.texture();
            int mode = dev.chysalis.voxel.TextureStyle.mode(st), rot = dev.chysalis.voxel.TextureStyle.rotation(st);
            addRenderableWidget(Button.builder(Component.translatable("chysalis.stamp.rims",
                                    Component.translatable("chysalis.texture.mode." + mode)),
                            b -> sendStyle(dev.chysalis.voxel.TextureStyle.of(mode + 1, rot)))
                    .bounds(bx, y, bw, 20).tooltip(Tooltip.create(Component.translatable("chysalis.stamp.rims.tip"))).build());
            addRenderableWidget(Button.builder(Component.translatable("chysalis.stamp.texture_turn", rot * 90),
                            b -> sendStyle(dev.chysalis.voxel.TextureStyle.of(mode, rot + 1)))
                    .bounds(bx, y + 24, bw, 20).tooltip(Tooltip.create(Component.translatable("chysalis.stamp.texture_turn.tip"))).build());
            addRenderableWidget(Button.builder(Component.translatable("chysalis.stamp.texture_reset"),
                            b -> sendStyle(0))
                    .bounds(bx, y + 48, bw, 20).build());
        } else {
            addRenderableWidget(Button.builder(Component.translatable(shown.reset() ? "chysalis.stamp.mode_reset" : "chysalis.stamp.mode_carve"),
                            b -> send(ToolPayload.STAMP_MODE))
                    .bounds(bx, y, bw, 20).tooltip(Tooltip.create(Component.translatable("chysalis.stamp.mode.tip"))).build());
            addRenderableWidget(Button.builder(Component.translatable("chysalis.stamp.turn"), b -> send(ToolPayload.STAMP_TURN))
                    .bounds(bx, y + 24, bw, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("chysalis.stamp.mirror"), b -> send(ToolPayload.STAMP_MIRROR))
                    .bounds(bx, y + 48, bw, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("chysalis.stamp.clear"), b -> send(ToolPayload.STAMP_CLEAR))
                    .bounds(bx, y + 72, bw, 20).build());
        }
        addRenderableWidget(ClientSkills.naturalButton(dev.chysalis.logic.Skills.Tool.STAMP, bx, y + 96, bw, this::rebuildWidgets));
        addRenderableWidget(Button.builder(Component.translatable("chysalis.brush.close"), b -> onClose())
                .bounds(bx, y + 16 * pix - 20, bw, 20).build());
    }

    private void send(int op) {
        ClientPlayNetworking.send(ToolPayload.simple(op, hand));
    }

    private void sendStyle(int style) {
        ClientPlayNetworking.send(ToolPayload.simple(ToolPayload.STAMP_TEXTURE, hand, style));
    }

    @Override
    public void tick() {
        super.tick();
        StampData now = data();
        if (now == null) onClose();
        else if (!now.equals(shown)) rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (shown == null) return;
        UiDraw.fill(g, left, top, left + w, top + h, 0xC0101010);
        UiDraw.frame(g, left, top, w, h, 0xFF555555);
        UiDraw.fill(g, px - 1, py - 1, px + 16 * pix + 1, py + 16 * pix + 1, 0xFF000000);
        UiDraw.fill(g, px, py, px + 16 * pix, py + 16 * pix, 0xFF202020);
        byte[] p = shown.pattern();
        if (p != null && !StampPattern.isEmpty(p)) {
            int max = Math.max(1, StampPattern.maxDepth(p));
            for (int r = 0; r < 16; r++)
                for (int c = 0; c < 16; c++) {
                    int d = p[c + 16 * r];
                    if (d <= 0) continue;
                    // brighter = shallower
                    int v = max == 1 ? 230 : 255 - (int) (175.0 * (d - 1) / (max - 1));
                    int color = 0xFF000000 | (v << 16) | ((int) (v * 0.78) << 8) | (int) (v * 0.35);
                    UiDraw.fill(g, px + c * pix, py + r * pix, px + (c + 1) * pix - (pix > 5 ? 1 : 0), py + (r + 1) * pix - (pix > 5 ? 1 : 0), color);
                }
        }
        super.extractRenderState(g, mouseX, mouseY, delta);
        UiDraw.text(g, font, getTitle().getString(), left + 8, top + 8, 0xFFFFC830);
        if (p == null || StampPattern.isEmpty(p)) {
            int y = py + 40;
            for (String line : UiDraw.wrap(font, Component.translatable("chysalis.stamp.empty").getString(), 16 * pix - 8)) {
                UiDraw.text(g, font, line, px + 4, y, 0xFFCCCCCC);
                y += 10;
            }
        }
        int y = py + 16 * pix + 6;
        for (String line : UiDraw.wrap(font, Component.translatable("chysalis.stamp.caption").getString(), w - 16)) {
            if (y > top + h - 9) break;
            UiDraw.text(g, font, line, left + 8, y, 0xFF999999);
            y += 10;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
