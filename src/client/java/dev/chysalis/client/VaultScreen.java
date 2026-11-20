package dev.chysalis.client;

import dev.chysalis.block.BitVaultBlockEntity;
import dev.chysalis.config.ChysalisConfig;
import dev.chysalis.item.BagContents;
import dev.chysalis.net.ToolPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Bit Vault screen: stored bits per material (Take, Out = what hoppers below get), Store all bits. */
public class VaultScreen extends Screen {
    private static final int ROWS = 8, ROW_H = 22;
    private final BlockPos pos;
    private int left, top, w, h, scroll;
    private Object shownKey;

    public VaultScreen(BlockPos pos) {
        super(Component.translatable("block.chysalis.bit_vault"));
        this.pos = pos.immutable();
    }

    private BitVaultBlockEntity be() {
        var mc = Minecraft.getInstance();
        return mc.level != null && mc.level.getBlockEntity(pos) instanceof BitVaultBlockEntity b ? b : null;
    }

    private Object key(BitVaultBlockEntity b) {
        List<Object> k = new ArrayList<>();
        for (BagContents.Entry e : b.stored()) k.add(e.state());
        k.add(b.output());
        return k;
    }

    @Override
    protected void init() {
        BitVaultBlockEntity b = be();
        if (b == null) {
            onClose();
            return;
        }
        shownKey = key(b);
        w = Math.min(width - 10, 320);
        h = Math.min(height - 10, 30 + ROWS * ROW_H + 40);
        left = (width - w) / 2;
        top = (height - h) / 2;
        List<BagContents.Entry> rows = b.stored();
        int n = rows.size();
        scroll = Math.max(0, Math.min(scroll, n - ROWS));
        int listTop = top + 24;
        for (int r = 0; r < Math.min(ROWS, n - scroll); r++) {
            BagContents.Entry e = rows.get(scroll + r);
            int id = Block.getId(e.state());
            boolean isOut = e.state().equals(b.output());
            addRenderableWidget(Button.builder(Component.translatable(isOut ? "chysalis.vault.out_on" : "chysalis.vault.out"),
                            x -> send(ToolPayload.VAULT_OUTPUT, isOut ? -1 : id))
                    .bounds(left + w - 110, listTop + r * ROW_H, 52, 20)
                    .tooltip(Tooltip.create(Component.translatable("chysalis.vault.out.tip"))).build());
            addRenderableWidget(Button.builder(Component.translatable("chysalis.bag.take"), x -> send(ToolPayload.VAULT_TAKE, id))
                    .bounds(left + w - 56, listTop + r * ROW_H, 50, 20)
                    .tooltip(Tooltip.create(Component.translatable("chysalis.crusher.take_bits.tip"))).build());
        }
        if (n > ROWS) {
            addRenderableWidget(Button.builder(Component.literal("^"), x -> { scroll = Math.max(0, scroll - ROWS); rebuildWidgets(); })
                    .bounds(left + w - 128, listTop, 14, 20).build());
            addRenderableWidget(Button.builder(Component.literal("v"), x -> { scroll = Math.min(n - ROWS, scroll + ROWS); rebuildWidgets(); })
                    .bounds(left + w - 128, listTop + (ROWS - 1) * ROW_H, 14, 20).build());
        }
        int by = listTop + ROWS * ROW_H + 8;
        int hw = (w - 14) / 2;
        addRenderableWidget(Button.builder(Component.translatable("chysalis.bag.store"), x -> send(ToolPayload.VAULT_STORE))
                .bounds(left + 6, by, hw, 20)
                .tooltip(Tooltip.create(Component.translatable("chysalis.vault.store.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.brush.close"), x -> onClose())
                .bounds(left + 8 + hw, by, hw, 20).build());
    }

    private void send(int op, int... args) {
        ClientPlayNetworking.send(new ToolPayload(op, pos, Vec3.atCenterOf(pos), Direction.UP, InteractionHand.MAIN_HAND, args, new double[0]));
    }

    @Override
    public void tick() {
        super.tick();
        BitVaultBlockEntity b = be();
        var p = Minecraft.getInstance().player;
        if (b == null || p == null || p.distanceToSqr(Vec3.atCenterOf(pos)) > 64) onClose();
        else if (!Objects.equals(key(b), shownKey)) rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        BitVaultBlockEntity b = be();
        if (b == null) return;
        UiDraw.fill(g, left, top, left + w, top + h, 0xC0101010);
        UiDraw.frame(g, left, top, w, h, 0xFF555555);
        int listTop = top + 24;
        UiDraw.fill(g, left + 4, listTop - 4, left + w - 4, listTop + ROWS * ROW_H, 0xA0000000);
        super.extractRenderState(g, mouseX, mouseY, delta);
        List<BagContents.Entry> rows = b.stored();
        UiDraw.text(g, font, Component.translatable("chysalis.vault.title", b.total(), rows.size(), ChysalisConfig.vaultMaterials).getString(),
                left + 6, top + 7, 0xFFFFC830);
        int n = rows.size();
        if (n == 0) {
            int y = listTop + 6;
            for (String line : UiDraw.wrap(font, Component.translatable("chysalis.vault.empty_hint", ChysalisConfig.vaultRange).getString(), w - 20)) {
                UiDraw.text(g, font, line, left + 10, y, 0xFFCCCCCC);
                y += 11;
            }
        }
        for (int r = 0; r < Math.min(ROWS, n - scroll); r++) {
            BagContents.Entry e = rows.get(scroll + r);
            int y = listTop + r * ROW_H;
            UiDraw.fill(g, left + 8, y + 3, left + 22, y + 17, UiDraw.swatch(e.state()));
            UiDraw.frame(g, left + 8, y + 3, 14, 14, 0xFF000000);
            int bx0 = left + 26, bx1 = left + w - 132;
            float f = Math.min(1f, e.count() / (float) ChysalisConfig.vaultCapacity);
            UiDraw.fill(g, bx0, y + 14, bx1, y + 17, 0xFF303030);
            UiDraw.fill(g, bx0, y + 14, bx0 + (int) ((bx1 - bx0) * f), y + 17, 0xFFE0B040);
            String label = e.state().getBlock().getName().getString() + "  " + e.count();
            while (font.width(label) > bx1 - bx0 && label.length() > 4) label = label.substring(0, label.length() - 2);
            UiDraw.text(g, font, label, bx0, y + 3, 0xFFFFFFFF);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
