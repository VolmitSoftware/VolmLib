package net.fabricmc.fabric.impl.biome;

import java.util.List;
import java.util.Map;

/** Stand-in with the names that {@code LandPlacement} looks for. */
public final class TheEndBiomeData {
    record Entry(String entry, double weight) {
    }

    static final class Picker {
        private final List<Entry> entries;

        Picker(List<Entry> entries) {
            this.entries = entries;
        }
    }

    private static final Map<String, Picker> END_BIOMES_MAP =
            Map.of("end_highlands", new Picker(List.of(new Entry("end_highlands", 1.0D), new Entry("mod:spires", 0.5D))));
    private static final Map<String, Picker> END_MIDLANDS_MAP = Map.of();
    private static final Map<String, Picker> END_BARRENS_MAP = Map.of();

    private TheEndBiomeData() {
    }
}
