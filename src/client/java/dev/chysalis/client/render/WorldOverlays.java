package dev.chysalis.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.chysalis.beam.Beam;
import dev.chysalis.client.BlueprintScreen;
import dev.chysalis.client.ClientAim;
import dev.chysalis.client.ClientCompat;
import dev.chysalis.client.ClientTools;
import dev.chysalis.client.PadScreen;
import dev.chysalis.item.BeamSettings;
import dev.chysalis.item.BeamToolItem;
import dev.chysalis.item.BlueprintItem;
import dev.chysalis.item.StampData;
import dev.chysalis.item.StampItem;
import dev.chysalis.logic.ChiselRules;
import dev.chysalis.logic.ToolOps;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.voxel.BeamMath;
import dev.chysalis.voxel.BoxMesher;
import dev.chysalis.voxel.FaceMesher;
import dev.chysalis.voxel.StampPattern;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.Voxels;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Everything drawn in the world that is not a block entity (spec 22): beams from the synced registry,
 * and the per-player previews - beam ghost, blueprint ghost (red when blocked), stamp preview (red,
 * merged boxes), Chisel Pad cursor (yellow). Submitted through Fabric's LevelRenderEvents.COLLECT_SUBMITS
 * so it is batched with the rest of the frame.
 */
public final class WorldOverlays {
    private static final int FULL_BRIGHT = 0xF000F0;
    private static final double BEAM_VIEW = 96;

    private WorldOverlays() {}

    /** Last built preview mesh and the inputs it was built from (previews are rebuilt only when these change). */
    private static final class Cached {
        Object key;
        List<ChiselMesh.Group> groups;

        List<ChiselMesh.Group> get(Object k, java.util.function.Supplier<List<ChiselMesh.Group>> build) {
            if (groups == null || !java.util.Objects.equals(k, key)) {
                groups = build.get();
                key = k;
            }
            return groups;
        }
    }

    private static final Cached STAMP = new Cached(), BLUEPRINT = new Cached(), PAD = new Cached();

    /** VERIFY(26.3): LevelRenderEvents.COLLECT_SUBMITS / LevelRenderContext#submitNodeCollector. */
    public static void init() {
        LevelRenderEvents.COLLECT_SUBMITS.register(WorldOverlays::submit);
    }

    private static void submit(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        BlockAndTintGetter tl = ClientCompat.tintGetter(level);
        SubmitNodeCollector collector = ctx.submitNodeCollector();
        PoseStack ps = ctx.poseStack();
        Vec3 cam = ctx.levelState().cameraRenderState.pos;

        for (Beam b : ClientBeams.all()) {
            double[] a = b.start();
            if (cam.distanceToSqr(a[0], a[1], a[2]) > BEAM_VIEW * BEAM_VIEW) continue;
            double[] e = b.end();
            int light = ClientBeams.light(tl, BlockPos.containing((a[0] + e[0]) / 2, (a[1] + e[1]) / 2, (a[2] + e[2]) / 2));
            draw(collector, ps, cam, a[0], a[1], a[2], ClientBeams.mesh(b, tl), light);
        }
        try {
            selection(level, collector, ps, cam);
            wand(level, collector, ps, cam);
        } catch (RuntimeException ex) {
            // never take the frame down
        }
        try {
            previews(mc, level, tl, collector, ps, cam);
        } catch (RuntimeException ex) {
            // a preview must never take the frame down
        }
    }

    private static Object wandKey;
    private static dev.chysalis.api.client.ChysalisRender.Mesh wandMesh;
    private static BlockPos wandOrigin;

    /** Chysalis Wand: outlines the blocks the wand would change (green), recomputed when the aim changes. */
    private static void wand(ClientLevel level, SubmitNodeCollector collector, PoseStack ps, Vec3 cam) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        boolean wand = false;
        for (InteractionHand h : InteractionHand.values()) wand |= player.getItemInHand(h).getItem() instanceof dev.chysalis.item.WandItem;
        if (!wand) return;
        var hit = dev.chysalis.client.ClientAim.blockHit();
        if (hit == null) return;
        int[] v = dev.chysalis.logic.ChiselOps.insideVoxel(hit.getBlockPos(), hit.getLocation(), hit.getDirection());
        Object key = java.util.List.of(hit.getBlockPos(), v[0], v[1], v[2], hit.getDirection(), dev.chysalis.client.ClientTools.wandMode,
                dev.chysalis.client.ClientBrush.size, level.getGameTime() / 20);
        if (!key.equals(wandKey)) {
            wandKey = key;
            var plan = dev.chysalis.logic.WandOps.plan(level, hit.getBlockPos(), v, hit.getDirection(),
                    dev.chysalis.client.ClientTools.wandMode, dev.chysalis.client.ClientBrush.size);
            java.util.List<dev.chysalis.api.client.ChysalisRender.Box> boxes = new java.util.ArrayList<>();
            wandOrigin = hit.getBlockPos();
            for (BlockPos bp : plan.grids().keySet()) {
                if (boxes.size() >= 256) break;
                double x = bp.getX() - wandOrigin.getX(), y = bp.getY() - wandOrigin.getY(), z = bp.getZ() - wandOrigin.getZ();
                boxes.add(new dev.chysalis.api.client.ChysalisRender.Box(x + 0.01, y + 0.01, z + 0.01, x + 0.99, y + 0.99, z + 0.99, 0xC060FF60));
            }
            wandMesh = boxes.isEmpty() ? null : dev.chysalis.api.client.ChysalisRender.outline(dev.chysalis.api.client.ChysalisRender.view(level), boxes, 0.012f);
        }
        if (wandMesh != null) {
            dev.chysalis.api.client.ChysalisRender.submitAt(wandMesh, collector, ps, cam, wandOrigin.getX(), wandOrigin.getY(), wandOrigin.getZ(), FULL_BRIGHT);
        }
    }

    private static Object selKey;
    private static dev.chysalis.api.client.ChysalisRender.Mesh selMesh;

    /** The wrench's box selection: a cyan frame (shown while a wrench is in hand). */
    private static void selection(ClientLevel level, SubmitNodeCollector collector, PoseStack ps, Vec3 cam) {
        var a = dev.chysalis.client.ClientTools.selA;
        var player = Minecraft.getInstance().player;
        if (a == null || player == null) return;
        boolean wrench = false;
        for (InteractionHand h : InteractionHand.values()) wrench |= player.getItemInHand(h).getItem() instanceof dev.chysalis.item.WrenchItem;
        if (!wrench) return;
        var b = dev.chysalis.client.ClientTools.selB != null ? dev.chysalis.client.ClientTools.selB : a;
        var box = net.minecraft.world.level.levelgen.structure.BoundingBox.fromCorners(a, b);
        Object key = java.util.List.of(box.getXSpan(), box.getYSpan(), box.getZSpan(), dev.chysalis.client.ClientTools.selB != null);
        if (!key.equals(selKey) || selMesh == null) {
            int color = dev.chysalis.client.ClientTools.selB != null ? 0xE040E0FF : 0xC0FFFFFF;
            selMesh = dev.chysalis.api.client.ChysalisRender.outline(dev.chysalis.api.client.ChysalisRender.view(level),
                    java.util.List.of(new dev.chysalis.api.client.ChysalisRender.Box(-0.002, -0.002, -0.002,
                            box.getXSpan() + 0.002, box.getYSpan() + 0.002, box.getZSpan() + 0.002, color)), 0.02f);
            selKey = key;
        }
        dev.chysalis.api.client.ChysalisRender.submitAt(selMesh, collector, ps, cam, box.minX(), box.minY(), box.minZ(), FULL_BRIGHT);
    }

    private static void draw(SubmitNodeCollector collector, PoseStack ps, Vec3 cam, double ox, double oy, double oz,
                             List<ChiselMesh.Group> groups, int light) {
        if (groups == null || groups.isEmpty()) return;
        ps.pushPose();
        ps.translate(ox - cam.x, oy - cam.y, oz - cam.z);
        for (ChiselMesh.Group g : groups) {
            collector.submitCustomGeometry(ps, g.renderType(), (pose, vc) -> g.emit(pose, vc, light));
        }
        ps.popPose();
    }

    // ------------------------------------------------------------------------------------------------

    /** Translucent block-atlas render type, borrowed from ice (works with any block sprite). */
    static RenderType translucent(BlockAndTintGetter level) {
        MaterialAppearance glass = MaterialAppearance.get(Blocks.ICE.defaultBlockState(), level, BlockPos.ZERO);
        return glass.faces[0].isEmpty() ? null : glass.faces[0].get(0).renderType();
    }

    private static void previews(Minecraft mc, ClientLevel level, BlockAndTintGetter tl, SubmitNodeCollector collector,
                                 PoseStack ps, Vec3 cam) {
        RenderType tr = translucent(tl);
        if (tr == null) return;
        var player = mc.player;

        // Chisel Pad cursor
        PadScreen pad = PadScreen.active;
        if (pad != null) {
            BlockPos bp = pad.blockPos();
            int[] l = pad.local();
            List<ChiselMesh.Group> groups = PAD.get(java.util.List.of(pad, bp, l[0], l[1], l[2], dev.chysalis.client.ClientBrush.size,
                    dev.chysalis.client.ClientBrush.shape, dev.chysalis.client.ClientBrush.extrude, tr), () -> {
                MeshBuilder mb = new MeshBuilder();
                solidBoxes(mb, tr, pad.brushMask(), 0x66FFE030, tl);
                byte[] cur = new byte[Voxels.SIZE];
                cur[Voxels.index(l[0], l[1], l[2])] = 1;
                solidBoxes(mb, tr, cur, 0x99FFFFFF, tl);
                return mb.build();
            });
            draw(collector, ps, cam, bp.getX(), bp.getY(), bp.getZ(), groups, FULL_BRIGHT);
        }

        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof BeamToolItem) {
                beamGhost(stack, tl, tr, collector, ps, cam);
                break;
            }
            if (stack.getItem() instanceof BlueprintItem) {
                blueprintGhost(stack, level, tl, tr, collector, ps, cam);
                break;
            }
            if (stack.getItem() instanceof StampItem) {
                stampPreview(stack, level, tl, tr, collector, ps, cam);
                break;
            }
        }
    }

    private static void beamGhost(ItemStack stack, BlockAndTintGetter tl, RenderType tr, SubmitNodeCollector collector,
                                  PoseStack ps, Vec3 cam) {
        double[] a = ClientTools.beamStart;
        if (a == null) return;
        BeamSettings s = stack.getOrDefault(ModComponents.BEAM_SETTINGS, BeamSettings.DEFAULT);
        double[] b = ClientTools.beamAim(s.snap());
        if (b == null) return;
        int len = BeamMath.lengthBits(a, b, dev.chysalis.config.ChysalisConfig.beamMaxLength * 16);
        if (len < 1) return;
        b = BeamMath.exactEnd(a, b, len);
        BlockState mat = s.materialOrNull();
        if (mat == null) mat = Blocks.SNOW_BLOCK.defaultBlockState();
        BeamMath.Geom g = BeamMath.of(a[0], a[1], a[2], b[0], b[1], b[2], s.width(), 0);
        int color = len < BeamMath.MIN_LENGTH_BITS ? 0x8CFF5050 : 0x8CFFFFFF;
        draw(collector, ps, cam, a[0], a[1], a[2], ClientBeams.build(g, s.width(), mat, 0, false, len, tl, color, tr), FULL_BRIGHT);
    }

    private static void blueprintGhost(ItemStack stack, ClientLevel level, BlockAndTintGetter tl, RenderType tr,
                                       SubmitNodeCollector collector, PoseStack ps, Vec3 cam) {
        VoxelGrid<BlockState> design = stack.get(ModComponents.VOXELS);
        if (design == null) return;
        BlockPos at;
        BlueprintScreen panel = BlueprintScreen.active;
        if (panel != null) {
            at = panel.anchor();
        } else {
            BlockHitResult hit = ClientAim.blockHit();
            if (hit == null) return;
            at = level.getBlockState(hit.getBlockPos()).canBeReplaced() ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());
        }
        boolean ok = BlueprintScreen.spotFree(at);
        final BlockPos fat = at;
        List<ChiselMesh.Group> groups = BLUEPRINT.get(java.util.List.of(design, ok, tr), () -> {
            int color = ok ? 0xA0FFFFFF : 0xA0FF4040;
            MeshBuilder mb = new MeshBuilder();
            int boxes = 0;
            byte[] raw = design.raw();
            for (int m = 1; m <= design.palette().size(); m++) {
                byte[] mask = new byte[Voxels.SIZE];
                for (int i = 0; i < Voxels.SIZE; i++) if ((raw[i] & 0xFF) == m) mask[i] = 1;
                List<BoxMesher.Box> list = BoxMesher.boxes(mask);
                boxes += list.size();
                if (boxes > 90) return List.of(); // spec: large designs skip the preview
                MaterialAppearance app = MaterialAppearance.get(design.palette().get(m - 1), tl, fat);
                for (BoxMesher.Box b : list) texturedBox(mb, tr, app, b, color);
            }
            return mb.build();
        });
        draw(collector, ps, cam, at.getX(), at.getY(), at.getZ(), groups, FULL_BRIGHT);
    }

    private static void stampPreview(ItemStack stack, ClientLevel level, BlockAndTintGetter tl, RenderType tr,
                                     SubmitNodeCollector collector, PoseStack ps, Vec3 cam) {
        StampData d = stack.getOrDefault(ModComponents.STAMP, StampData.EMPTY);
        if (d.textures() || d.reset() || !d.hasPattern()) return;
        BlockHitResult hit = ClientAim.blockHit();
        if (hit == null) return;
        BlockPos pos = hit.getBlockPos();
        if (!ChiselRules.isValidToolTarget(level, pos, level.getBlockState(pos))) return;
        VoxelGrid<BlockState> g = ClientAim.grid(level, pos);
        if (g == null) return;
        int face = ToolOps.faceIndex(hit.getDirection());
        List<ChiselMesh.Group> groups = STAMP.get(java.util.List.of(g, d, face, tr), () -> {
            int[] set = StampPattern.carveSet(g.raw(), d.pattern(), face);
            if (set.length == 0) return List.of();
            byte[] mask = new byte[Voxels.SIZE];
            for (int i : set) mask[i] = 1;
            MeshBuilder mb = new MeshBuilder();
            solidBoxes(mb, tr, mask, 0x80FF2828, tl);
            return mb.build();
        });
        draw(collector, ps, cam, pos.getX(), pos.getY(), pos.getZ(), groups, FULL_BRIGHT);
    }

    /** Flat-coloured translucent boxes (snow sprite tinted), grown a hair against z-fighting. */
    private static void solidBoxes(MeshBuilder mb, RenderType tr, byte[] mask, int color, BlockAndTintGetter tl) {
        MaterialAppearance white = MaterialAppearance.get(Blocks.SNOW_BLOCK.defaultBlockState(), tl, BlockPos.ZERO);
        for (BoxMesher.Box b : BoxMesher.boxes(mask)) texturedBox(mb, tr, white, b, color);
    }

    /** One box (voxel units) with each face textured like the material's face at that spot (UV continuity). */
    private static void texturedBox(MeshBuilder mb, RenderType tr, MaterialAppearance app, BoxMesher.Box b, int color) {
        float e = 0.002f;
        float[] lo = {b.x0() / 16f - e, b.y0() / 16f - e, b.z0() / 16f - e};
        float[] hi = {b.x1() / 16f + e, b.y1() / 16f + e, b.z1() / 16f + e};
        for (int dir = 0; dir < 6; dir++) {
            List<MaterialAppearance.Layer> layers = app.faces[dir];
            if (layers.isEmpty()) continue;
            MaterialAppearance.Layer layer = layers.get(0);
            int axis = FaceMesher.AXIS[dir];
            int ua = FaceMesher.PLANE[axis][0], va = FaceMesher.PLANE[axis][1];
            int[] n = FaceMesher.NORMALS[dir];
            float plane = n[axis] > 0 ? hi[axis] : lo[axis];
            float[][] uv = {{lo[ua], lo[va]}, {hi[ua], lo[va]}, {hi[ua], hi[va]}, {lo[ua], hi[va]}};
            float[][] c = new float[4][3];
            for (int k = 0; k < 4; k++) {
                c[k][axis] = plane;
                c[k][ua] = uv[k][0];
                c[k][va] = uv[k][1];
            }
            float e1x = c[1][0] - c[0][0], e1y = c[1][1] - c[0][1], e1z = c[1][2] - c[0][2];
            float e2x = c[3][0] - c[0][0], e2y = c[3][1] - c[0][1], e2z = c[3][2] - c[0][2];
            float cx = e1y * e2z - e1z * e2y, cy = e1z * e2x - e1x * e2z, cz = e1x * e2y - e1y * e2x;
            boolean flip = cx * n[0] + cy * n[1] + cz * n[2] < 0;
            int col = ChiselMesh.mul(layer.color(), color);
            for (int k = 0; k < 4; k++) {
                int i = flip ? (4 - k) % 4 : k;
                float a = Math.max(0, Math.min(1, uv[i][0])), bb = Math.max(0, Math.min(1, uv[i][1]));
                mb.vertex(tr, c[i][0], c[i][1], c[i][2], layer.u(a, bb), layer.v(a, bb), col, n[0], n[1], n[2]);
            }
        }
    }
}
