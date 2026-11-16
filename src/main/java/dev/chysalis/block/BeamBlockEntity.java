package dev.chysalis.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.chysalis.registry.ModBlockEntities;
import dev.chysalis.voxel.BoxMesher;
import dev.chysalis.voxel.Voxels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

/**
 * Invisible collision cell of one or more beams: which beams pass through and the solid voxels.
 * The world beam registry stays the source of truth (spec 17.1); this is a cache of it.
 */
public class BeamBlockEntity extends BlockEntity {
    private static final String KEY = "chysalis_beam";

    record Data(List<Integer> ids, byte[] occ) {
        static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.listOf().fieldOf("ids").forGetter(Data::ids),
                ChiselCodecs.VOXEL_BYTES.fieldOf("occ").forGetter(Data::occ)
        ).apply(i, Data::new));
    }

    private List<Integer> ids = new ArrayList<>();
    private byte[] occ = new byte[Voxels.SIZE];
    private volatile VoxelShape shape = Shapes.empty();

    public BeamBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BEAM, pos, state);
    }

    public List<Integer> ids() {
        return List.copyOf(ids);
    }

    public VoxelShape shape() {
        return shape;
    }

    public void set(List<Integer> newIds, byte[] newOcc) {
        apply(newIds, newOcc);
        setChanged();
        if (level != null && !level.isClientSide()) {
            BlockState st = getBlockState();
            level.sendBlockUpdated(worldPosition, st, st, Block.UPDATE_ALL);
        }
    }

    private void apply(List<Integer> newIds, byte[] newOcc) {
        this.ids = new ArrayList<>(newIds);
        this.occ = newOcc.length == Voxels.SIZE ? newOcc.clone() : new byte[Voxels.SIZE];
        VoxelShape s = Shapes.empty();
        for (BoxMesher.Box b : BoxMesher.boxes(occ)) {
            s = Shapes.joinUnoptimized(s, Shapes.box(b.x0() / 16.0, b.y0() / 16.0, b.z0() / 16.0,
                    b.x1() / 16.0, b.y1() / 16.0, b.z1() / 16.0), BooleanOp.OR);
        }
        this.shape = s.optimize();
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store(KEY, Data.CODEC, new Data(ids, occ));
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        input.read(KEY, Data.CODEC).ifPresent(d -> apply(d.ids(), d.occ()));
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
