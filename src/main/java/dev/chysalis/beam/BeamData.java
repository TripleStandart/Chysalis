package dev.chysalis.beam;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.ArrayList;
import java.util.List;

/** Immutable per-level beam registry (stored as a Fabric data attachment on the level). */
public record BeamData(List<Beam> beams, int nextId) {
    public static final BeamData EMPTY = new BeamData(List.of(), 1);

    public static final Codec<BeamData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Beam.CODEC.listOf().fieldOf("beams").forGetter(BeamData::beams),
            Codec.INT.fieldOf("next_id").forGetter(BeamData::nextId)
    ).apply(i, BeamData::new));

    public BeamData {
        beams = List.copyOf(beams);
    }

    public Beam get(int id) {
        for (Beam b : beams) if (b.id() == id) return b;
        return null;
    }

    public BeamData with(Beam beam) {
        List<Beam> list = new ArrayList<>(beams);
        list.removeIf(b -> b.id() == beam.id());
        list.add(beam);
        return new BeamData(list, Math.max(nextId, beam.id() + 1));
    }

    public BeamData without(int id) {
        List<Beam> list = new ArrayList<>(beams);
        list.removeIf(b -> b.id() == id);
        return new BeamData(list, nextId);
    }
}
