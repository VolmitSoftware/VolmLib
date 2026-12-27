package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.NativeBlockChangeSet;
import art.arcane.volmlib.nativelib.terrain.NativeBlockChangeSnapshot;
import art.arcane.volmlib.nativelib.terrain.NativePlacementFailures;
import art.arcane.volmlib.nativelib.terrain.feature.NativeImportedFeaturePolicy;
import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import it.unimi.dsi.fastutil.ints.IntArraySet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Places the features of other dimensions in their land, with the order, the seeds and the heights of their own dimension.
 * The {@code importedFeatures} of a pack speak of Iris' own ground and do not count here.
 */
public final class NativeLandFeatureStage<D> {
    private final NativeLandPolicy<D> policy;
    private final Map<Integer, Runtime<D>> runtimes = new ConcurrentHashMap<>();
    private final ThreadLocal<NativeLandPolicy.Land> placing = new ThreadLocal<>();

    public NativeLandFeatureStage(NativeLandPolicy<D> policy) {
        this.policy = Objects.requireNonNull(policy);
    }

    /** Orders the features of every land once, on the first chunk. */
    public void prepare(WorldGenLevel level) {
        D dimension = policy.dimension();
        if (dimension == null || isReady(dimension)) {
            return;
        }
        synchronized (this) {
            if (!isReady(dimension)) {
                Registry<Biome> biomes = level.registryAccess().lookupOrThrow(Registries.BIOME);
                runtimes.put(policy.runtimeId(), new Runtime<>(dimension, policy.lands().stream().map(land -> order(land, biomes)).toList(),
                        NativeLandBiomes.none(biomes)));
            }
        }
    }

    private boolean isReady(D dimension) {
        Runtime<D> runtime = runtimes.get(policy.runtimeId());
        return runtime != null && runtime.dimension() == dimension;
    }

    public void evictRuntime(int runtimeId) {
        runtimes.remove(runtimeId);
    }

    private Features order(NativeLandPolicy.Land land, Registry<Biome> biomes) {
        Map<String, Holder<Biome>> known = NativeLandBiomes.known(land, biomes);
        List<String> missing = land.biomes().stream().filter(biome -> !known.containsKey(biome)).toList();
        if (!missing.isEmpty()) {
            policy.error("finds no biome " + String.join(", ", missing) + " of " + land.dimension() + " on this server", null);
        }
        NativeLandGenerator generator = new NativeLandGenerator(policy, land.id(), new NativeLandBiomeSource(policy, land.id(), biomes, true),
                NativeLandFeatureStage::settings);
        List<FeatureSorter.StepFeatureData> steps = List.of();
        try {
            steps = FeatureSorter.buildFeaturesPerStep(List.copyOf(known.values()), biome -> settings(biome).features(), true);
        } catch (IllegalStateException failure) {
            policy.error("places no features in the land of " + land.dimension() + ": " + failure.getMessage(), failure);
        }
        return new Features(land, known, steps, generator);
    }

    private static BiomeGenerationSettings settings(Holder<Biome> biome) {
        return biome.value().getGenerationSettings();
    }

    /** Null outside of this stage's own pass. Some features ask the world's generator instead of the one they are given. */
    public BiomeGenerationSettings generationSettings(Holder<Biome> biome) {
        return placing.get() == null ? null : settings(biome);
    }

    /** The sea level of the land while its features are placed, else the one given. */
    public int seaLevel(int outside) {
        NativeLandPolicy.Land land = placing.get();
        return land == null ? outside : land.seaLevel();
    }

    public boolean reaches(int chunkX, int chunkZ) {
        return policy.dimension() != null && policy.lands(chunkX, chunkZ).length > 0;
    }

    public void run(WorldGenLevel level, ChunkAccess chunk) {
        ChunkPos center = chunk.getPos();
        run(level, chunk, new NativeBlockChangeSet.Bounds(
                center.x() - 1, center.z() - 1, center.x() + 1, center.z() + 1, level.getMinY(), level.getHeight()));
    }

    /** @param changing the chunks whose deferred blocks follow what the features change */
    public void run(WorldGenLevel level, ChunkAccess chunk, NativeBlockChangeSet.Bounds changing) {
        if (policy.dimension() == null) {
            return;
        }
        ChunkPos center = chunk.getPos();
        int[] lands = policy.lands(center.x(), center.z());
        if (lands.length == 0) {
            return;
        }
        Runtime<D> runtime = runtimes.get(policy.runtimeId());
        NativeImportedFeaturePolicy<D> world = policy.features();
        NativeBlockChangeSet tracked = world.trackedBlockPositions(changing);
        NativeBlockChangeSnapshot.BlockReader<Block> reader = (x, y, z) -> level.getBlockState(new BlockPos(x, y, z)).getBlock();
        NativeBlockChangeSnapshot<Block> before = NativeBlockChangeSnapshot.capture(tracked, reader);
        NativeBlockChangeSet changes = tracked.isEmpty() ? NativeBlockChangeSet.disabled() : NativeBlockChangeSet.create(tracked.bounds());
        NativeImportedFeaturePolicy.Placement placement = world.placement(center.x(), center.z());
        WorldGenLevel shown = placement.guarded() || !tracked.isEmpty() ? NativeLandWorld.guarded(level, center, placement, changes) : level;
        try {
            for (int land : lands) {
                place(shown, center, runtime.lands().get(land), runtime.none());
            }
        } finally {
            level.setCurrentlyGenerating(null);
            before.collectChanges(changes, reader);
            world.invalidateBlockChanges(changes);
        }
    }

    private void place(WorldGenLevel level, ChunkPos center, Features features, Holder<Biome> none) {
        NativeLandPolicy.Land land = features.land();
        NativeLandViews views = new NativeLandViews(NativeLandFrame.ofLand(level, policy, land,
                new NativeLandBiomes(policy, land, features.biomes(), none, level.getSeed(), center.x(), center.z()), none, center.x(), center.z()));
        placing.set(land);
        try {
            placeSteps(level, center, features, new NativeLandPlacer(views, features.generator()), views.corner());
            NativeLandWorld.finish(views.columns(), center);
        } finally {
            placing.remove();
        }
    }

    private void placeSteps(WorldGenLevel level, ChunkPos center, Features features, NativeLandPlacer placer, BlockPos corner) {
        Registry<PlacedFeature> names = level.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE);
        List<Holder<Biome>> present = present(features, center);
        WorldgenRandom random = new WorldgenRandom(new XoroshiroRandomSource(RandomSupport.generateUniqueSeed()));
        long seed = random.setDecorationSeed(level.getSeed(), corner.getX(), corner.getZ());
        for (int step = 0; step < features.steps().size(); step++) {
            FeatureSorter.StepFeatureData order = features.steps().get(step);
            for (int index : indices(present, order, step)) {
                PlacedFeature feature = order.features().get(index);
                random.setFeatureSeed(seed, index, step);
                level.setCurrentlyGenerating(() -> name(names, feature));
                try {
                    placer.place(feature, random, corner);
                } catch (Throwable failure) {
                    NativePlacementFailures.skip(failure, "land feature", name(names, feature), corner.getX(), corner.getZ());
                }
            }
        }
    }

    private static String name(Registry<PlacedFeature> names, PlacedFeature feature) {
        return String.valueOf(names.getKey(feature));
    }

    private List<Holder<Biome>> present(Features features, ChunkPos center) {
        int land = features.land().id();
        Set<String> present = new HashSet<>();
        for (int chunkX = center.x() - 1; chunkX <= center.x() + 1; chunkX++) {
            for (int chunkZ = center.z() - 1; chunkZ <= center.z() + 1; chunkZ++) {
                if (Arrays.stream(policy.lands(chunkX, chunkZ)).anyMatch(owner -> owner == land)) {
                    present.addAll(policy.biomes(land, chunkX, chunkZ));
                }
            }
        }
        List<Holder<Biome>> biomes = new ArrayList<>();
        features.biomes().forEach((name, biome) -> {
            if (present.contains(name)) {
                biomes.add(biome);
            }
        });
        return biomes;
    }

    /** The features of a step in the biomes nearby, by their place in the order of the whole dimension. */
    private static int[] indices(List<Holder<Biome>> biomes, FeatureSorter.StepFeatureData order, int step) {
        IntSet indices = new IntArraySet();
        for (Holder<Biome> biome : biomes) {
            List<HolderSet<PlacedFeature>> steps = settings(biome).features();
            if (step < steps.size()) {
                steps.get(step).forEach(feature -> indices.add(order.indexMapping().applyAsInt(feature.value())));
            }
        }
        int[] sorted = indices.toIntArray();
        Arrays.sort(sorted);
        return sorted;
    }

    private record Features(NativeLandPolicy.Land land, Map<String, Holder<Biome>> biomes, List<FeatureSorter.StepFeatureData> steps,
                            NativeLandGenerator generator) {
    }

    private record Runtime<D>(D dimension, List<Features> lands, Holder<Biome> none) {
    }
}
