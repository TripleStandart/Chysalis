package dev.chysalis.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.chysalis.item.ShapedData;
import dev.chysalis.registry.ModBlockEntities;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.voxel.BoxMesher;
import dev.chysalis.voxel.ShapeExpr;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A Shaped Block's data (spec section 13): material, shape id and orientation (4 turns x upright /
 * upside down). Collision follows the shape sampled at half-voxel-pairs (8 x 8 x 8).
 */
public class ShapedBlockEntity extends BlockEntity {
    @Override
    public void setLevel(net.minecraft.world.level.Level level) {
        super.setLevel(level);
        dev.chysalis.logic.HeightmapFix.queue(level, worldPosition); // old heightmaps let rain through
    }

    private static final String KEY = "chysalis_shaped";

    /**
     * rough: natural chiseling intensity (0-100) the shape was made with; its smooth surface is dented by
     * that much, seeded per block (see SmoothMesh#roughened).
     */
    public record Data(BlockState material, String shape, int turn, boolean flip, int rough, int seed) {
        public static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("material").forGetter(Data::material),
                Codec.STRING.fieldOf("shape").forGetter(Data::shape),
                Codec.INT.optionalFieldOf("turn", 0).forGetter(Data::turn),
                Codec.BOOL.optionalFieldOf("flip", false).forGetter(Data::flip),
                Codec.INT.optionalFieldOf("rough", 0).forGetter(Data::rough),
                Codec.INT.optionalFieldOf("seed", 0).forGetter(Data::seed)
        ).apply(i, Data::new));

        public Data(BlockState material, String shape, int turn, boolean flip) {
            this(material, shape, turn, flip, 0, 0);
        }

        public Data turned(int turn, boolean flip) {
            return new Data(material, shape, turn, flip, rough, seed);
        }

        public static final Data DEFAULT = new Data(Blocks.STONE.defaultBlockState(), "slope", 0, false);
    }

    private Data data = Data.DEFAULT;
    private volatile VoxelShape shape = Shapes.block();
    /** Client render cache, see ChiseledBlockEntity#clientMesh. */
    public volatile Object clientMesh;

    public ShapedBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SHAPED, pos, state);
    }

    public Data data() {
        return data;
    }

    /** Server: the block's LIGHT follows its material (and how much of it the shape holds). */
    public void syncLight() {
        if (level == null || level.isClientSide() || data() == null) return;
        BlockState st = getBlockState();
        if (!st.hasProperty(dev.chysalis.logic.BitLight.LIGHT)) return;
        int l = dev.chysalis.logic.BitLight.of(java.util.Map.of(data().material(),
                Math.max(1, dev.chysalis.logic.ShapeTrade.smoothValue(data().shape()))));
        if (st.getValue(dev.chysalis.logic.BitLight.LIGHT) != l) {
            level.setBlock(worldPosition, st.setValue(dev.chysalis.logic.BitLight.LIGHT, l), Block.UPDATE_ALL);
        }
    }

    public void setData(Data d) {
        apply(d);
        setChanged();
        syncLight();
        if (level != null && !level.isClientSide()) {
            BlockState st = getBlockState();
            level.sendBlockUpdated(worldPosition, st, st, Block.UPDATE_ALL);
        }
    }

    public VoxelShape shape() {
        return shape;
    }

    private void apply(Data d) {
        ShapeExpr.Shape s = ShapeExpr.get(d.shape());
        if (s == null) d = new Data(d.material(), "slope", d.turn(), d.flip(), d.rough(), d.seed());
        this.data = new Data(d.material(), d.shape(), Math.floorMod(d.turn(), 4), d.flip(), d.rough(), d.seed());
        this.shape = buildShape(this.data);
        this.clientMesh = null;
        remeshClient();
    }

    static VoxelShape buildShape(Data d) {
        ShapeExpr.Shape s = ShapeExpr.get(d.shape());
        if (s == null) return Shapes.block();
        byte[] mask = ShapeExpr.oriented(s, d.turn(), d.flip(), 2);
        VoxelShape out = Shapes.empty();
        for (BoxMesher.Box b : BoxMesher.boxes(mask)) {
            out = Shapes.joinUnoptimized(out, Shapes.box(b.x0() / 16.0, b.y0() / 16.0, b.z0() / 16.0,
                    b.x1() / 16.0, b.y1() / 16.0, b.z1() / 16.0), BooleanOp.OR);
        }
        return out.isEmpty() ? Shapes.box(0, 0, 0, 1, 1 / 16.0, 1) : out.optimize();
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store(KEY, Data.CODEC, data);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        apply(input.read(KEY, Data.CODEC).orElse(Data.DEFAULT));
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        ShapedData sd = components.get(ModComponents.SHAPED);
        if (sd != null) apply(new Data(sd.material(), sd.shape(), data.turn(), data.flip(), sd.rough(),
                sd.rough() > 0 ? (int) net.minecraft.util.Mth.getSeed(worldPosition) : 0));
    }

    /**
     * Immutable snapshot for the chunk mesher (client): replaced, never mutated, on every change.
     * Read by VoxelBlockModel on chunk builder threads. Overrides Fabric's RenderDataBlockEntity#getRenderData,
     * which Fabric API injects into every BlockEntity (no @Override so a package move can't break the build).
     */
    public Object getRenderData() {
        return data;
    }

    /** Client: new data arrived, re-mesh the chunk section (the terrain model reads getRenderData). */
    private void remeshClient() {
        if (level != null && level.isClientSide()) {
            BlockState st = getBlockState();
            level.sendBlockUpdated(worldPosition, st, st, Block.UPDATE_ALL);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
