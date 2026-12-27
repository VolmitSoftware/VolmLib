package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import art.arcane.volmlib.nativelib.minecraft26_2.land.NativeLandPlacer;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureWorldgenAccess;

import net.minecraft.world.level.levelgen.placement.FeaturePlacer;
import it.unimi.dsi.fastutil.ints.IntArraySet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.carver.WorldCarver;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntBinaryOperator;
import java.util.Objects;
import art.arcane.volmlib.nativelib.terrain.NativePlacementFailures;
import art.arcane.volmlib.nativelib.terrain.NativeBlockChangeSet;
import art.arcane.volmlib.nativelib.terrain.NativeBlockChangeSnapshot;
import net.minecraft.world.level.block.Block;
import art.arcane.volmlib.nativelib.terrain.feature.NativeFeatureSelection;
import art.arcane.volmlib.nativelib.terrain.feature.NativeImportedFeatureControl;
import art.arcane.volmlib.nativelib.terrain.feature.NativeImportedFeaturePolicy;

/**
 * Bukkit twin of the modded imported-feature stage. Same control, same semantics, same seeds: the vanilla
 * placed-feature pass runs over Iris terrain for the features that the control lets through. A dimension
 * whose biomes declare none of those keeps no table, and its chunks never reach the pass.
 *
 * <p>Iris does its own native structure pass and calls the delegate with {@code addVanillaDecorations=false},
 * so the vanilla feature half never runs on its own. This reproduces that half only - structures are never
 * placed twice.
 *
 * <p>Threading: called from {@code applyBiomeDecoration} on the worldgen thread that owns the chunk. The
 * FEATURES chunk step is not parallel-safe.
 */
public final class NativeImportedFeatureStage<D> {
    private static final String CYCLE_MARKER = "Feature order cycle found";

    private final NativeImportedFeaturePolicy<D> policy;
    private final ConcurrentHashMap<Integer, RuntimeFeatureState<D>> runtimeStates = new ConcurrentHashMap<>();

    public NativeImportedFeatureStage(NativeImportedFeaturePolicy<D> policy) {
        this.policy = Objects.requireNonNull(policy, "policy");
    }

    /**
     * Generation settings for one biome holder, mapping Iris custom biomes onto their vanilla derivative.
     * Null without a table, so {@code BiomeFilter} then asks the biome itself.
     */
    public BiomeGenerationSettings generationSettings(Holder<Biome> biome) {
        RuntimeFeatureState<D> state = currentState();
        FeatureTable table = state == null ? null : state.featureTable();
        if (table == null) {
            return null;
        }
        String key = holderKey(biome);
        BiomeGenerationSettings scoped = table.scoped().get(key);
        if (scoped != null) {
            return scoped;
        }
        Holder<Biome> mapped = table.derivatives().get(key);
        return mapped == null ? null : mapped.value().getGenerationSettings();
    }

    /**
     * Builds the table on the first decorated chunk, or leaves the stage inert. A feature-order cycle is
     * reported once here and degrades to features-off; it never reaches chunk generation as a crash.
     */
    public void prepare(WorldGenLevel level) {
        D dimension = policy.dimension();
        int runtimeId = policy.runtimeId();
        if (settled(runtimeStates.get(runtimeId), dimension)) {
            return;
        }
        synchronized (this) {
            if (settled(runtimeStates.get(runtimeId), dimension)) {
                return;
            }
            runtimeStates.put(runtimeId, build(level, dimension));
        }
    }

    /** Whether the current dimension has a table. Only means something after {@link #prepare}. */
    public boolean isActive() {
        RuntimeFeatureState<D> state = currentState();
        return state != null && state.featureTable() != null;
    }

    public void evictRuntime(int runtimeId) {
        runtimeStates.remove(runtimeId);
    }

    private RuntimeFeatureState<D> currentState() {
        D dimension = policy.dimension();
        RuntimeFeatureState<D> state = runtimeStates.get(policy.runtimeId());
        return settled(state, dimension) ? state : null;
    }

    private boolean settled(RuntimeFeatureState<D> state, D dimension) {
        return state != null && state.dimension() == dimension;
    }

    private RuntimeFeatureState<D> build(WorldGenLevel level, D dimension) {
        NativeImportedFeatureControl control;
        try {
            control = policy.control();
        } catch (RuntimeException error) {
            policy.error("could not read importedFeatures for this dimension; features off: "
                    + error, error);
            return new RuntimeFeatureState<>(dimension, null);
        }
        if (!control.shouldGenerateFeatures()) {
            return new RuntimeFeatureState<>(dimension, null);
        }
        FeatureTable built;
        try {
            built = buildTable(level, control);
        } catch (Throwable error) {
            policy.error("importedFeatures is off for " + dimensionKey()
                    + ": feature table construction failed: " + error, error);
            return new RuntimeFeatureState<>(dimension, null);
        }
        if (built == null || built.placed().size() == 0) {
            return new RuntimeFeatureState<>(dimension, null);
        }
        policy.info("importedFeatures on for " + dimensionKey() + ": " + built.placed().size()
                + " features, " + built.biomes().size() + " biomes, " + built.steps().size() + " steps, " + built.derivatives().size()
                + " custom-biome derivative maps");
        return new RuntimeFeatureState<>(dimension, built);
    }

    private FeatureTable buildTable(WorldGenLevel level, NativeImportedFeatureControl control) {
        Registry<Biome> registry = level.registryAccess().lookupOrThrow(Registries.BIOME);
        Set<String> visibleKeys = new LinkedHashSet<>();
        for (String key : policy.visibleBiomeKeys()) {
            addKey(visibleKeys, key);
        }
        // Registry-ordered walk, never a hash-ordered set: FeatureSorter's cycle detection walks this list and
        // an unordered walk makes detection depend on JVM hash order.
        List<Holder<Biome>> biomes = new ArrayList<>();
        Map<String, Holder<Biome>> byKey = new HashMap<>();
        registry.listElements().forEach((Holder.Reference<Biome> reference) -> {
            String key = holderKey(reference);
            if (key != null && visibleKeys.contains(key)) {
                biomes.add(reference);
                byKey.put(key, reference);
            }
        });
        if (biomes.isEmpty()) {
            policy.error("importedFeatures is on but " + dimensionKey()
                    + " exposes no registered biomes; features off", null);
            return null;
        }
        Map<String, Holder<Biome>> derivatives = customBiomeDerivatives(registry, byKey);
        Map<String, BiomeGenerationSettings> scoped = scopedSettings(biomes, derivatives, control);
        List<FeatureSorter.StepFeatureData> steps;
        try {
            steps = FeatureSorter.buildFeaturesPerStep(biomes,
                    (Holder<Biome> biome) -> settingsFor(biome, derivatives, scoped).features(), true);
        } catch (IllegalStateException error) {
            String message = error.getMessage();
            if (message == null || !message.contains(CYCLE_MARKER)) {
                throw error;
            }
            policy.error("importedFeatures is off for " + dimensionKey()
                    + ": the registered placed features cannot be ordered. " + message
                    + ". Deny one of them in one of the biomes with importedFeatures.biomeRules.", error);
            return null;
        }
        NativeFeatureSelection placed = NativeFeatureSelection.of(control,
                steps.stream().map(FeatureSorter.StepFeatureData::features).toList(),
                featureKeys(biomes, derivatives, scoped)::get);
        return new FeatureTable(placed, List.copyOf(biomes), Set.copyOf(biomes),
                Map.copyOf(byKey), steps, Map.copyOf(derivatives), Map.copyOf(scoped));
    }

    private Map<String, Holder<Biome>> customBiomeDerivatives(Registry<Biome> registry,
                                                            Map<String, Holder<Biome>> byKey) {
        Map<String, Holder<Biome>> derivatives = new HashMap<>();
        for (NativeImportedFeaturePolicy.DerivativeGroup group : policy.customBiomeDerivatives()) {
            String derivativeKey = normalizeKey(group.derivativeKey());
            Holder<Biome> derivative = byKey.get(derivativeKey);
            if (derivative == null) {
                derivative = resolveHolder(registry, derivativeKey);
            }
            if (derivative == null) {
                policy.warn("importedFeatures: vanilla derivative " + derivativeKey + " of biome "
                        + group.source() + " is not registered; its custom biomes generate no imported features");
                continue;
            }
            for (String customKey : group.customKeys()) {
                derivatives.put(customKey, derivative);
            }
        }
        return derivatives;
    }

    private static Holder<Biome> resolveHolder(Registry<Biome> registry, String key) {
        if (registry == null || key == null || key.isBlank()) {
            return null;
        }
        Identifier identifier = Identifier.tryParse(key);
        if (identifier == null) {
            return null;
        }
        return registry.get(identifier).<Holder<Biome>>map((Holder.Reference<Biome> reference) -> reference)
                .orElse(null);
    }

    private static BiomeGenerationSettings settingsFor(Holder<Biome> biome,
                                                       Map<String, Holder<Biome>> derivatives,
                                                       Map<String, BiomeGenerationSettings> scoped) {
        String key = holderKey(biome);
        BiomeGenerationSettings scopedSettings = scoped.get(key);
        if (scopedSettings != null) {
            return scopedSettings;
        }
        Holder<Biome> mapped = derivatives.get(key);
        return mapped == null
                ? biome.value().getGenerationSettings()
                : mapped.value().getGenerationSettings();
    }

    private static Map<PlacedFeature, String> featureKeys(List<Holder<Biome>> biomes, Map<String, Holder<Biome>> derivatives,
                                                          Map<String, BiomeGenerationSettings> scoped) {
        Map<PlacedFeature, String> keys = new IdentityHashMap<>();
        for (Holder<Biome> biome : biomes) {
            for (HolderSet<PlacedFeature> step : settingsFor(biome, derivatives, scoped).features()) {
                for (Holder<PlacedFeature> feature : step) {
                    feature.unwrapKey().ifPresent((ResourceKey<PlacedFeature> key) ->
                            keys.put(feature.value(), key.identifier().toString()));
                }
            }
        }
        return keys;
    }

    private static Map<String, BiomeGenerationSettings> scopedSettings(List<Holder<Biome>> biomes,
                                                                       Map<String, Holder<Biome>> derivatives,
                                                                       NativeImportedFeatureControl control) {
        if (!control.narrowsBiomes()) {
            return Map.of();
        }
        Map<String, BiomeGenerationSettings> scoped = new HashMap<>(biomes.size());
        for (Holder<Biome> biome : biomes) {
            String key = holderKey(biome);
            if (key == null) {
                continue;
            }
            Holder<Biome> mapped = derivatives.get(key);
            Holder<Biome> source = mapped == null ? biome : mapped;
            String sourceKey = holderKey(source);
            if (sourceKey == null) {
                continue;
            }
            Set<String> tags = new HashSet<>();
            source.tags().forEach((TagKey<Biome> tag) -> tags.add(tag.location().toString().toLowerCase(Locale.ROOT)));
            scoped.put(key, scopeSettings(source.value().getGenerationSettings(), sourceKey, tags, control));
        }
        return scoped;
    }

    static BiomeGenerationSettings scopeSettings(BiomeGenerationSettings settings, String biomeKey, Set<String> biomeTags,
                                                 NativeImportedFeatureControl control) {
        BiomeGenerationSettings.PlainBuilder builder = new BiomeGenerationSettings.PlainBuilder();
        for (Holder<WorldCarver> carver : settings.getCarvers()) {
            builder.addCarver(carver);
        }
        List<HolderSet<PlacedFeature>> steps = settings.features();
        for (int step = 0; step < steps.size(); step++) {
            for (Holder<PlacedFeature> feature : steps.get(step)) {
                String featureKey = feature.unwrapKey()
                        .map((ResourceKey<PlacedFeature> key) -> key.identifier().toString().toLowerCase(Locale.ROOT))
                        .orElse(null);
                if (featureKey == null || control.shouldGenerateInBiome(biomeKey, biomeTags, featureKey)) {
                    builder.addFeature(step, feature);
                }
            }
        }
        return builder.build();
    }


    /**
     * Runs the vanilla placed-feature pass for one chunk on the calling worldgen thread. A no-op
     * without a table.
     */
    public void run(WorldGenLevel level, ChunkAccess chunk, ChunkGenerator owner) {
        run(level, chunk, owner, NativeStructureWorldgenAccess.changeBounds(level, chunk.getPos()));
    }

    /** @param changing the chunks whose deferred blocks follow what the features change */
    public void run(WorldGenLevel level, ChunkAccess chunk, ChunkGenerator owner, NativeBlockChangeSet.Bounds changing) {
        RuntimeFeatureState<D> state = currentState();
        FeatureTable table = state == null ? null : state.featureTable();
        if (table == null) {
            return;
        }
        ChunkPos centerPos = chunk.getPos();
        SectionPos sectionPos = SectionPos.of(centerPos, level.getMinSectionY());
        BlockPos origin = sectionPos.origin();
        Registry<PlacedFeature> featureRegistry = level.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE);
        List<FeatureSorter.StepFeatureData> steps = table.steps();
        WorldgenRandom random = new WorldgenRandom(new XoroshiroRandomSource(RandomSupport.generateUniqueSeed()));
        long decorationSeed = random.setDecorationSeed(level.getSeed(), origin.getX(), origin.getZ());
        NativeImportedFeaturePolicy.Placement placement = policy.placement(centerPos.x(), centerPos.z());
        Set<Holder<Biome>> chunkBiomes = chunkBiomes(level, sectionPos, table, placement);
        IntBinaryOperator surfaceFirstFreeY = placement.stacked()
                ? placement.surfaceFirstFreeY()
                : (x, z) -> level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        IntBinaryOperator floorFirstFreeY = placement.stacked()
                ? placement.floorFirstFreeY()
                : (x, z) -> level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
        NativeBlockChangeSet trackedPositions = policy.trackedBlockPositions(changing);
        NativeBlockChangeSet blockChanges = trackedPositions.isEmpty() ? NativeBlockChangeSet.disabled()
                : NativeBlockChangeSet.create(trackedPositions.bounds());
        NativeBlockChangeSnapshot<Block> snapshot = trackedPositions.isEmpty() ? null
                : NativeBlockChangeSnapshot.capture(trackedPositions,
                (x, y, z) -> level.getBlockState(new BlockPos(x, y, z)).getBlock());
        WorldGenLevel placementLevel = !placement.guarded() && blockChanges == NativeBlockChangeSet.disabled()
                ? level : NativeStructureWorldgenAccess.create(
                level, centerPos, surfaceFirstFreeY, floorFirstFreeY, placement.stacked(), placement.guarded(),
                position -> placement.guarded()
                        && placement.protectedPosition().test(position.getX(), position.getY(), position.getZ()),
                blockChanges);
        NativeLandPlacer besideLand = NativeLandPlacer.besideLand(policy.land(), placementLevel, centerPos, owner);

        IllegalStateException placementFailure = null;
        try {
            for (int stepIndex = 0; stepIndex < steps.size(); stepIndex++) {
                if (!table.placed().places(stepIndex) || !placement.runsStep().test(stepIndex)) {
                    continue;
                }
                placeStep(placementLevel, table, steps.get(stepIndex), featureRegistry, chunkBiomes, owner, besideLand,
                        random, decorationSeed, origin, stepIndex);
            }
        } catch (Throwable error) {
            placementFailure = new IllegalStateException("imported feature placement failed for chunk "
                    + centerPos.x() + "," + centerPos.z(), error);
            throw placementFailure;
        } finally {
            try {
                try {
                    if (snapshot != null) {
                        snapshot.collectChanges(blockChanges, (x, y, z) -> level.getBlockState(new BlockPos(x, y, z)).getBlock());
                    }
                } finally {
                    policy.invalidateBlockChanges(blockChanges);
                }
            } catch (Throwable error) {
                if (placementFailure == null) {
                    throw error;
                }
                placementFailure.addSuppressed(error);
            } finally {
                level.setCurrentlyGenerating(null);
            }
        }
    }

    private void placeStep(WorldGenLevel level, FeatureTable table, FeatureSorter.StepFeatureData stepData,
                           Registry<PlacedFeature> featureRegistry, Set<Holder<Biome>> chunkBiomes,
                           ChunkGenerator owner, NativeLandPlacer besideLand, WorldgenRandom random, long decorationSeed,
                           BlockPos origin, int stepIndex) {
        IntSet stepFeatures = new IntArraySet();
        for (Holder<Biome> biome : chunkBiomes) {
            List<HolderSet<PlacedFeature>> biomeFeatures = settingsFor(biome, table.derivatives(), table.scoped()).features();
            if (stepIndex >= biomeFeatures.size()) {
                continue;
            }
            for (Holder<PlacedFeature> feature : biomeFeatures.get(stepIndex)) {
                stepFeatures.add(stepData.indexMapping().applyAsInt(feature.value()));
            }
        }
        if (stepFeatures.isEmpty()) {
            return;
        }
        // Sorted global indices: identical ordering to vanilla, and each feature's seed comes from its own
        // global index, so denying one feature by its key never shifts another.
        int[] featureIndices = stepFeatures.toIntArray();
        Arrays.sort(featureIndices);
        for (int globalIndex : featureIndices) {
            if (!table.placed().places(stepIndex, globalIndex)) {
                continue;
            }
            PlacedFeature feature = stepData.features().get(globalIndex);
            random.setFeatureSeed(decorationSeed, globalIndex, stepIndex);
            level.setCurrentlyGenerating(() -> describeFeature(featureRegistry, feature));
            try {
                if (besideLand == null) {
                    new FeaturePlacer(level, owner).placeWithBiomeCheck(feature, random, origin);
                } else {
                    besideLand.place(feature, random, origin);
                }
            } catch (Throwable error) {
                NativePlacementFailures.skip(error, "imported feature", describeFeature(featureRegistry, feature), origin.getX(), origin.getZ());
            }
        }
    }

    private static String describeFeature(Registry<PlacedFeature> registry, PlacedFeature feature) {
        Identifier id = registry.getKey(feature);
        return id == null ? feature.toString() : id.toString();
    }

    private Set<Holder<Biome>> chunkBiomes(
            WorldGenLevel level,
            SectionPos sectionPos,
            FeatureTable table,
            NativeImportedFeaturePolicy.Placement placement
    ) {
        List<Holder<Biome>> collected = new ArrayList<>();
        ChunkPos.rangeClosed(sectionPos.chunk(), 1).forEach((ChunkPos chunkPos) -> {
            ChunkAccess neighbour = level.getChunk(chunkPos.x(), chunkPos.z(), ChunkStatus.BIOMES);
            LevelChunkSection[] sections = neighbour.getSections();
            for (int sectionIndex = 0; sectionIndex < sections.length; sectionIndex++) {
                LevelChunkSection section = sections[sectionIndex];
                if (!placement.stacked()) {
                    section.getBiomes().forEachInPalette(collected::add);
                    continue;
                }
                int sectionMinimumY = neighbour.getSectionYFromSectionIndex(sectionIndex) << 4;
                for (int quartY = 0; quartY < 4; quartY++) {
                    int internalY = sectionMinimumY + (quartY << 2) - level.getMinY();
                    for (int quartX = 0; quartX < 4; quartX++) {
                        int blockX = chunkPos.getMinBlockX() + (quartX << 2);
                        for (int quartZ = 0; quartZ < 4; quartZ++) {
                            int blockZ = chunkPos.getMinBlockZ() + (quartZ << 2);
                            if (placement.acceptedBiomePosition().test(blockX, internalY, blockZ)) {
                                collected.add(section.getBiomes().get(quartX << 2, quartY << 2, quartZ << 2));
                            }
                        }
                    }
                }
            }
        });
        Set<Holder<Biome>> present = new LinkedHashSet<>();
        for (Holder<Biome> biome : collected) {
            if (table.biomeSet().contains(biome)) {
                present.add(biome);
                continue;
            }
            String key = holderKey(biome);
            Holder<Biome> canonical = key == null ? null : table.byKey().get(key);
            if (canonical != null) {
                present.add(canonical);
            }
        }
        return present;
    }

    private static void addKey(Set<String> keys, String key) {
        String normalized = normalizeKey(key);
        if (normalized != null) {
            keys.add(normalized);
        }
    }

    private String dimensionKey() {
        return policy.dimensionKey();
    }

    private static String holderKey(Holder<Biome> holder) {
        return holder.unwrapKey()
                .map(key -> key.identifier().toString().toLowerCase(Locale.ROOT))
                .orElse(null);
    }

    private static String normalizeKey(String key) {
        Identifier identifier = key == null ? null : Identifier.tryParse(key);
        return identifier == null ? null : identifier.toString().toLowerCase(Locale.ROOT);
    }

    private record FeatureTable(NativeFeatureSelection placed,
                                List<Holder<Biome>> biomes, Set<Holder<Biome>> biomeSet,
                                Map<String, Holder<Biome>> byKey,
                                List<FeatureSorter.StepFeatureData> steps,
                                Map<String, Holder<Biome>> derivatives,
                                Map<String, BiomeGenerationSettings> scoped) {
    }

    private record RuntimeFeatureState<D>(D dimension, FeatureTable featureTable) {
    }
}
