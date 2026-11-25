package dev.chysalis.client;

import dev.chysalis.Chysalis;
import dev.chysalis.voxel.Brush;
import dev.chysalis.voxel.ShapeExpr;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * The player's tool preferences (spec 2.3): brush size / shape / extrude (shared by chisel, bits and bag),
 * shaper page and selection per page, pad grid toggle and side-panel side. Kept on the client, sent with
 * every action, remembered in config/chysalis-client.properties.
 */
public final class ClientBrush {
    public static int size = 1;
    public static Brush.Shape shape = Brush.Shape.CUBE;
    public static int extrude = 0;
    /** Block Shaper: true = Smooth page (default), false = Stepped page. */
    public static boolean shaperSmooth = true;
    public static String shaperSmoothSel = "slope";
    public static String shaperSteppedSel = "slope";
    /** Collapsed shape groups in the shaper menu. */
    public static final java.util.Set<String> shaperCollapsed = new java.util.HashSet<>();
    /** Chiseled item previews: 0 = slowly rotating 3D, 1 = still 3D, 2 = flat 2D (front view). */
    public static int previewMode = 0;
    /** Glass frames on chiseled glass: 0 = around the whole pane (across blocks), 1 = per block, 2 = block grid (vanilla), 3 = none. */
    public static int glassFrames = 0;
    /** Chisel Pad slice grid shown. */
    public static boolean padGrid = true;
    /** Side panels (pad, blueprint) docked right. */
    public static boolean panelRight = true;
    /** First-person tool animations (Punchy!-style). */
    public static boolean animations = true;
    /** Draw chiseled / shaped blocks with block entity renderers too (only for renderers without FRAPI). Restart. */
    public static boolean fallbackRenderer = false;
    /** Vanilla / Punchy! arm swing on tool use: 0 = auto (only when animations are off), 1 = on, 2 = off. */
    public static int armSwing = 0;
    /** Animation strength in percent (50..150). */
    public static int animStrength = 100;

    private ClientBrush() {}

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("chysalis-client.properties");
    }

    public static void load() {
        Path f = file();
        if (!Files.exists(f)) return;
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(f)) {
            p.load(r);
            int s = Integer.parseInt(p.getProperty("size", "1"));
            size = Brush.validSize(s) ? s : 1;
            shape = Brush.Shape.byId(Integer.parseInt(p.getProperty("shape", "0")));
            int e = Integer.parseInt(p.getProperty("extrude", "0"));
            extrude = Brush.validExtrude(e) ? e : 0;
            shaperSmooth = Boolean.parseBoolean(p.getProperty("shaper_smooth", "true"));
            shaperSmoothSel = validShape(p.getProperty("shaper_smooth_sel", "slope"), true);
            shaperSteppedSel = validShape(p.getProperty("shaper_stepped_sel", "slope"), false);
            padGrid = Boolean.parseBoolean(p.getProperty("pad_grid", "true"));
            shaperCollapsed.clear();
            for (String g : p.getProperty("shaper_collapsed", "").split(",")) if (!g.isBlank()) shaperCollapsed.add(g.trim());
            previewMode = Math.floorMod(Integer.parseInt(p.getProperty("preview_mode", "0")), 3);
            glassFrames = Math.floorMod(Integer.parseInt(p.getProperty("glass_frames", "0")), 4);
            panelRight = Boolean.parseBoolean(p.getProperty("panel_right", "true"));
            animations = Boolean.parseBoolean(p.getProperty("animations", "true"));
            fallbackRenderer = Boolean.parseBoolean(p.getProperty("fallback_renderer", "false"));
            armSwing = Math.floorMod(Integer.parseInt(p.getProperty("arm_swing", "0")), 3);
            animStrength = Math.max(50, Math.min(150, Integer.parseInt(p.getProperty("anim_strength", "100"))));
        } catch (IOException | NumberFormatException e) {
            Chysalis.LOG.warn("Could not read brush settings: {}", e.toString());
        }
    }

    private static String validShape(String id, boolean smooth) {
        return ShapeExpr.page(smooth).contains(id) ? id : "slope";
    }

    public static void save() {
        Properties p = new Properties();
        p.setProperty("size", Integer.toString(size));
        p.setProperty("shape", Integer.toString(shape.ordinal()));
        p.setProperty("extrude", Integer.toString(extrude));
        p.setProperty("shaper_smooth", Boolean.toString(shaperSmooth));
        p.setProperty("shaper_smooth_sel", shaperSmoothSel);
        p.setProperty("shaper_stepped_sel", shaperSteppedSel);
        p.setProperty("pad_grid", Boolean.toString(padGrid));
        p.setProperty("shaper_collapsed", String.join(",", shaperCollapsed));
        p.setProperty("preview_mode", Integer.toString(previewMode));
        p.setProperty("glass_frames", Integer.toString(glassFrames));
        p.setProperty("panel_right", Boolean.toString(panelRight));
        p.setProperty("animations", Boolean.toString(animations));
        p.setProperty("fallback_renderer", Boolean.toString(fallbackRenderer));
        p.setProperty("arm_swing", Integer.toString(armSwing));
        p.setProperty("anim_strength", Integer.toString(animStrength));
        try (Writer w = Files.newBufferedWriter(file())) {
            p.store(w, "Chysalis tool preferences");
        } catch (IOException e) {
            Chysalis.LOG.warn("Could not save brush settings: {}", e.toString());
        }
    }

    /** Currently selected shaper shape (of the current page). */
    public static String shaperShape() {
        return shaperSmooth ? shaperSmoothSel : shaperSteppedSel;
    }

    public static void setShaperShape(String id) {
        if (shaperSmooth) shaperSmoothSel = id;
        else shaperSteppedSel = id;
        save();
    }

    public static Component sizeName(int s) {
        return Component.translatable("chysalis.brush.size." + s);
    }

    public static Component shapeName(Brush.Shape sh) {
        return Component.translatable("chysalis.brush.shape." + sh.name().toLowerCase(java.util.Locale.ROOT));
    }

    public static Component extrudeName(int e) {
        if (e == 0) return Component.translatable("chysalis.brush.extrude.0");
        if (e == 1) return Component.translatable("chysalis.brush.extrude.1");
        return Component.translatable("chysalis.brush.extrude.n", e);
    }

    /** Flash text "Chisel: Shape, Size (n)". */
    public static Component summary() {
        return Component.translatable("chysalis.brush.current", shapeName(shape), sizeName(size), size);
    }

    public static Component shapeLabel(String id) {
        return Component.translatable("chysalis.shape." + id);
    }
}
