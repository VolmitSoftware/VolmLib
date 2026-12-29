package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeDragonCrystals;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeDragonGateways;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeStandIns;
import art.arcane.volmlib.nativelib.common.terrain.NativeGeneratorChain;
import art.arcane.volmlib.nativelib.terrain.NativeBlockChangeSet;
import art.arcane.volmlib.nativelib.terrain.NativeBukkitGeneratorContext;
import art.arcane.volmlib.nativelib.terrain.NativeDragonCrystal;
import art.arcane.volmlib.nativelib.terrain.NativeDragonGateway;
import art.arcane.volmlib.nativelib.terrain.NativeBiomeSourcePolicy;
import art.arcane.volmlib.nativelib.terrain.NativeBiomeRegistry;
import art.arcane.volmlib.nativelib.terrain.NativeGenerationRoute;
import art.arcane.volmlib.nativelib.terrain.NativeGenerationLease;
import art.arcane.volmlib.nativelib.terrain.NativeGenerationScope;
import art.arcane.volmlib.nativelib.terrain.NativeSpawnSelection;
import art.arcane.volmlib.nativelib.terrain.structure.StructureStartPlan;
import art.arcane.volmlib.nativelib.terrain.structure.StructureOwnershipRecordView;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeBukkitStructureStage;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureStateLifecycle;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeTerrainPipeline;



import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureVolumeSource;



import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeImportedFeatureStage;
import art.arcane.volmlib.nativelib.minecraft26_2.land.NativeLandFeatureStage;
import art.arcane.volmlib.nativelib.minecraft26_2.land.NativeLandStructures;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeBiomeCells;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeFeatureReplay;
import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;

import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeBiomeSourceImpl;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeBiomeRegistryImpl;

import art.arcane.volmlib.nativelib.terrain.structure.StructurePalette;

import art.arcane.volmlib.nativelib.v26_4_R1.terrain.InitialMobSpawner;

import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureWorldgenAccess;

import art.arcane.volmlib.nativelib.v26_4_R1.terrain.VanillaStructureBiomes;

import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeTerrainColumns;
import java.util.Optional;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeGenerationWriteGuard;
import java.util.function.LongPredicate;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureGenerationException;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureStartInjector;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureReferenceEnvelope;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureLocateResults;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureLocatePersistence;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureOwnershipRecovery;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructurePostProcessor;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureReferenceRepair;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureSurfaceFitter;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureTerrainIntegrator;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureVegetationClearer;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureVerticalPlacer;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.NativeStructureVanillaLocator;
import art.arcane.volmlib.nativelib.v26_4_R1.terrain.WorldgenTerrainHeightmaps;
import art.arcane.volmlib.nativelib.terrain.NativeBlockState;
import art.arcane.volmlib.nativelib.terrain.NativePlacementFailures;
import art.arcane.volmlib.util.math.RNG;
import art.arcane.volmlib.util.scheduling.FoliaScheduler;
import com.mojang.datafixers.util.Pair;
import io.papermc.paper.event.world.StructuresLocateEvent;
import org.bukkit.craftbukkit.generator.structure.CraftStructure;
import org.bukkit.craftbukkit.util.CraftLocation;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.feature.EndSpikeFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.bukkit.World;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.block.data.CraftBlockData;
import org.bukkit.craftbukkit.generator.CustomChunkGenerator;
import org.bukkit.block.data.BlockData;
import io.papermc.paper.configuration.WorldConfiguration;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.IntBinaryOperator;
import java.util.function.LongUnaryOperator;
import java.util.function.Predicate;
import java.util.function.Supplier;

public class NativeChunkGenerator<C, D, P extends StructureStartPlan, O extends StructureOwnershipRecordView<O>, R extends NativeGenerationRoute> extends CustomChunkGenerator implements LongPredicate, Supplier<List<EndSpikeFeature.EndSpike>>, BiFunction<List<EndCrystal>, Integer, Boolean>, BooleanSupplier, Callable<List<BlockPos>>, LongUnaryOperator {

    private static final boolean PAPER_STRUCTURE_LOCATE_EVENT = supportsStructureLocateEvent(
            NativeChunkGenerator.class.getClassLoader());
    private static final Field BIOME_SOURCE;
    private static final List<Heightmap.Types> FINAL_HEIGHTMAP_ORDER = List.of(
            Heightmap.Types.OCEAN_FLOOR,
            Heightmap.Types.WORLD_SURFACE,
            Heightmap.Types.MOTION_BLOCKING,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES);
    private final ChunkGenerator delegate;
    private final NativeBukkitGeneratorContext<C, D, P, O, R> context;
    private final NativeBiomeSourceImpl customBiomeSource;
    private final NativeBiomeSourcePolicy<Holder<Biome>> biomePolicy;
    private final ServerLevel runtimeLevel;
    private final NativeDragonGateways dragonGateways = new NativeDragonGateways(this::isInRegionOfThread);
    private final int runtimeMinY;
    private final int runtimeHeight;
    private final int runtimeSeaLevel;
    private final ConcurrentHashMap<SpawnTableKey, WeightedList<MobSpawnSettings.SpawnerData>> mergedSpawnTables = new ConcurrentHashMap<>();
    private final NativeImportedFeatureStage<D> importedFeatures;
    private final NativeLandFeatureStage<D> landFeatures;
    private final NativeLandStage<D> landStructures;
    private final NativeTerrainColumns terrainColumns;
    private final NativeTerrainPipeline<R> terrainPipeline;
    private final NativeStructureStateLifecycle structureStateLifecycle;
    private final NativeBukkitStructureStage<C, D, P, O> nativeStructures;
    private final NativeBukkitStructureStage<C, D, P, O> replacedStructures;
    private volatile ChunkGenerator verifiedActiveGenerator;

    public NativeChunkGenerator(Configuration<C, D, P, O, R> configuration) {
        this(configuration, createBiomeRuntime(configuration.context()));
    }

    private NativeChunkGenerator(Configuration<C, D, P, O, R> configuration, BiomeRuntime biomes) {
        super(((CraftWorld) configuration.world()).getHandle(), edit(configuration.delegate(), biomes.source()), configuration.world().getGenerator());
        this.delegate = configuration.delegate();
        this.context = configuration.context();
        this.customBiomeSource = biomes.source();
        this.biomePolicy = biomes.policy();
        this.importedFeatures = new NativeImportedFeatureStage<>(context.importedFeatures());
        ServerLevel level = ((CraftWorld) configuration.world()).getHandle();
        NativeLandPolicy<D> land = context.land();
        this.landFeatures = new NativeLandFeatureStage<>(land);
        this.landStructures = new NativeLandStage<>(level, land, context::generateStructures);
        this.runtimeLevel = level;
        this.structureStateLifecycle = new NativeStructureStateLifecycle(new NativeStructureStateLifecycle.Configuration(
                level, this, context.bootstrap()));
        this.terrainColumns = new NativeTerrainColumns(context.columns());
        this.runtimeMinY = level.getMinY();
        this.runtimeHeight = level.getHeight();
        this.runtimeSeaLevel = runtimeMinY + context.fluidHeight();
        this.nativeStructures = new NativeBukkitStructureStage<>(new NativeBukkitStructureStage.Configuration<>(
                this, customBiomeSource, runtimeMinY, context.structures(), context.structureCache(), context.structureActivationKey(), landStructures));
        this.replacedStructures = new NativeBukkitStructureStage<>(new NativeBukkitStructureStage.Configuration<>(
                this, customBiomeSource, runtimeMinY, context.replacedStructures(), context.structureCache(), context.structureActivationKey(), landStructures));
        this.terrainPipeline = new NativeTerrainPipeline<>(new NativeTerrainPipeline.Configuration<>(
                delegate, context, biomePolicy, runtimeMinY));
        context.onRetirement(this::evictRuntimeCaches);
        landStructures.structures().install(land);
        installNativeStructureVolumeIndex(level);
    }

    private void evictRuntimeCaches(int runtimeId) {
        terrainColumns.evictRuntime(runtimeId);
        importedFeatures.evictRuntime(runtimeId);
        landFeatures.evictRuntime(runtimeId);
        landStructures.structures().evictRuntime(runtimeId);
        mergedSpawnTables.keySet().removeIf(key -> key.runtimeId() == runtimeId);
        nativeStructures.evictRuntime(runtimeId);
        replacedStructures.evictRuntime(runtimeId);
    }

    private void installNativeStructureVolumeIndex(ServerLevel level) {
        WeakReference<ServerLevel> levelReference = new WeakReference<>(level);
        WeakReference<ChunkGenerator> generatorReference = new WeakReference<>(this);
        WeakReference<BiomeSource> biomeSourceReference = new WeakReference<>(customBiomeSource);
        WeakReference<NativeLandStructures<D>> landReference = new WeakReference<>(landStructures.structures());
        context.installVolumes( new NativeStructureVolumeSource<>(
                new NativeStructureVolumeSource.Context(
                level.registryAccess(),
                level.getServer().getStructureTemplateManager(),
                level.dimension(),
                LevelHeightAccessor.create(runtimeMinY, runtimeHeight),
                generatorReference::get,
                biomeSourceReference::get,
                () -> {
                    ServerLevel active = levelReference.get();
                    return active == null || !active.structureManager().shouldGenerateStructures()
                            ? null : active.getChunkSource().getGeneratorState();
                },
                landReference::get),
                context.volumes())::volumesAt);
    }

    @Override
    public @Nullable Pair<BlockPos, Holder<Structure>> findNearestMapStructure(ServerLevel level, HolderSet<Structure> holders, BlockPos pos, int radius, boolean findUnexplored) {
        if (!level.structureManager().shouldGenerateStructures() || !context.generateStructures()) {
            return null;
        }
        if (level != runtimeLevel || !ownsGeneration(level)) {
            return null;
        }
        if (PAPER_STRUCTURE_LOCATE_EVENT) {
            StructureLocateRequest request = PaperStructureLocateEvent.call(level,
                    new StructureLocateRequest(holders, pos, radius, findUnexplored, false, null));
            if (request.handled()) {
                return request.result();
            }
            holders = request.structures();
            pos = request.origin();
            radius = request.radius();
            findUnexplored = request.findUnexplored();
        }
        try (R route = context.openRoute(
                     SectionPos.blockToSectionCoord(pos.getX()),
                     SectionPos.blockToSectionCoord(pos.getZ()),
                     "bukkit_nms_structure_locate");
             NativeGenerationScope runtimeScope = openHistoryRuntimeScope(route);
             NativeGenerationLease lease = context.acquireLease("bukkit_nms_structure_locate");
             NativeGenerationScope ignored = context.openContext(lease)) {
            HolderSet<Structure> reachable = nativeStructures.filterReachableStructures(level, holders);
            NativeStructureVanillaLocator.Candidate nativeCandidate =
                    landStructures.locate(holders, reachable, pos, radius, findUnexplored);
            return nativeStructures.findNearestStructure(
                    level, holders, pos, Math.max(0, radius),
                    findUnexplored, context.current(), nativeCandidate);
        }
    }







    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return MapCodec.unit(null);
    }

    @Override
    public ChunkGenerator getDelegate() {
        if (delegate instanceof CustomChunkGenerator chunkGenerator)
            return chunkGenerator.getDelegate();
        return delegate;
    }

    @Override
    public int getMinY() {
        return runtimeMinY;
    }

    @Override
    public int getSeaLevel() {
        return landFeatures.seaLevel(runtimeSeaLevel);
    }

    @Override
    public CompletableFuture<ChunkAccess> createStructures(HolderGetter.Provider registryAccess, ChunkGeneratorStructureState structureState, StructureManager structureManager, ChunkAccess access, StructureTemplateManager templateManager, ResourceKey<Level> levelKey) {
        CompletableFuture<ChunkAccess> done = CompletableFuture.completedFuture(access);
        if (!structureManager.shouldGenerateStructures() || !context.generateStructures()) {
            return done;
        }
        if (!ownsGeneration(runtimeLevel)
                || runtimeLevel.getChunkSource().getGeneratorState() != structureState) {
            return done;
        }
        ChunkPos chunkPos = access.getPos();
        try (NativeGenerationScope stage = context.acquireStage("bukkit_nms_create_structures");
             R route = context.openRoute(
                     chunkPos.x(), chunkPos.z(), "bukkit_nms_create_structures");
             NativeGenerationScope runtimeScope = openHistoryRuntimeScope(route);
             NativeGenerationLease lease = context.acquireLease("bukkit_nms_create_structures");
             NativeGenerationScope ignored = context.openContext(lease)) {
            if (!allowsRoutedDiscreteGeneration(access, ChunkStatus.STRUCTURE_STARTS)) {
                return done;
            }
            landStructures.publish(access, structureManager);
            Map<Structure, StructureStart> previousStarts = new HashMap<>(access.getAllStarts());
            awaitInline(super.createStructures(registryAccess, structureState, structureManager, access, templateManager, levelKey));
            Map<Structure, P> configuredStarts = NativeStructureStartInjector.inject(
                    new NativeStructureStartInjector.InjectionContext<>(
                            context.injection(),
                            runtimeLevel.registryAccess(),
                            structureState,
                            structureManager,
                            access,
                            templateManager,
                            levelKey,
                            this,
                            customBiomeSource,
                            landStructures::owns
                    ));
            nativeStructures.adjustGeneratedStructures(
                    runtimeLevel.registryAccess(), access, previousStarts, configuredStarts, templateManager);
            if (route != null) {
                access.persistentDataContainer.set(context.structureActivationKey(),
                        PersistentDataType.LONG, context.activationId(route));
                access.markUnsaved();
            }
        }
        return done;
    }

    private static void awaitInline(CompletableFuture<ChunkAccess> future) {
        try {
            future.join();
        } catch (CompletionException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw failure;
        }
    }



    @Override
    public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> holderlookup, RandomState randomstate, long i, WorldConfiguration conf) {
        return delegate.createState(holderlookup, randomstate, i, conf);
    }

    public NativeStructureStateLifecycle structureStateLifecycle() {
        return structureStateLifecycle;
    }

    @Override
    public void createReferences(WorldGenLevel generatoraccessseed, StructureManager structuremanager, ChunkAccess ichunkaccess) {
        if (!structuremanager.shouldGenerateStructures() || !context.generateStructures()) {
            return;
        }
        if (!ownsGeneration(runtimeLevel)) {
            return;
        }
        ChunkPos chunkPos = ichunkaccess.getPos();
        try (NativeGenerationScope stage = context.acquireStage("bukkit_nms_create_references");
             R route = context.openRoute(
                     chunkPos.x(), chunkPos.z(), "bukkit_nms_create_references");
             NativeGenerationScope runtimeScope = openHistoryRuntimeScope(route);
             NativeGenerationLease lease = context.acquireLease("bukkit_nms_create_references");
             NativeGenerationScope ignored = context.openContext(lease)) {
            NativeStructureReferenceRepair.createReferences(
                    context.structures().structurePolicy(context.current()), generatoraccessseed, structuremanager, ichunkaccess, landStructures::owns);
        }
    }

    @Override
    public CompletableFuture<ChunkAccess> createNoiseBiomes(RandomState randomstate, Blender blender, ProtoChunk protoChunk, PalettedContainerFactory containerFactory) {
        return terrainPipeline.createNoiseBiomes(protoChunk, containerFactory);
    }

    @Override
    public CompletableFuture<ChunkAccess> createBiomes(NoiseBiomeResolver noiseBiomeResolver, RandomState randomState, ChunkAccess protoChunk) {
        return CompletableFuture.supplyAsync(() -> {
            QuickBiomeUpscale.fill(protoChunk, noiseBiomeResolver, BiomeManager.obfuscateSeed(randomState.seed()), biomePolicy);
            return protoChunk;
        }, Runnable::run);
    }

    @Override
    public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess ichunkaccess, Blender blender, RandomState randomstate, StructureManager structuremanager, WorldGenRegion carverBiomeRegion, Set<Holder<Biome>> possibleBiomes) {
        return terrainPipeline.buildTerrain(ichunkaccess, blender, randomstate, structuremanager, carverBiomeRegion, possibleBiomes);
    }





    @Override
    public WeightedList<MobSpawnSettings.SpawnerData> getMobsAt(Level level, StructureManager structuremanager, MobCategory enumcreaturetype, BlockPos blockposition) {
        Holder<Biome> holder = level.getBiome(blockposition);
        return context.admittedSpawns(
                () -> getAdmittedMobsAt(holder, structuremanager, enumcreaturetype, blockposition),
                WeightedList.of(List.of()));
    }

    private WeightedList<MobSpawnSettings.SpawnerData> getAdmittedMobsAt(
            Holder<Biome> holder, StructureManager structuremanager, MobCategory enumcreaturetype, BlockPos blockposition) {
        NativeSpawnSelection selection = context.spawnSelection( blockposition.getX(), blockposition.getY(), blockposition.getZ(),
                holder.unwrapKey().map(key -> key.identifier().toString()).orElse(""));
        if (selection.mode() == NativeSpawnSelection.Mode.LOADING) {
            return WeightedList.of(List.of());
        }
        try (NativeGenerationScope route = context.openCoordinateScope(
                     blockposition.getX(), blockposition.getZ(), "bukkit_nms_mob_spawns")) {
            return getMobsAtWithActiveRuntime(holder, structuremanager, enumcreaturetype, blockposition, selection);
        }
    }

    private WeightedList<MobSpawnSettings.SpawnerData> getMobsAtWithActiveRuntime(
            Holder<Biome> holder,
            StructureManager structuremanager,
            MobCategory enumcreaturetype,
            BlockPos blockposition,
            NativeSpawnSelection selection
    ) {
        Holder<Biome> vanillaSpawnBiome = switch (selection.mode()) {
            case RETAINED -> customBiomeSource.getRetainedVanillaSpawnBiome(selection.derivativeKey());
            case CURRENT -> customBiomeSource.getVanillaSpawnBiome(holder);
            case NONE, LOADING -> null;
        };
        if (vanillaSpawnBiome == null) {
            return delegate.getMobsAt(runtimeLevel, structuremanager, enumcreaturetype, blockposition);
        }

        WeightedList<MobSpawnSettings.SpawnerData> vanillaSpawns = biomeSpawns(vanillaSpawnBiome, enumcreaturetype);
        WeightedList<MobSpawnSettings.SpawnerData> resolvedSpawns = delegate.getMobsAt(
                runtimeLevel, structuremanager, enumcreaturetype, blockposition);
        WeightedList<MobSpawnSettings.SpawnerData> environmentSpawns = runtimeLevel.environmentAttributes()
                .getValue(EnvironmentAttributes.NATURAL_MOB_SPAWNS, blockposition).getMobsToSpawn(enumcreaturetype);
        if (resolvedSpawns != environmentSpawns) {
            return resolvedSpawns;
        }

        WeightedList<MobSpawnSettings.SpawnerData> explicitSpawns = biomeSpawns(holder, enumcreaturetype);
        if (explicitSpawns.isEmpty()) {
            return vanillaSpawns;
        }
        if (vanillaSpawns.isEmpty()) {
            return explicitSpawns;
        }

        int spawnRuntimeId = context.runtimeId();
        SpawnTableKey key = new SpawnTableKey(spawnRuntimeId, holder.value(), vanillaSpawnBiome.value(), enumcreaturetype);
        return mergedSpawnTables.computeIfAbsent(key, ignored -> mergeSpawnTables(vanillaSpawns, explicitSpawns));
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel generatoraccessseed, ChunkAccess ichunkaccess, StructureManager structuremanager) {
        applyBiomeDecoration(generatoraccessseed, ichunkaccess, structuremanager, true);
    }

    private static WeightedList<MobSpawnSettings.SpawnerData> biomeSpawns(Holder<Biome> biome, MobCategory category) {
        return biome.value().getAttributes().applyModifier(EnvironmentAttributes.NATURAL_MOB_SPAWNS,
                EnvironmentAttributes.NATURAL_MOB_SPAWNS.defaultValue()).getMobsToSpawn(category);
    }

    @Override
    public void addDebugScreenInfo(BiConsumer<String, String> addFact, RandomState randomstate, BlockPos blockposition, SamplerContext samplerContext) {
        delegate.addDebugScreenInfo(addFact, randomstate, blockposition, samplerContext);
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel generatoraccessseed, ChunkAccess ichunkaccess, StructureManager structuremanager, boolean vanilla) {
        ChunkPos chunkPos = ichunkaccess.getPos();
        try (NativeGenerationScope stage = context.acquireStage("bukkit_nms_biome_decoration");
             R route = context.openRoute(
                     chunkPos.x(), chunkPos.z(), "bukkit_nms_biome_decoration");
             NativeGenerationScope runtimeScope = openHistoryRuntimeScope(route);
             NativeGenerationLease lease = context.acquireLease("bukkit_nms_biome_decoration");
            NativeGenerationScope ignored = context.openContext(lease)) {
            if (!ichunkaccess.getPersistedStatus().isOrAfter(ChunkStatus.FEATURES)) {
                nativeStructures.placeVanillaStructures(generatoraccessseed, ichunkaccess, structuremanager);
            }
            if (allowsRoutedDiscreteGeneration(ichunkaccess, ChunkStatus.FEATURES)
                    && NativeGenerationWriteGuard.allowsDecoration(context::allowsChunkWrite, generatoraccessseed, chunkPos)) {
                // Bind-time equivalent for Bukkit: the table is built on the first decorated chunk, which is where a
                // feature-order cycle is reported once and degraded to features-off.
                importedFeatures.prepare(generatoraccessseed);
                landFeatures.prepare(generatoraccessseed);
                addVanillaDecorations(generatoraccessseed, ichunkaccess, structuremanager);
                // Vanilla's placed-feature pass, on THIS thread. The delegate is still called with
                // addVanillaDecorations=false below, so the vanilla half never runs twice. Inert when
                // the biomes of the dimension declare no feature that importedFeatures lets through.
                importedFeatures.run(generatoraccessseed, ichunkaccess, this);
                landFeatures.run(generatoraccessseed, ichunkaccess);
                decorateDelegate(delegate, generatoraccessseed, ichunkaccess, structuremanager);
                writeStandIns(generatoraccessseed, ichunkaccess);
            }
            NativeTerrainPipeline.claimGeneratedSemantics(route, ichunkaccess, context.minimumY());
        }
    }

    /** Places the structures of a chunk whose terrain was rewritten. The caller holds the runtime scope and the context. */
    void placeReplacedStructures(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        replacedStructures.placeVanillaStructures(level, chunk, structureManager);
    }

    /** Tells the game what the structures in the chunk stand in for. The caller holds the runtime scope and the context. */
    void writeStandIns(WorldGenLevel level, ChunkAccess chunk) {
        NativeStandIns.write(level, chunk, context.structures(), context.current());
    }

    /** Places the features of the chunks near rewritten terrain. The caller holds the runtime scope and the context. */
    NativeFeatureReplay.Stage replacedFeatures() {
        return new NativeFeatureReplay.Stage() {
            @Override
            public boolean places(ServerLevel level, int chunkX, int chunkZ) {
                importedFeatures.prepare(level);
                landFeatures.prepare(level);
                return importedFeatures.isActive() || landFeatures.reaches(chunkX, chunkZ);
            }

            @Override
            public void place(WorldGenLevel level, ChunkAccess center, NativeBlockChangeSet.Bounds replaced) {
                importedFeatures.run(level, center, NativeChunkGenerator.this, replaced);
                landFeatures.run(level, center, replaced);
            }
        };
    }

    /** The biomes of a rewritten chunk. The caller holds the runtime scope and the context. */
    NativeBiomeCells replacedBiomes(ChunkPos position) {
        return terrainPipeline.biomeCells(runtimeLevel, position);
    }

    static NativeChunkGenerator<?, ?, ?, ?, ?> of(ServerLevel level) {
        NativeChunkGenerator<?, ?, ?, ?, ?> generator = NativeGeneratorChain.find(
                level.getChunkSource().getGenerator(), NativeChunkGenerator.class);
        if (generator == null) {
            throw new IllegalStateException("No Iris generator runs " + level.dimension().identifier());
        }
        return generator;
    }

    static void decorateDelegate(ChunkGenerator delegate, WorldGenLevel level, ChunkAccess chunk, StructureManager manager) {
        try {
            delegate.applyBiomeDecoration(level, chunk, manager, false);
        } catch (Throwable error) {
            ChunkPos chunkPos = chunk.getPos();
            NativePlacementFailures.skip(error, "delegate decoration", delegate.getClass().getSimpleName(),
                    chunkPos.getMinBlockX(), chunkPos.getMinBlockZ());
        }
    }

    /**
     * Iris custom biomes carry no features in their datapack JSON by design; with a feature table they
     * inherit the generation settings of the vanilla biome their Iris biome derives from. This is the gate
     * {@code BiomeFilter} consults, so it has to agree with the feature pass. Without a feature
     * table this is exactly the inherited behaviour.
     */
    @Override
    public BiomeGenerationSettings getBiomeGenerationSettings(Holder<Biome> holder) {
        BiomeGenerationSettings land = landFeatures.generationSettings(holder);
        if (land != null) {
            return land;
        }
        BiomeGenerationSettings imported = importedFeatures.generationSettings(holder);
        return imported == null ? super.getBiomeGenerationSettings(holder) : imported;
    }















    @Override
    public void addVanillaDecorations(WorldGenLevel level, ChunkAccess chunkAccess, StructureManager structureManager) {
        ChunkPos chunkPos = chunkAccess.getPos();
        try (NativeGenerationScope historyScope = context.openCoordinateScope(
                     chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), "bukkit_nms_heightmaps");
             NativeGenerationLease lease = context.acquireLease("bukkit_nms_heightmaps");
             NativeGenerationScope ignored = context.openContext(lease)) {
            primeDecorationHeightmaps(chunkAccess);
        }
    }

    void primeDecorationHeightmaps(ChunkAccess chunk) {
        terrainPipeline.primeHeightmaps(chunk);
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        int minHeight = context.minimumY();
        IntBinaryOperator terrainTop = (x, z) -> context.terrainHeight(baseX + x, baseZ + z, false) + minHeight + 1;
        int[][] heights = SectionHeightmaps.scan(chunk, FINAL_HEIGHTMAP_ORDER);
        SectionHeightmaps.write(chunk, Heightmap.Types.OCEAN_FLOOR, heights[0], null);
        SectionHeightmaps.write(chunk, Heightmap.Types.WORLD_SURFACE, heights[1], null);
        SectionHeightmaps.write(chunk, Heightmap.Types.MOTION_BLOCKING, heights[2], terrainTop);
        SectionHeightmaps.write(chunk, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, heights[3], terrainTop);
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion region) {
        ChunkPos center = region.getCenter();
        try (NativeGenerationScope stage = context.acquireStage("bukkit_nms_spawn_original_mobs");
             R route = context.openRoute(
                     center.x(), center.z(), "bukkit_nms_spawn_original_mobs");
             NativeGenerationScope runtimeScope = openHistoryRuntimeScope(route);
             NativeGenerationLease lease = context.acquireLease("bukkit_nms_spawn_original_mobs");
             NativeGenerationScope ignored = context.openContext(lease)) {
            if (!allowsRoutedDiscreteGeneration(region.getChunk(center.x(), center.z()), ChunkStatus.SPAWN)) {
                return;
            }
            NativeDragonCrystals.generate(region, dragonCrystals());
            Holder<Biome> visibleBiome;
            if (!context.stacked()) {
                visibleBiome = region.getBiome(center.getWorldPosition().atY(region.getMaxY()));
            } else {
                visibleBiome = customBiomeSource.getVisibleSurfaceBiome(
                        center.getMinBlockX() + 8,
                        center.getMinBlockZ() + 8);
                if (visibleBiome == null) {
                    visibleBiome = region.getBiome(center.getWorldPosition().atY(region.getMaxY()));
                }
            }
            Holder<Biome> vanillaBiome = customBiomeSource.getVanillaSpawnBiome(visibleBiome);
            WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(RandomSupport.generateUniqueSeed()));
            random.setDecorationSeed(region.getSeed(), center.getMinBlockX(), center.getMinBlockZ());
            InitialMobSpawner.spawn(
                    region, vanillaBiome == null ? visibleBiome : vanillaBiome, center, random);
        }
    }

    @Override
    public boolean test(long packedChunk) {
        return context.active()
                && context.allowsChunkWrite(ChunkPos.getX(packedChunk), ChunkPos.getZ(packedChunk));
    }

    private List<NativeDragonCrystal> dragonCrystals() {
        return runtimeLevel.dimensionType().hasEnderDragonFight() ? context.dragonCrystals() : List.of();
    }

    /** The places where the dragon fight counts crystals, or null where the game keeps its own. */
    @Override
    public List<EndSpikeFeature.EndSpike> get() {
        List<NativeDragonCrystal> crystals = dragonCrystals();
        return crystals.isEmpty() ? null : NativeDragonCrystals.spikes(crystals);
    }

    /** Whether this tick of the respawn of the dragon is done, or left to the game. */
    @Override
    public Boolean apply(List<EndCrystal> summoners, Integer time) {
        List<NativeDragonCrystal> crystals = dragonCrystals();
        return !crystals.isEmpty() && NativeDragonCrystals.summon(runtimeLevel, summoners, time, crystals,
                crystal -> crystal.setPermanentlyInvulnerable(true));
    }

    private List<NativeDragonGateway> dragonGateways() {
        return context.active() && runtimeLevel.dimensionType().hasEnderDragonFight() ? context.dragonGateways() : List.of();
    }

    private boolean isInRegionOfThread(int chunkX, int chunkZ) {
        return FoliaScheduler.isOwnedByCurrentRegion(runtimeLevel.getWorld(), chunkX, chunkZ);
    }

    /** Whether the death of the dragon opens gateways of the generator and none of the game. */
    @Override
    public boolean getAsBoolean() {
        return !dragonGateways().isEmpty();
    }

    /** The places where a gateway has to open in this tick, asked as long as a dragon died before. */
    @Override
    public List<BlockPos> call() {
        return dragonGateways.missing(runtimeLevel, this::dragonGateways);
    }

    /** Where a player comes out who goes back through the gateway at this place, or the same place where the game searches. */
    @Override
    public long applyAsLong(long gateway) {
        BlockPos own = NativeDragonGateways.returnPosition(dragonGateways(), BlockPos.of(gateway));
        return own == null ? gateway : own.asLong();
    }

    private boolean ownsGeneration(ServerLevel level) {
        ChunkGenerator active = level.getChunkSource().getGenerator();
        if (active == this || active == verifiedActiveGenerator) {
            return true;
        }
        if (!NativeGeneratorChain.contains(active, this)) {
            return false;
        }
        verifiedActiveGenerator = active;
        return true;
    }

    private boolean allowsRoutedDiscreteGeneration(ChunkAccess chunk, ChunkStatus stage) {
        if (chunk.getPersistedStatus().isOrAfter(stage)) {
            return false;
        }
        ChunkPos chunkPos = chunk.getPos();
        return NativeGenerationWriteGuard.allowsPendingStage(context::allowsChunkWrite, chunk, stage)
                || context.allowsNewChunk(chunkPos.x(), chunkPos.z());
    }

    private static WeightedList<MobSpawnSettings.SpawnerData> mergeSpawnTables(
            WeightedList<MobSpawnSettings.SpawnerData> vanillaSpawns,
            WeightedList<MobSpawnSettings.SpawnerData> explicitSpawns) {
        List<Weighted<MobSpawnSettings.SpawnerData>> entries = new ArrayList<>(
                vanillaSpawns.unwrap().size() + explicitSpawns.unwrap().size());
        Set<EntityType<?>> explicitTypes = new HashSet<>();
        for (Weighted<MobSpawnSettings.SpawnerData> entry : explicitSpawns.unwrap()) {
            explicitTypes.add(entry.value().type());
        }
        for (Weighted<MobSpawnSettings.SpawnerData> entry : vanillaSpawns.unwrap()) {
            if (!explicitTypes.contains(entry.value().type())) {
                entries.add(entry);
            }
        }
        entries.addAll(explicitSpawns.unwrap());
        return WeightedList.of(entries);
    }

    @Override
    public int getSpawnHeight(LevelHeightAccessor levelheightaccessor) {
        return delegate.getSpawnHeight(levelheightaccessor);
    }

    @Override
    public int getGenDepth() {
        return runtimeHeight;
    }

    @Override
    public int getFirstFreeHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor height, RandomState random) {
        return terrainColumns.baseHeight(x, z, type, height);
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor height, RandomState random) {
        return terrainColumns.baseColumn(x, z, height);
    }







    static boolean supportsStructureLocateEvent(ClassLoader loader) {
        try {
            Class.forName("io.papermc.paper.event.world.StructuresLocateEvent", false, loader);
            return true;
        } catch (ClassNotFoundException ignored) {
            return false;
        }
    }

    private static NativeGenerationScope openHistoryRuntimeScope(
            NativeGenerationRoute route
    ) {
        return route == null ? null : route.openRuntimeScope();
    }



    @Override
    public Optional<Identifier> getTypeNameForDataFixer() {
        return delegate.getTypeNameForDataFixer();
    }

    @Override
    public void validate() {
        delegate.validate();
    }

    static {
        List<Field> biomeSources = new ArrayList<>(1);
        for (Field field : ChunkGenerator.class.getDeclaredFields()) {
            if (!field.getType().equals(BiomeSource.class))
                continue;
            biomeSources.add(field);
        }
        if (biomeSources.size() != 1)
            throw new IllegalStateException("Expected exactly one BiomeSource field in ChunkGenerator, found "
                    + biomeSources.size() + " " + biomeSources.stream().map(Field::getName).toList());
        Field biomeSource = biomeSources.getFirst();


        biomeSource.setAccessible(true);
        BIOME_SOURCE = biomeSource;
    }

    private static ChunkGenerator edit(ChunkGenerator generator, BiomeSource source) {
        try {
            BIOME_SOURCE.set(generator, source);
            if (generator instanceof CustomChunkGenerator custom)
                BIOME_SOURCE.set(custom.getDelegate(), source);

            return generator;
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }

    private record SpawnTableKey(int runtimeId, Biome biome, Biome vanillaBiome, MobCategory category) {
    }

    private static BiomeRuntime createBiomeRuntime(NativeBukkitGeneratorContext<?, ?, ?, ?, ?> context) {
        NativeBiomeSourcePolicy<Holder<Biome>> policy = context.biomes(new NativeBiomeRegistryImpl());
        return new BiomeRuntime(new NativeBiomeSourceImpl(policy), policy);
    }

    public record Configuration<C, D, P extends StructureStartPlan, O extends StructureOwnershipRecordView<O>, R extends NativeGenerationRoute>(
            ChunkGenerator delegate, World world, NativeBukkitGeneratorContext<C, D, P, O, R> context) {
    }


    private record BiomeRuntime(NativeBiomeSourceImpl source, NativeBiomeSourcePolicy<Holder<Biome>> policy) {
    }
    private record StructureLocateRequest(
            HolderSet<Structure> structures, BlockPos origin, int radius, boolean findUnexplored,
            boolean handled, Pair<BlockPos, Holder<Structure>> result) {
    }

    private static final class PaperStructureLocateEvent {
        private static StructureLocateRequest call(ServerLevel level, StructureLocateRequest request) {
            if (request.structures().size() == 0) {
                return request;
            }
            StructuresLocateEvent event = new StructuresLocateEvent(
                    level.getWorld(), CraftLocation.toBukkit(request.origin(), level),
                    request.structures().stream().map(CraftStructure::minecraftHolderToBukkit).toList(),
                    request.radius(), request.findUnexplored());
            if (!event.callEvent()) {
                return new StructureLocateRequest(
                        request.structures(), request.origin(), request.radius(), request.findUnexplored(), true, null);
            }
            StructuresLocateEvent.Result result = event.getResult();
            if (result != null) {
                BlockPos resultPosition = BlockPos.containing(result.pos().x(), result.pos().y(), result.pos().z());
                return new StructureLocateRequest(
                        request.structures(), request.origin(), request.radius(), request.findUnexplored(), true,
                        Pair.of(resultPosition, CraftStructure.bukkitToMinecraftHolder(result.structure())));
            }
            HolderSet<Structure> targets = HolderSet.direct(
                    CraftStructure::bukkitToMinecraftHolder, event.getStructures());
            return new StructureLocateRequest(
                    targets, CraftLocation.toBlockPos(event.getOrigin()), event.getRadius(),
                    event.shouldFindUnexplored(), false, null);
        }
    }

}
