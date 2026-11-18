package dev.chysalis.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Client settings (opened from Mod Menu): tool animations, arm swing, animation strength. */
public class ChysalisConfigScreen extends Screen {
    private static final int[] STRENGTHS = {50, 75, 100, 125, 150};
    private final Screen parent;

    public ChysalisConfigScreen(Screen parent) {
        super(Component.translatable("chysalis.config.title"));
        this.parent = parent;
    }

    private static Component onOff(boolean b) {
        return Component.translatable(b ? "options.on" : "options.off");
    }

    @Override
    protected void init() {
        int w = 220, x = width / 2 - w / 2, y = Math.max(28, height / 2 - 100);
        addRenderableWidget(Button.builder(Component.translatable("chysalis.config.animations", onOff(ClientBrush.animations)), b -> {
                    ClientBrush.animations = !ClientBrush.animations;
                    changed();
                }).bounds(x, y, w, 20)
                .tooltip(Tooltip.create(Component.translatable("chysalis.config.animations.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.config.strength", ClientBrush.animStrength), b -> {
                    int i = 0;
                    for (int k = 0; k < STRENGTHS.length; k++) if (STRENGTHS[k] == ClientBrush.animStrength) i = k;
                    ClientBrush.animStrength = STRENGTHS[(i + 1) % STRENGTHS.length];
                    changed();
                }).bounds(x, y + 24, w, 20)
                .tooltip(Tooltip.create(Component.translatable("chysalis.config.strength.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.config.swing",
                        Component.translatable("chysalis.config.swing." + ClientBrush.armSwing)), b -> {
                    ClientBrush.armSwing = (ClientBrush.armSwing + 1) % 3;
                    changed();
                }).bounds(x, y + 48, w, 20)
                .tooltip(Tooltip.create(Component.translatable("chysalis.config.swing.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.config.previews",
                        Component.translatable("chysalis.config.previews." + ClientBrush.previewMode)), b -> {
                    ClientBrush.previewMode = (ClientBrush.previewMode + 1) % 3;
                    changed();
                }).bounds(x, y + 72, w, 20)
                .tooltip(Tooltip.create(Component.translatable("chysalis.config.previews.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.config.glass",
                        Component.translatable("chysalis.config.glass." + ClientBrush.glassFrames)), b -> {
                    ClientBrush.glassFrames = (ClientBrush.glassFrames + 1) % 4;
                    ClientBrush.save();
                    dev.chysalis.client.render.BakedShape.clearCache();
                    dev.chysalis.client.render.ItemPreviews.clearCache();
                    ClientCompat.reloadChunks();
                    rebuildWidgets();
                }).bounds(x, y + 96, w, 20)
                .tooltip(Tooltip.create(Component.translatable("chysalis.config.glass.tip"))).build());
        addRenderableWidget(Button.builder(Component.translatable("chysalis.config.shapes_bits",
                        onOff(dev.chysalis.config.ChysalisConfig.shapesUseBits)), b -> {
                    dev.chysalis.config.ChysalisConfig.setShapesUseBits(!dev.chysalis.config.ChysalisConfig.shapesUseBits);
                    rebuildWidgets();
                }).bounds(x, y + 120, w, 20)
                .tooltip(Tooltip.create(Component.translatable("chysalis.config.shapes_bits.tip"))).build());
        Button forget = Button.builder(Component.translatable("chysalis.config.forget", ChiselGate.choiceCount()), b -> {
                    ChiselGate.forgetChoices();
                    rebuildWidgets();
                }).bounds(x, y + 144, w, 20)
                .tooltip(Tooltip.create(Component.translatable("chysalis.config.forget.tip"))).build();
        forget.active = ChiselGate.choiceCount() > 0;
        addRenderableWidget(forget);
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(x, y + 172, w, 20).build());
    }

    private void changed() {
        ClientBrush.save();
        rebuildWidgets();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        UiDraw.centered(g, font, getTitle().getString(), width / 2, Math.max(28, height / 2 - 100) - 16, 0xFFFFFFFF);
    }

    @Override
    public void onClose() {
        ClientCompat.openScreen(parent);
    }
}
