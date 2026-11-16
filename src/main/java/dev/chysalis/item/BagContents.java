package dev.chysalis.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Immutable contents of a Bit Bag: bit counts per material plus the selected material (used when the
 * bag places bits). Port of the Luanti bag metadata ({@code bag_get/bag_set/bag_add/bag_take}).
 */
public record BagContents(List<Entry> entries, int selected) {
    public record Entry(BlockState state, int count) {
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("state").forGetter(Entry::state),
                Codec.INT.fieldOf("count").forGetter(Entry::count)
        ).apply(i, Entry::new));
    }

    public static final BagContents EMPTY = new BagContents(List.of(), 0);

    public static final Codec<BagContents> CODEC = RecordCodecBuilder.create(i -> i.group(
            Entry.CODEC.listOf().fieldOf("entries").forGetter(BagContents::entries),
            Codec.INT.optionalFieldOf("selected", 0).forGetter(BagContents::selected)
    ).apply(i, BagContents::new));

    public static final StreamCodec<ByteBuf, BagContents> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    public BagContents {
        entries = List.copyOf(entries);
    }

    public int total() {
        int n = 0;
        for (Entry e : entries) n += e.count();
        return n;
    }

    public int count(BlockState state) {
        for (Entry e : entries) if (e.state().equals(state)) return e.count();
        return 0;
    }

    /** The material chosen for placing, or null if the bag is empty. */
    public BlockState selectedState() {
        if (entries.isEmpty()) return null;
        return entries.get(Math.floorMod(selected, entries.size())).state();
    }

    public BagContents withCount(BlockState state, int count) {
        List<Entry> list = new ArrayList<>(entries);
        BlockState sel = selectedState();
        list.removeIf(e -> e.state().equals(state));
        if (count > 0) list.add(new Entry(state, count));
        list.sort(Comparator.comparingInt(Entry::count).reversed());
        int newSel = 0;
        if (sel != null) {
            for (int k = 0; k < list.size(); k++) if (list.get(k).state().equals(sel)) newSel = k;
        }
        return new BagContents(list, newSel);
    }

    /** Selects the given material (no change if the bag has none of it). */
    public BagContents withSelected(BlockState state) {
        for (int k = 0; k < entries.size(); k++) {
            if (entries.get(k).state().equals(state)) return new BagContents(entries, k);
        }
        return this;
    }

    public BagContents cycleSelected() {
        return entries.isEmpty() ? this : new BagContents(entries, (selected + 1) % entries.size());
    }
}
