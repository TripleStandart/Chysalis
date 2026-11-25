package dev.chysalis.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.chysalis.Chysalis;
import dev.chysalis.block.ShapedBlockEntity;
import dev.chysalis.client.ClientBrush;
import dev.chysalis.client.ClientCompat;
import dev.chysalis.item.BagContents;
import dev.chysalis.item.ShapedData;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.Voxels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Item previews (0.2.7): bits show a small cube of their block, picked-up chiseled / shaped blocks show
 * their real geometry (rotating, still or flat in inventory slots, Mod Menu setting) and a bit bag with
 * a chosen material shows that bit on its icon. Implemented as special item model renderers
 * ({@code "type": "minecraft:special"} item models) that replay the same meshes as the world renderer.
 */
public final class ItemPreviews {
    public static final int CHISELED = 0, BIT = 1, SHAPED = 2, BAG = 3;
    private static final String[] NAMES = {"chiseled", "bit", "shaped", "bag_bit"};

    private ItemPreviews() {}

    /** Registers the renderer types. SpecialModelRenderers.ID_MAPPER is private in 26.3: reflection. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void register() {
        try {
            var f = SpecialModelRenderers.class.getDeclaredField("ID_MAPPER");
            f.setAccessible(true);
            Object mapper = f.get(null);
            var put = mapper.getClass().getMethod("put", Object.class, Object.class);
            put.setAccessible(true);
            for (int k = 0; k < NAMES.length; k++) put.invoke(mapper, Chysalis.id(NAMES[k]), codec(k));
            put.invoke(mapper, Chysalis.id("addon"), AddonUnbaked.CODEC);
            var f2 = net.minecraft.client.renderer.item.ItemModels.class.getDeclaredField("ID_MAPPER");
            f2.setAccessible(true);
            Object items = f2.get(null);
            var put2 = items.getClass().getMethod("put", Object.class, Object.class);
            put2.setAccessible(true);
            put2.invoke(items, Chysalis.id("preview"), PreviewModel.Unbaked.CODEC);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Chysalis.LOG.warn("Chysalis: item previews unavailable ({}); items use their flat icons.", e.toString());
        }
    }

    private static MapCodec<Unbaked> codec(int kind) {
        return RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.BOOL.optionalFieldOf("gui", false).forGetter(Unbaked::gui)
        ).apply(i, gui -> new Unbaked(kind, gui)));
    }

    private static final Map<Integer, MapCodec<Unbaked>> CODECS = new java.util.HashMap<>();

    public record Unbaked(int kind, boolean gui) implements SpecialModelRenderer.Unbaked<Object> {
        @Override
        public SpecialModelRenderer<Object> bake(SpecialModelRenderer.BakingContext context) {
            return new Renderer(kind, gui);
        }

        @Override
        public MapCodec<? extends SpecialModelRenderer.Unbaked<Object>> type() {
            return CODECS.computeIfAbsent(kind, ItemPreviews::codec);
        }
    }

    /**
     * Wraps the gui preview so the gui item cache follows the setting: inventory icons are rendered once
     * into an atlas and reused unless the model says it is animated or its identity changes.
     */
    public record PreviewModel(net.minecraft.client.renderer.item.ItemModel inner) implements net.minecraft.client.renderer.item.ItemModel {
        @Override
        public void update(net.minecraft.client.renderer.item.ItemStackRenderState state, ItemStack stack,
                           net.minecraft.client.renderer.item.ItemModelResolver resolver, net.minecraft.world.item.ItemDisplayContext ctx,
                           net.minecraft.client.multiplayer.@Nullable ClientLevel level, net.minecraft.world.entity.@Nullable ItemOwner owner, int seed) {
            inner.update(state, stack, resolver, ctx, level, owner, seed);
            state.appendModelIdentityElement("chysalis_preview_" + ClientBrush.previewMode + "_" + ClientBrush.glassFrames);
            if (ClientBrush.previewMode == 0) state.setAnimated();
        }

        public record Unbaked(net.minecraft.client.renderer.item.ItemModel.Unbaked model)
                implements net.minecraft.client.renderer.item.ItemModel.Unbaked {
            public static final MapCodec<Unbaked> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                    net.minecraft.client.renderer.item.ItemModels.CODEC.fieldOf("model").forGetter(Unbaked::model)
            ).apply(i, Unbaked::new));

            @Override
            public MapCodec<? extends net.minecraft.client.renderer.item.ItemModel.Unbaked> type() {
                return CODEC;
            }

            @Override
            public net.minecraft.client.renderer.item.ItemModel bake(net.minecraft.client.renderer.item.ItemModel.BakingContext ctx,
                                                                    org.joml.Matrix4fc transform) {
                return new PreviewModel(model.bake(ctx, transform));
            }

            @Override
            public void resolveDependencies(net.minecraft.client.resources.model.ResolvableModel.Resolver resolver) {
                model.resolveDependencies(resolver);
            }
        }
    }

    // ---- add-on previews (public API: ChysalisRender.registerItemPreview) ---------------------------

    public record AddonUnbaked(net.minecraft.resources.Identifier source, boolean gui) implements SpecialModelRenderer.Unbaked<Object> {
        public static final MapCodec<AddonUnbaked> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                net.minecraft.resources.Identifier.CODEC.fieldOf("source").forGetter(AddonUnbaked::source),
                Codec.BOOL.optionalFieldOf("gui", false).forGetter(AddonUnbaked::gui)
        ).apply(i, AddonUnbaked::new));

        @Override
        public SpecialModelRenderer<Object> bake(SpecialModelRenderer.BakingContext context) {
            return new AddonRenderer(source, gui);
        }

        @Override
        public MapCodec<? extends SpecialModelRenderer.Unbaked<Object>> type() {
            return CODEC;
        }
    }

    private record Placed(float dx, float dy, float dz, List<ChiselMesh.Group> groups) {}

    private record AddonMesh(float scale, float cx, float cy, float cz, List<Placed> parts) {}

    private static final Map<Object, AddonMesh> ADDON_CACHE = new LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Object, AddonMesh> e) {
            return size() > 128;
        }
    };

    static final class AddonRenderer implements SpecialModelRenderer<Object> {
        private final net.minecraft.resources.Identifier source;
        private final boolean gui;

        AddonRenderer(net.minecraft.resources.Identifier source, boolean gui) {
            this.source = source;
            this.gui = gui;
        }

        @Override
        public @Nullable Object extractArgument(ItemStack stack) {
            var src = RenderApiImpl.PREVIEWS.get(source);
            if (src == null) return null;
            Object key = src.key(stack);
            return key == null ? null : List.of(source, key);
        }

        @Override
        public void submit(@Nullable Object arg, PoseStack ps, SubmitNodeCollector collector, int light, int overlay,
                           boolean foil, int outline) {
            if (arg == null) return;
            var mc = Minecraft.getInstance();
            if (mc.level == null) return;
            if (cacheLevel != mc.level) {
                CACHE.clear();
                ADDON_CACHE.clear();
                cacheLevel = mc.level;
            }
            AddonMesh m = ADDON_CACHE.get(arg);
            if (m == null) {
                m = buildAddon(((List<?>) arg).get(1));
                ADDON_CACHE.put(arg, m);
            }
            if (m.parts().isEmpty()) return;
            ps.pushPose();
            if (gui) {
                switch (ClientBrush.previewMode) {
                    case 0 -> Renderer.spin(ps, 30, (System.currentTimeMillis() % 9000L) * 360f / 9000f + 225f);
                    case 1 -> Renderer.spin(ps, 30, 225);
                    default -> { }
                }
            }
            // fit the cells' bounding box into the unit block, centred
            ps.translate(0.5f, 0.5f, 0.5f);
            ps.scale(m.scale(), m.scale(), m.scale());
            ps.translate(-m.cx(), -m.cy(), -m.cz());
            for (Placed p : m.parts()) {
                ps.pushPose();
                ps.translate(p.dx(), p.dy(), p.dz());
                RenderApiImpl.submit(p.groups(), ps, collector, light);
                ps.popPose();
            }
            ps.popPose();
        }

        private AddonMesh buildAddon(Object key) {
            var src = RenderApiImpl.PREVIEWS.get(source);
            List<Placed> parts = new java.util.ArrayList<>();
            int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
            try {
                BlockAndTintGetter tg = ClientCompat.tintGetter(Minecraft.getInstance().level);
                for (var c : src.cells(key)) {
                    parts.add(new Placed(c.dx(), c.dy(), c.dz(), ChiselMesh.build(c.grid().copy(), tg, BlockPos.ZERO).groups()));
                    x0 = Math.min(x0, c.dx()); y0 = Math.min(y0, c.dy()); z0 = Math.min(z0, c.dz());
                    x1 = Math.max(x1, c.dx() + 1); y1 = Math.max(y1, c.dy() + 1); z1 = Math.max(z1, c.dz() + 1);
                }
            } catch (RuntimeException e) {
                Chysalis.LOG.warn("Chysalis: item preview '{}' failed: {}", source, e.toString());
                return new AddonMesh(1, 0, 0, 0, List.of());
            }
            if (parts.isEmpty()) return new AddonMesh(1, 0, 0, 0, List.of());
            float size = Math.max(x1 - x0, Math.max(y1 - y0, z1 - z0));
            return new AddonMesh(1f / size, (x0 + x1) / 2f, (y0 + y1) / 2f, (z0 + z1) / 2f, parts);
        }

        @Override
        public void getExtents(java.util.function.Consumer<Vector3fc> out) {
            for (int i = 0; i < 8; i++) out.accept(new Vector3f(i & 1, (i >> 1) & 1, (i >> 2) & 1));
        }
    }

    /** Drops cached preview meshes (setting changes). */
    public static void clearCache() {
        CACHE.clear();
        ADDON_CACHE.clear();
    }

    // ---- mesh cache ------------------------------------------------------------------------------

    private static Object cacheLevel;
    private static final Map<Object, List<ChiselMesh.Group>> CACHE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Object, List<ChiselMesh.Group>> e) {
            return size() > 256;
        }
    };

    private static List<ChiselMesh.Group> mesh(int kind, Object arg) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        if (cacheLevel != mc.level) {
            CACHE.clear();
            cacheLevel = mc.level;
        }
        Object key = kind == CHISELED ? new IdKey(arg) : List.of(kind, arg);
        List<ChiselMesh.Group> g = CACHE.get(key);
        if (g != null) return g;
        BlockAndTintGetter tg = ClientCompat.tintGetter(mc.level);
        try {
            g = switch (kind) {
                case CHISELED -> {
                    @SuppressWarnings("unchecked") VoxelGrid<BlockState> grid = (VoxelGrid<BlockState>) arg;
                    yield ChiselMesh.build(grid.copy(), tg, BlockPos.ZERO).groups();
                }
                case SHAPED -> {
                    ShapedData d = (ShapedData) arg;
                    yield ShapedMesh.build(new ShapedBlockEntity.Data(d.material(), d.shape(), 0, false, d.rough(), 12345), tg, BlockPos.ZERO);
                }
                case BIT -> ChiselMesh.build(cube((BlockState) arg, 4, 11), tg, BlockPos.ZERO).groups();
                default -> ChiselMesh.build(VoxelGrid.filled((BlockState) arg), tg, BlockPos.ZERO).groups();
            };
        } catch (RuntimeException e) {
            g = List.of();
        }
        CACHE.put(key, g);
        return g;
    }

    /** Identity key: a design component is immutable, so the instance identifies the mesh. */
    private record IdKey(Object o) {
        @Override
        public boolean equals(Object other) {
            return other instanceof IdKey k && k.o == o;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(o);
        }
    }

    private static VoxelGrid<BlockState> cube(BlockState mat, int lo, int hi) {
        VoxelGrid<BlockState> g = VoxelGrid.filled(mat);
        for (int i = 0; i < Voxels.SIZE; i++) {
            int x = Voxels.x(i), y = Voxels.y(i), z = Voxels.z(i);
            if (x < lo || x > hi || y < lo || y > hi || z < lo || z > hi) g.set(i, 0);
        }
        return g;
    }

    // ---- renderer --------------------------------------------------------------------------------

    static final class Renderer implements SpecialModelRenderer<Object> {
        private final int kind;
        private final boolean gui;

        Renderer(int kind, boolean gui) {
            this.kind = kind;
            this.gui = gui;
        }

        @Override
        public @Nullable Object extractArgument(ItemStack stack) {
            return switch (kind) {
                case CHISELED -> stack.get(ModComponents.VOXELS);
                case SHAPED -> stack.get(ModComponents.SHAPED);
                case BIT -> stack.get(ModComponents.BIT_MATERIAL);
                default -> {
                    BagContents b = stack.get(ModComponents.BAG);
                    yield b == null ? null : b.selectedState();
                }
            };
        }

        @Override
        public void submit(@Nullable Object arg, PoseStack ps, SubmitNodeCollector collector, int light, int overlay,
                           boolean foil, int outline) {
            if (arg == null) return;
            List<ChiselMesh.Group> groups = mesh(kind, arg);
            if (groups == null || groups.isEmpty()) return;
            ps.pushPose();
            if (kind == BAG) {
                // small tilted bit in the lower right corner of the flat bag icon
                ps.translate(0.5f, 0.02f, 0.7f);
                ps.scale(0.42f, 0.42f, 0.42f);
                spin(ps, 30, 45);
            } else if (gui && (kind == CHISELED || kind == SHAPED)) {
                switch (ClientBrush.previewMode) {
                    case 0 -> spin(ps, 30, (System.currentTimeMillis() % 9000L) * 360f / 9000f + 225f);
                    case 1 -> spin(ps, 30, 225);
                    default -> { } // flat: front view (the gui base model has no rotation)
                }
            }
            final int l = light;
            for (ChiselMesh.Group g : groups) {
                collector.submitCustomGeometry(ps, g.renderType(), (pose, vc) -> g.emit(pose, vc, l));
            }
            ps.popPose();
        }

        /** Rotates around the block centre: x tilt, then y turn (degrees). */
        static void spin(PoseStack ps, float tiltX, float turnY) {
            ps.translate(0.5f, 0.5f, 0.5f);
            ps.mulPose(new Matrix4f().rotationX((float) Math.toRadians(tiltX)));
            ps.mulPose(new Matrix4f().rotationY((float) Math.toRadians(turnY)));
            ps.translate(-0.5f, -0.5f, -0.5f);
        }

        @Override
        public void getExtents(Consumer<Vector3fc> out) {
            for (int i = 0; i < 8; i++) out.accept(new Vector3f(i & 1, (i >> 1) & 1, (i >> 2) & 1));
        }
    }
}
