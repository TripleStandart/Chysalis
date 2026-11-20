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
import java.util.Optional;

/**
 * Immutable contents of a Bit Bag: bit counts per material, the material used for placing and which
 * materials the bag collects.
 * <ul>
 *   <li>selected: chosen by the player (or the first material that went into an empty bag) and kept
 *       even when it runs out, so placing never silently switches to another material;</li>
 *   <li>filtered / filter: false = collect every material (default), true = only the listed ones.</li>
 * </ul>
 */
public record BagContents(List<Entry> entries, Optional<BlockState> selected, boolean filtered, List<BlockState> filter) {
    public record Entry(BlockState state, int count) {
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockState.CODEC.fieldOf("state").forGetter(Entry::state),
                Codec.INT.fieldOf("count").forGetter(Entry::count)
        ).apply(i, Entry::new));
    }

    public static final BagContents EMPTY = new BagContents(List.of(), Optional.empty(), false, List.of());

    /** Stored form; "selected" (an index) is read from bags saved by older versions. */
    private record Raw(List<Entry> entries, int legacySelected, Optional<BlockState> selectedState,
                       boolean filtered, List<BlockState> filter) {}

    public static final Codec<BagContents> CODEC = RecordCodecBuilder.<Raw>create(i -> i.group(
            Entry.CODEC.listOf().fieldOf("entries").forGetter(Raw::entries),
            Codec.INT.optionalFieldOf("selected", -1).forGetter(Raw::legacySelected),
            BlockState.CODEC.optionalFieldOf("selected_state").forGetter(Raw::selectedState),
            Codec.BOOL.optionalFieldOf("filtered", false).forGetter(Raw::filtered),
            BlockState.CODEC.listOf().optionalFieldOf("filter", List.of()).forGetter(Raw::filter)
    ).apply(i, Raw::new)).xmap(
            r -> {
                Optional<BlockState> sel = r.selectedState();
                if (sel.isEmpty() && !r.entries().isEmpty()) {
                    int k = r.legacySelected() < 0 ? 0 : Math.floorMod(r.legacySelected(), r.entries().size());
                    sel = Optional.of(r.entries().get(k).state());
                }
                return new BagContents(r.entries(), sel, r.filtered(), r.filter());
            },
            b -> new Raw(b.entries(), -1, b.selected(), b.filtered(), b.filter()));

    public static final StreamCodec<ByteBuf, BagContents> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

    public BagContents {
        entries = List.copyOf(entries);
        filter = List.copyOf(filter);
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

    /** The material used for placing (may have 0 bits left), or null if nothing was ever chosen. */
    public BlockState selectedState() {
        return selected.orElse(null);
    }

    /** Whether this bag collects bits of the material. */
    public boolean accepts(BlockState state) {
        return !filtered || filter.contains(state);
    }

    public BagContents withCount(BlockState state, int count) {
        List<Entry> list = new ArrayList<>(entries);
        list.removeIf(e -> e.state().equals(state));
        if (count > 0) list.add(new Entry(state, count));
        list.sort(Comparator.comparingInt(Entry::count).reversed());
        Optional<BlockState> sel = selected.isEmpty() && count > 0 ? Optional.of(state) : selected;
        return new BagContents(list, sel, filtered, filter);
    }

    /** Contents with these entries and selection (Bit Vault item data). */
    public BagContents withEntries(List<Entry> list, BlockState selected) {
        return new BagContents(List.copyOf(list), Optional.ofNullable(selected), filtered, filter);
    }

    public BagContents withSelected(BlockState state) {
        return new BagContents(entries, Optional.ofNullable(state), filtered, filter);
    }

    public BagContents withFiltered(boolean on) {
        return new BagContents(entries, selected, on, filter);
    }

    /** Adds or removes a material from the collect list. */
    public BagContents withFilter(BlockState state, boolean collect) {
        List<BlockState> f = new ArrayList<>(filter);
        f.remove(state);
        if (collect) f.add(state);
        return new BagContents(entries, selected, filtered, f);
    }
}
