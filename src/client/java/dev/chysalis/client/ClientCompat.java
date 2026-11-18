package dev.chysalis.client;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.BlockTintsFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;

import java.util.List;

/**
 * Every vanilla client call whose exact 26.3 name could not be confirmed while writing this port
 * (no network access to the 26.3 jars) is collected here, so a compile error after a game update is a
 * one-file fix. Each method notes what it was based on.
 */
public final class ClientCompat {
    private ClientCompat() {}

    /**
     * Baked model of a block state.
     * VERIFY(26.3): based on the 26.1 primer, "ModelManager#getBlockStateModelSet replaces getBlockModelShaper;
     * BlockStateModelSet has get". Fabric API 26.3 injects FabricBlockStateModelSet into BlockStateModelSet.
     */
    public static BlockStateModel blockModel(BlockState state) {
        return Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
    }

    /**
     * Tint colour (ARGB, alpha forced to 255) of a model quad with the given tint index, at a position.
     * VERIFY(26.3): 26.1 primer: "BlockColors#getColor was replaced by getTintSources and getTintSource";
     * BlockTintSource#colorInWorld(state, level, pos). Fabric factories (BlockColorRegistry) run only when
     * no vanilla tint source is registered, mirroring Fabric's own lookup order.
     */
    public static int tint(BlockState state, BlockAndTintGetter level, BlockPos pos, int tintIndex) {
        if (tintIndex < 0) return 0xFFFFFFFF;
        List<BlockTintSource> sources = Minecraft.getInstance().getBlockColors().getTintSources(state);
        if (sources != null && !sources.isEmpty()) {
            if (tintIndex < sources.size()) return 0xFF000000 | sources.get(tintIndex).colorInWorld(state, level, pos);
            return 0xFFFFFFFF;
        }
        BlockTintsFactory factory = BlockColorRegistry.getFactory(state);
        if (factory != null) {
            IntArrayList values = new IntArrayList();
            factory.collect(state, level, pos, values);
            if (tintIndex < values.size()) return 0xFF000000 | values.getInt(tintIndex);
        }
        return 0xFFFFFFFF;
    }

    /**
     * The client level as the tint/model lookup type. In 26.x BlockAndTintGetter lives in a client
     * package (net.minecraft.client.renderer.block), so the common Level type is cast; ClientLevel implements it.
     */
    public static BlockAndTintGetter tintGetter(Level level) {
        return (BlockAndTintGetter) level;
    }

    /**
     * Render type used when a source quad does not report an item render type.
     * VERIFY(26.3): Sheets.translucentItemSheet() exists since 1.17; the 26.1 primer names
     * Sheets.cutoutBlockItemSheet as a block-atlas sheet (26.2 removed cutoutBlockSheet/translucentBlockSheet).
     */
    public static RenderType fallbackRenderType(boolean translucent) {
        return translucent ? Sheets.translucentItemSheet() : Sheets.cutoutBlockItemSheet();
    }

    /** What the crosshair points at. VERIFY(26.3): Minecraft#hitResult field. */
    public static HitResult crosshairHit() {
        return Minecraft.getInstance().hitResult;
    }

    /** Action-bar message. VERIFY(26.3): the 26.2 primer moved "setOverlayMessage -> Hud#setOverlayMessage". */
    public static void overlay(net.minecraft.network.chat.Component msg) {
        Minecraft.getInstance().gui.hud.setOverlayMessage(msg, false);
    }

    /** VERIFY(26.3): the 26.2 primer moved "setScreen -> Gui#setScreen". */
    public static void openScreen(Screen screen) {
        Minecraft.getInstance().gui.setScreen(screen);
    }

    /** Partial tick of the current frame. VERIFY(26.3): Minecraft#getDeltaTracker (1.21+). */
    public static float partialTick() {
        return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
    }

    /** Aux1 = the sprint key (Luanti's "special" key). */
    public static boolean aux1() {
        return Minecraft.getInstance().options.keySprint.isDown();
    }

    public static boolean attackHeld() {
        return Minecraft.getInstance().options.keyAttack.isDown();
    }

    /** Ray from the player's eye (blocks only, no fluids), for tools with their own range. */
    public static HitResult pick(double range) {
        var player = Minecraft.getInstance().player;
        return player == null ? null : player.pick(range, 1.0f, false);
    }

    /**
     * Round image button using mod GUI sprites (normal and hovered). VERIFY(26.3): ImageButton +
     * WidgetSprites(enabled, enabledFocused) as in 1.20.2+.
     */
    public static net.minecraft.client.gui.components.Button spriteButton(int x, int y, int w, int h,
                                                                         String normal, String hover,
                                                                         net.minecraft.client.gui.components.Button.OnPress onPress,
                                                                         net.minecraft.network.chat.Component tooltip) {
        var sprites = new net.minecraft.client.gui.components.WidgetSprites(
                dev.chysalis.Chysalis.id(normal), dev.chysalis.Chysalis.id(hover));
        var b = new net.minecraft.client.gui.components.ImageButton(x, y, w, h, sprites, onPress,
                tooltip == null ? net.minecraft.network.chat.Component.empty() : tooltip);
        if (tooltip != null) b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tooltip));
        return b;
    }

    /** VERIFY(26.3): the 26.2 primer moved "screen -> Gui#screen". */
    public static Screen currentScreen() {
        return Minecraft.getInstance().gui.screen();
    }

    /** Rebuilds all chunk meshes (like F3+A) so a render setting takes effect; name looked up by reflection. */
    public static void reloadChunks() {
        Object lr = Minecraft.getInstance().levelRenderer;
        for (String name : new String[]{"allChanged", "reload", "needsUpdate"}) {
            try {
                var m = lr.getClass().getMethod(name);
                m.invoke(lr);
                return;
            } catch (ReflectiveOperationException ignored) {
            }
        }
        overlay(net.minecraft.network.chat.Component.translatable("chysalis.msg.press_f3a"));
    }
}
