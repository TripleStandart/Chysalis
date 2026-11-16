package dev.chysalis.client;

import dev.chysalis.item.BagContents;
import dev.chysalis.item.BeamSettings;
import dev.chysalis.item.BeamToolItem;
import dev.chysalis.net.ToolPayload;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.registry.ModItems;
import dev.chysalis.voxel.BeamMath;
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
import net.minecraft.world.phys.BlockHitResult;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Beam Tool settings (spec 17.3), three boxed sections in this order: 1. Material, 2. Thickness,
 * 3. Snapping. Vanilla has no dropdown widget, so each section is a selector with arrows; every change
 * is saved to the tool at once and the screen redraws (cost and explanation update).
 */
public class BeamScreen extends Screen {
    private final InteractionHand hand;
    private BeamSettings settings;
    private final List<BlockState> materials = new ArrayList<>();
    private final Map<BlockState, Integer> counts = new LinkedHashMap<>();
    private int left, top, w, h;

    public BeamScreen(InteractionHand hand) {
        super(Component.translatable("item.chysalis.beam_tool"));
        this.hand = hand;
    }

    private ItemStack tool() {
        var p = Minecraft.getInstance().player;
        if (p == null) return ItemStack.EMPTY;
        ItemStack s = p.getItemInHand(hand);
        return s.getItem() instanceof BeamToolItem ? s : ItemStack.EMPTY;
    }

    private void collect() {
        counts.clear();
        materials.clear();
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(ModItems.BIT)) {
                BlockState m = s.get(ModComponents.BIT_MATERIAL);
                if (m != null) counts.merge(m, s.getCount(), Integer::sum);
            } else if (s.is(ModItems.BIT_BAG)) {
                for (BagContents.Entry e : s.getOrDefault(ModComponents.BAG, BagContents.EMPTY).entries()) {
                    counts.merge(e.state(), e.count(), Integer::sum);
                }
            }
        }
        materials.addAll(counts.keySet());
        BlockState cur = settings.materialOrNull();
        if (cur != null && !counts.containsKey(cur)) materials.add(cur);
        materials.sort(Comparator.comparing(s -> s.getBlock().getName().getString()));
    }

    @Override
    protected void init() {
        ItemStack t = tool();
        if (t.isEmpty()) {
            onClose();
            return;
        }
        if (settings == null) settings = t.getOrDefault(ModComponents.BEAM_SETTINGS, BeamSettings.DEFAULT);
        collect();
        w = Math.min(width - 8, 280);
        h = Math.min(height - 8, 250);
        left = (width - w) / 2;
        top = (height - h) / 2;
        int x = left + 8, iw = w - 16;

        // 1. Material
        int y = top + 32;
        BlockState cur = settings.materialOrNull();
        if (!materials.isEmpty()) {
            addRenderableWidget(Button.builder(Component.literal("<"), b -> stepMaterial(-1)).bounds(x, y, 20, 20).build());
            addRenderableWidget(Button.builder(materialLabel(cur), b -> stepMaterial(1)).bounds(x + 22, y, iw - 44, 20).build());
            addRenderableWidget(Button.builder(Component.literal(">"), b -> stepMaterial(1)).bounds(x + iw - 20, y, 20, 20).build());
        }
        addRenderableWidget(Button.builder(Component.translatable("chysalis.beam.pick"), b -> pickAimed())
                .bounds(x, y + 22, iw, 18).build());

        // 2. Thickness
        y = top + 100;
        addRenderableWidget(Button.builder(Component.literal("<"), b -> stepWidth(-1)).bounds(x, y, 20, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.beam.width." + settings.width()), b -> stepWidth(1))
                .bounds(x + 22, y, iw - 44, 20)
                .tooltip(Tooltip.create(Component.translatable("chysalis.beam.cost.tip"))).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> stepWidth(1)).bounds(x + iw - 20, y, 20, 20).build());

        // 3. Snapping
        y = top + 156;
        addRenderableWidget(Button.builder(Component.literal("<"), b -> stepSnap(-1)).bounds(x, y, 20, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.beam.snap." + settings.snap()), b -> stepSnap(1))
                .bounds(x + 22, y, iw - 44, 20).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> stepSnap(1)).bounds(x + iw - 20, y, 20, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("chysalis.brush.done"), b -> onClose())
                .bounds(left + w / 2 - 40, top + h - 24, 80, 20).build());
    }

    private Component materialLabel(BlockState m) {
        if (m == null) return Component.translatable("chysalis.beam.no_material");
        return Component.translatable("chysalis.beam.material_entry", m.getBlock().getName(), counts.getOrDefault(m, 0));
    }

    private void stepMaterial(int d) {
        if (materials.isEmpty()) return;
        int i = materials.indexOf(settings.materialOrNull());
        i = i < 0 ? 0 : Math.floorMod(i + d, materials.size());
        apply(new BeamSettings(java.util.Optional.of(materials.get(i)), settings.width(), settings.snap()));
    }

    private void stepWidth(int d) {
        int[] ws = BeamMath.WIDTHS;
        int i = 0;
        for (int k = 0; k < ws.length; k++) if (ws[k] == settings.width()) i = k;
        apply(new BeamSettings(settings.material(), ws[Math.floorMod(i + d, ws.length)], settings.snap()));
    }

    private void stepSnap(int d) {
        apply(new BeamSettings(settings.material(), settings.width(), Math.floorMod(settings.snap() + d, BeamMath.SNAP_COUNT)));
    }

    private void pickAimed() {
        BlockHitResult hit = ClientAim.blockHit();
        if (hit == null) {
            ClientCompat.overlay(Component.translatable("chysalis.msg.beam_no_bits"));
            return;
        }
        ClientPlayNetworking.send(ToolPayload.at(ToolPayload.BEAM_PICK, hit.getBlockPos(), hit.getLocation(), hit.getDirection(), hand));
        onClose();
    }

    private void apply(BeamSettings s) {
        settings = s;
        BlockState m = s.materialOrNull();
        ClientPlayNetworking.send(ToolPayload.simple(ToolPayload.BEAM_SET, hand, m == null ? -1 : Block.getId(m), s.width(), s.snap()));
        rebuildWidgets();
    }

    private void section(GuiGraphicsExtractor g, int y, int hgt, String title) {
        UiDraw.fill(g, left + 4, y, left + w - 4, y + hgt, 0x60000000);
        UiDraw.frame(g, left + 4, y, w - 8, hgt, 0xFF505050);
        UiDraw.text(g, font, title, left + 8, y + 3, 0xFFFFC830);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (settings == null) return;
        UiDraw.fill(g, left, top, left + w, top + h, 0xC0101010);
        UiDraw.frame(g, left, top, w, h, 0xFF555555);
        section(g, top + 18, 64, Component.translatable("chysalis.beam.sec_material").getString());
        section(g, top + 86, 52, Component.translatable("chysalis.beam.sec_width").getString());
        section(g, top + 142, 62, Component.translatable("chysalis.beam.sec_snap").getString());
        super.extractRenderState(g, mouseX, mouseY, delta);
        UiDraw.centered(g, font, getTitle().getString(), left + w / 2, top + 6, 0xFFFFFFFF);
        if (materials.isEmpty()) {
            UiDraw.text(g, font, Component.translatable("chysalis.beam.no_bits").getString(), left + 10, top + 37, 0xFFCCCCCC);
        }
        int bpb = settings.width() * settings.width() * 16;
        UiDraw.text(g, font, Component.translatable("chysalis.beam.cost", bpb).getString(), left + 10, top + 124, 0xFFCCCCCC);
        int y = top + 180;
        for (String line : UiDraw.wrap(font, Component.translatable("chysalis.beam.snap_desc." + settings.snap()).getString(), w - 20)) {
            UiDraw.text(g, font, line, left + 10, y, 0xFFCCCCCC);
            y += 10;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
