package dev.chysalis.client;

import dev.chysalis.voxel.Brush;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Radial brush menu (spec 7): a circular background, a ring of ten round sprite buttons (shapes on the
 * right half, sizes on the left), the current shape icon and names in the hub, Done / Precision / Extrude
 * in the centre column. Uses the Luanti button images (normal, hovered, selected).
 */
public class BrushScreen extends Screen {
    private static final int GOLD = 0xFFFFC830, WHITE = 0xFFFFFFFF, GREY = 0xFFAAAAAA;
    private final Screen parent;
    private int cx, cy, size, ring, btn;

    public BrushScreen() {
        this(null);
    }

    /** parent: screen to return to on close (the Chisel Pad), or null. */
    public BrushScreen(Screen parent) {
        super(Component.translatable("chysalis.brush.title"));
        this.parent = parent;
    }

    /** Layout of the centre column (computed in init, used by the renderer). */
    private int hubSize, hubTop, nameY, sizeY;

    @Override
    protected void init() {
        cx = width / 2;
        cy = height / 2 - 6;
        size = Math.max(180, Math.min(340, Math.min(width - 40, height - 30)));
        ring = (int) (size * 0.36);
        btn = Math.max(24, (int) (size * 0.13));

        Brush.Shape[] shapes = Brush.Shape.values();
        for (int i = 0; i < shapes.length; i++) {
            Brush.Shape sh = shapes[i];
            String id = sh.name().toLowerCase(Locale.ROOT);
            ringButton(72 - 36 * i, "shape_" + id, sh == ClientBrush.shape, ClientBrush.shapeName(sh), () -> ClientBrush.shape = sh)
                    .active = ClientSkills.of(tool()).shape(sh.name());
        }
        for (int i = 0; i < Brush.SIZES.length; i++) {
            int s = Brush.SIZES[i];
            ringButton(108 + 36 * i, "size_" + s, s == ClientBrush.size, ClientBrush.sizeName(s), () -> ClientBrush.size = s)
                    .active = ClientSkills.of(tool()).size(s);
        }

        // Centre column, stacked inside the free circle within the ring:
        // hub icon, shape name, size name, Extrude, Precision | Done
        int r = ring - btn / 2 - 5;
        hubSize = Math.max(16, size / 11);
        int column = hubSize + 2 + 10 + 10 + 4 + 20 + 2 + 20;
        hubTop = cy - column / 2;
        nameY = hubTop + hubSize + 2;
        sizeY = nameY + 10;
        int extY = sizeY + 14;
        int rowY = extY + 22;
        int extW = 2 * halfWidth(r, Math.max(Math.abs(extY - cy), Math.abs(extY + 20 - cy)));
        int rowW = 2 * halfWidth(r, Math.max(Math.abs(rowY - cy), Math.abs(rowY + 20 - cy)));
        extW = Math.min(extW, 170);
        rowW = Math.min(rowW, 170);

        Component ext = Component.translatable("chysalis.brush.extrude", ClientBrush.extrudeName(ClientBrush.extrude));
        if (font.width(ext) > extW - 8) {
            ext = Component.translatable("chysalis.brush.extrude",
                    ClientBrush.extrude == 1 ? Component.literal("1") : ClientBrush.extrudeName(ClientBrush.extrude));
        }
        addRenderableWidget(Button.builder(ext, b -> {
                    ClientBrush.extrude = Brush.nextExtrude(ClientBrush.extrude);
                    changed();
                })
                .bounds(cx - extW / 2, extY, extW, 20)
                .tooltip(Tooltip.create(Component.translatable("chysalis.brush.extrude.tip")))
                .build());
        int half = rowW / 2 - 1;
        addRenderableWidget(Button.builder(Component.translatable("chysalis.brush.precision"), b -> {
                    if (!PadScreen.openAtCrosshair()) onClose();
                })
                .bounds(cx - rowW / 2, rowY, half, 20)
                .tooltip(Tooltip.create(Component.translatable("chysalis.brush.precision.tip")))
                .build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.brush.done"), b -> onClose())
                .bounds(cx + 1, rowY, half, 20)
                .build());
        addRenderableWidget(ClientSkills.naturalButton(tool(), 6, 6, 130, this::rebuildWidgets));
    }

    /** Half the width of a horizontal chord at distance dy from the centre of a circle of radius r. */
    private static int halfWidth(int r, int dy) {
        return dy >= r ? 20 : (int) Math.sqrt((double) r * r - (double) dy * dy) - 2;
    }

    private int[] ringPos(double angleDeg) {
        double a = Math.toRadians(angleDeg);
        return new int[]{(int) Math.round(cx + ring * Math.cos(a)), (int) Math.round(cy - ring * Math.sin(a))};
    }

    /** Bits / bag in hand without a chisel: the Bits rules, else the Chisel's. */
    private static dev.chysalis.logic.Skills.Tool tool() {
        var p = net.minecraft.client.Minecraft.getInstance().player;
        if (p != null) {
            boolean chisel = false, bits = false;
            for (var h : net.minecraft.world.InteractionHand.values()) {
                var item = p.getItemInHand(h).getItem();
                chisel |= item instanceof dev.chysalis.item.ChiselItem;
                bits |= item instanceof dev.chysalis.item.BitItem || item instanceof dev.chysalis.item.BitBagItem;
            }
            if (bits && !chisel) return dev.chysalis.logic.Skills.Tool.BITS;
        }
        return dev.chysalis.logic.Skills.Tool.CHISEL;
    }

    private Button ringButton(double angleDeg, String sprite, boolean selected, Component label, Runnable select) {
        int[] p = ringPos(angleDeg);
        String base = "brush/" + sprite;
        String normal = base + (selected ? "_s" : "_n");
        String hover = base + (selected ? "_s" : "_h");
        return addRenderableWidget(ClientCompat.spriteButton(p[0] - btn / 2, p[1] - btn / 2, btn, btn, normal, hover, b -> {
            select.run();
            changed();
        }, label));
    }

    private void changed() {
        ClientBrush.save();
        rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        int half = size / 2;
        UiDraw.sprite(g, "brush/menu_bg", cx - half, cy - half, size, size);
        String hub = "brush/hub_" + ClientBrush.shape.name().toLowerCase(Locale.ROOT);
        UiDraw.sprite(g, hub, cx - hubSize / 2, hubTop, hubSize, hubSize);
        super.extractRenderState(g, mouseX, mouseY, delta);

        UiDraw.centered(g, font, ClientBrush.shapeName(ClientBrush.shape).getString(), cx, nameY, GOLD);
        UiDraw.centered(g, font, ClientBrush.sizeName(ClientBrush.size).getString(), cx, sizeY, WHITE);
        // ring labels sit outside the ring, beside their button, so neighbours never overlap
        Brush.Shape[] shapes = Brush.Shape.values();
        for (int i = 0; i < shapes.length; i++) {
            label(g, 72 - 36 * i, ClientBrush.shapeName(shapes[i]).getString(), shapes[i] == ClientBrush.shape);
        }
        for (int i = 0; i < Brush.SIZES.length; i++) {
            label(g, 108 + 36 * i, ClientBrush.sizeName(Brush.SIZES[i]).getString(), Brush.SIZES[i] == ClientBrush.size);
        }
        UiDraw.centered(g, font, Component.translatable("chysalis.brush.hint").getString(), cx,
                Math.min(height - 11, cy + half + 3), GREY);
    }

    /** Label outward of a ring button: right half left-aligned after it, left half right-aligned before it. */
    private void label(GuiGraphicsExtractor g, double angleDeg, String text, boolean selected) {
        int[] p = ringPos(angleDeg);
        boolean right = Math.cos(Math.toRadians(angleDeg)) >= 0;
        int w = font.width(text);
        int x = right ? p[0] + btn / 2 + 5 : p[0] - btn / 2 - 5 - w;
        int y = p[1] - 4;
        UiDraw.fill(g, x - 3, y - 2, x + w + 3, y + 10, 0xA0000000);
        UiDraw.text(g, font, text, x, y, selected ? GOLD : WHITE);
    }

    @Override
    public void onClose() {
        if (parent != null) ClientCompat.openScreen(parent);
        else super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
