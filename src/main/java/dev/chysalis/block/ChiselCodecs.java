package dev.chysalis.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.chysalis.voxel.VoxelGrid;
import dev.chysalis.voxel.VoxelRle;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.state.BlockState;

import java.nio.ByteBuffer;
import java.util.List;

/**
 * Serialization of chiseled data: palette = list of block states, voxels = RLE-compressed bytes.
 * The same codec backs block entity NBT and the item data component.
 */
public final class ChiselCodecs {
    private ChiselCodecs() {}

    public static final Codec<byte[]> VOXEL_BYTES = Codec.BYTE_BUFFER.comapFlatMap(
            buf -> {
                byte[] rle = new byte[buf.remaining()];
                buf.duplicate().get(rle);
                byte[] vox = VoxelRle.decode(rle);
                return vox != null ? DataResult.success(vox) : DataResult.error(() -> "bad chiseled voxel data");
            },
            vox -> ByteBuffer.wrap(VoxelRle.encode(vox)));

    public static final Codec<VoxelGrid<BlockState>> GRID = RecordCodecBuilder.create(i -> i.group(
            BlockState.CODEC.listOf().fieldOf("palette").forGetter(ChiselCodecs::paletteOf),
            VOXEL_BYTES.fieldOf("voxels").forGetter(g -> g.raw())
    ).apply(i, VoxelGrid::of));

    public static final StreamCodec<ByteBuf, VoxelGrid<BlockState>> GRID_STREAM = ByteBufCodecs.fromCodec(GRID);

    private static List<BlockState> paletteOf(VoxelGrid<BlockState> g) {
        return g.palette();
    }
}
