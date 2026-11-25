package dev.chysalis.block;

import dev.chysalis.registry.ModBlockEntities;
import dev.chysalis.registry.ModComponents;
import dev.chysalis.voxel.BoxMesher;
import dev.chysalis.voxel.VoxelGrid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Stores the voxel data of one chiseled block, its exact collision/outline shape (cached, swapped
 * atomically because shape queries may run off-thread) and, on the client, the cached render mesh.
 */
public class ChiseledBlockEntity extends BlockEntity {
    @Override
    public void setLevel(net.minecraft.world.level.Level level) {
        super.setLevel(level);
        dev.chysalis.logic.HeightmapFix.queue(level, worldPosition); // old heightmaps let rain through
    }

    private static final String KEY = "chysalis";

    private VoxelGrid<BlockState> grid = VoxelGrid.empty();
    private volatile VoxelShape shape = Shapes.block();

    /** Client-only render cache (a client class; typed Object so the server never loads it). Null = rebuild. */
    public volatile Object clientMesh;

    public ChiseledBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CHISELED, pos, state);
    }

    /** A defensive copy of the voxel data. */
    public VoxelGrid<BlockState> copyGrid() {
        return grid.copy();
    }

    /** Read-only view for rendering; do not mutate. */
    public VoxelGrid<BlockState> gridView() {
        return grid;
    }

    public VoxelShape shape() {
        return shape;
    }

    /** Replaces the data (server side), recomputes the shape and syncs to clients. */
    public void setGrid(VoxelGrid<BlockState> newGrid) {
        applyGrid(newGrid.copy());
        setChanged();
        syncLight();
        if (level != null && !level.isClientSide()) {
            BlockState st = getBlockState();
            level.sendBlockUpdated(worldPosition, st, st, Block.UPDATE_ALL);
        }
    }

    /** Server: the block's LIGHT follows its glowing bits. */
    public void syncLight() {
        if (level == null || level.isClientSide()) return;
        BlockState st = getBlockState();
        if (!st.hasProperty(dev.chysalis.logic.BitLight.LIGHT)) return;
        int[] counts = grid.counts();
        java.util.Map<BlockState, Integer> bits = new java.util.HashMap<>();
        for (int m = 1; m < counts.length; m++) if (counts[m] > 0) bits.merge(grid.palette().get(m - 1), counts[m], Integer::sum);
        int l = dev.chysalis.logic.BitLight.of(bits);
        if (st.getValue(dev.chysalis.logic.BitLight.LIGHT) != l) {
            level.setBlock(worldPosition, st.setValue(dev.chysalis.logic.BitLight.LIGHT, l), Block.UPDATE_ALL);
        }
    }

    private void applyGrid(VoxelGrid<BlockState> g) {
        this.grid = g;
        this.shape = buildShape(g);
        this.clientMesh = null;
        remeshClient();
    }

    static VoxelShape buildShape(VoxelGrid<BlockState> g) {
        List<BoxMesher.Box> boxes = BoxMesher.boxes(g.raw());
        if (boxes.isEmpty()) return Shapes.empty();
        if (boxes.size() == 1 && boxes.get(0).volume() == 4096) return Shapes.block();
        VoxelShape s = Shapes.empty();
        for (BoxMesher.Box b : boxes) {
            s = Shapes.joinUnoptimized(s, Shapes.box(b.x0() / 16.0, b.y0() / 16.0, b.z0() / 16.0,
                    b.x1() / 16.0, b.y1() / 16.0, b.z1() / 16.0), net.minecraft.world.phys.shapes.BooleanOp.OR);
        }
        return s.optimize();
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store(KEY, ChiselCodecs.GRID, grid);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        applyGrid(input.read(KEY, ChiselCodecs.GRID).orElseGet(VoxelGrid::empty));
    }

    /** Placing a picked-up chiseled block item restores its design (vanilla calls this on BlockItem placement). */
    @Override
    protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        VoxelGrid<BlockState> g = components.get(ModComponents.VOXELS);
        if (g != null) {
            applyGrid(g.copy());
            syncLight();
            if (level != null && !level.isClientSide()) {
                BlockState st = getBlockState();
                level.sendBlockUpdated(worldPosition, st, st, Block.UPDATE_ALL);
            }
        }
    }

    /**
     * Immutable snapshot for the chunk mesher (client): replaced, never mutated, on every change.
     * Read by VoxelBlockModel on chunk builder threads. Overrides Fabric's RenderDataBlockEntity#getRenderData,
     * which Fabric API injects into every BlockEntity (no @Override so a package move can't break the build).
     */
    public Object getRenderData() {
        return grid;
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
