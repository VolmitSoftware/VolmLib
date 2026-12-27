package art.arcane.volmlib.nativelib.v26_3_R1.terrain;

import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeStandIns;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeFeatureReplay;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativePrivateChunk;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeReplacedGround;
import art.arcane.volmlib.nativelib.terrain.NativeTerrainAccess;
import com.google.common.collect.ImmutableList;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.shorts.ShortList;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkDependencies;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.FeaturePoolElement;
import net.minecraft.world.level.levelgen.structure.structures.RuinedPortalPiece;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.ticks.SavedTick;
import org.bukkit.Chunk;
import org.bukkit.craftbukkit.CraftChunk;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Places structures and features on new terrain, between copies of its neighbours. Only the chunk itself is written back. */
final class NativeContentReplacement {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ChunkStatus TERRAIN = ChunkStatus.FEATURES.getParent();
    private static final ChunkStep STEP = new ChunkStep(ChunkStatus.FEATURES, new ChunkDependencies(ImmutableList.of()),
            new ChunkDependencies(ImmutableList.of(TERRAIN)), 1, null);
    private static final int FEATURE_REACH = 8;
    private static final int SECTION_CELLS = 16 * 16 * 16;

    private final ServerLevel level;
    private final ChunkPos target;
    private final Map<Structure, List<StructureStart>> starts;
    private final Long2ObjectMap<LevelChunkSection[]> neighbours;
    private final NativeFeatureReplay.Surroundings surroundings;
    private final Long2ObjectMap<NativePrivateChunk> copies = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectMap<ProtoChunk> origins = new Long2ObjectOpenHashMap<>();

    NativeContentReplacement(NativeReferencedStructures structures, NativeTerrainAccess.ReplacedSurroundings surroundings) {
        this.level = structures.level();
        this.target = structures.position();
        this.starts = structures.starts();
        this.neighbours = structures.neighbours();
        this.surroundings = new Surroundings(surroundings);
    }

    NativeTerrainAccess.PlacedContent place() {
        NativeChunkGenerator<?, ?, ?, ?, ?> generator = NativeChunkGenerator.of(level);
        if (!starts.isEmpty()) {
            runStage(generator, target, starts);
            spillingStarts().forEach((origin, spilling) -> runStage(generator, origin, spilling));
        }
        new NativeFeatureReplay(level, target, () -> readyForFeatures(generator), surroundings).run(generator.replacedFeatures());
        ProtoChunk standIns = origin(target.x(), target.z());
        generator.writeStandIns(level, standIns);
        return new Placed(level, surroundings.ground(target.x(), target.z()).biomes(surroundings, target.x(), target.z()), copies.get(target.pack()), standIns);
    }

    private NativePrivateChunk readyForFeatures(NativeChunkGenerator<?, ?, ?, ?, ?> generator) {
        NativePrivateChunk chunk = copy(target.x(), target.z());
        generator.primeDecorationHeightmaps(chunk);
        return chunk;
    }

    private void runStage(NativeChunkGenerator<?, ?, ?, ?, ?> generator, ChunkPos center,
                          Map<Structure, List<StructureStart>> placed) {
        ProtoChunk chunk = copy(center.x(), center.z());
        Map<Structure, LongSet> references = new IdentityHashMap<>();
        placed.forEach((structure, structureStarts) -> {
            LongSet chunks = new LongOpenHashSet(structureStarts.size());
            for (StructureStart start : structureStarts) {
                chunks.add(start.getChunkPos().pack());
                origin(start.getChunkPos().x(), start.getChunkPos().z()).setStartForStructure(structure, start);
            }
            references.put(structure, chunks);
        });
        chunk.setAllReferences(references);
        Heightmap.primeHeightmaps(chunk, ChunkStatus.FULL.heightmapsAfter());
        Region region = new Region(chunk);
        generator.placeReplacedStructures(region, chunk, level.structureManager().forWorldGenRegion(region));
    }

    /** Ruined portals and pool features are placed whole by the chunk they stand in, even where they reach this one. */
    private Map<ChunkPos, Map<Structure, List<StructureStart>>> spillingStarts() {
        Map<ChunkPos, Map<Structure, List<StructureStart>>> spilling = new LinkedHashMap<>();
        starts.forEach((structure, structureStarts) -> {
            for (StructureStart start : structureStarts) {
                for (StructurePiece piece : start.getPieces()) {
                    ChunkPos origin = spillOrigin(piece, target);
                    if (origin == null) {
                        continue;
                    }
                    List<StructureStart> found = spilling.computeIfAbsent(origin, ignored -> new IdentityHashMap<>())
                            .computeIfAbsent(structure, ignored -> new ArrayList<>());
                    if (!found.contains(start)) {
                        found.add(start);
                    }
                }
            }
        });
        return spilling;
    }

    static ChunkPos spillOrigin(StructurePiece piece, ChunkPos target) {
        boolean portal = piece instanceof RuinedPortalPiece;
        if (!portal && !(piece instanceof PoolElementStructurePiece pool && pool.getElement() instanceof FeaturePoolElement)) {
            return null;
        }
        BoundingBox box = piece.getBoundingBox();
        ChunkPos origin = ChunkPos.containing(box.getCenter());
        int reach = portal ? 0 : FEATURE_REACH;
        boolean touches = box.intersects(target.getMinBlockX() - reach, target.getMinBlockZ() - reach,
                target.getMaxBlockX() + reach, target.getMaxBlockZ() + reach);
        return touches && origin.getChessboardDistance(target) == 1 ? origin : null;
    }

    private NativePrivateChunk copy(int chunkX, int chunkZ) {
        long key = ChunkPos.pack(chunkX, chunkZ);
        NativePrivateChunk known = copies.get(key);
        if (known == null) {
            known = chunkX == target.x() && chunkZ == target.z()
                    ? NativePrivateChunk.copyOf(level, surroundings.ground(chunkX, chunkZ).terrain(surroundings, chunkX, chunkZ))
                    : new NativePrivateChunk(level, new ChunkPos(chunkX, chunkZ), neighbours.get(key));
            copies.put(key, known);
        }
        return known;
    }

    private ProtoChunk origin(int chunkX, int chunkZ) {
        return origins.computeIfAbsent(ChunkPos.pack(chunkX, chunkZ), ignored -> new ProtoChunk(new ChunkPos(chunkX, chunkZ),
                UpgradeData.EMPTY, level, level.palettedContainerFactory(), null));
    }

    /** @param result null where nothing stands on the terrain */
    private record Placed(ServerLevel level, ChunkAccess biomes, ProtoChunk result, ChunkAccess standIns) implements NativeTerrainAccess.PlacedContent {
        @Override
        public void writeTo(Chunk chunk) {
            LevelChunk target = (LevelChunk) ((CraftChunk) chunk).getHandle(ChunkStatus.FULL);
            NativeSectionBiomes.copy(biomes, target);
            NativeStandIns.copy(standIns, target);
            if (result != null) {
                writeBlocks(target);
                writeBlockEntities(target);
                scheduleTicks();
                finishShapes(target);
            }
            target.markUnsaved();
        }

        @Override
        public void addEntities() {
            List<CompoundTag> entities = result == null ? List.of() : result.getEntities();
            if (entities.isEmpty()) {
                return;
            }
            try (ProblemReporter.ScopedCollector problems = new ProblemReporter.ScopedCollector(result.problemPath(), LOG)) {
                level.addWorldGenChunkEntities(EntityType.loadEntitiesRecursive(
                        TagValueInput.create(problems, level.registryAccess(), entities), level, EntitySpawnReason.LOAD));
            }
        }

        private void writeBlocks(LevelChunk target) {
            try {
                BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
                ChunkPos chunk = target.getPos();
                for (int index = 0; index < target.getSectionsCount(); index++) {
                    LevelChunkSection from = result.getSection(index);
                    LevelChunkSection to = target.getSection(index);
                    if (from.hasOnlyAir() && to.hasOnlyAir()) {
                        continue;
                    }
                    int baseY = level.getMinY() + (index << 4);
                    for (int cell = 0; cell < SECTION_CELLS; cell++) {
                        int x = cell & 15;
                        int z = cell >> 4 & 15;
                        int y = cell >> 8;
                        BlockState state = from.getBlockState(x, y, z);
                        if (state != to.getBlockState(x, y, z)) {
                            position.set(chunk.getBlockX(x), baseY + y, chunk.getBlockZ(z));
                            target.setBlockState(position.immutable(), state, Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                        }
                    }
                }
            } finally {
                NativeStructurePoiUpdates.reconcileRewritten(target);
            }
        }

        private void writeBlockEntities(LevelChunk target) {
            for (BlockEntity blockEntity : List.copyOf(result.getBlockEntities().values())) {
                target.addAndRegisterBlockEntity(blockEntity);
            }
            for (Map.Entry<BlockPos, CompoundTag> pending : result.getBlockEntityNbts().entrySet()) {
                target.removeBlockEntity(pending.getKey());
                target.setBlockEntityNbt(pending.getValue());
                target.getBlockEntity(pending.getKey());
            }
        }

        private void scheduleTicks() {
            ChunkAccess.PackedTicks ticks = result.getTicksForSerialization(0L);
            for (SavedTick<Block> tick : ticks.blocks()) {
                level.getBlockTicks().schedule(tick.unpack(level.getGameTime(), level.nextSubTickCount()));
            }
            for (SavedTick<Fluid> tick : ticks.fluids()) {
                level.getFluidTicks().schedule(tick.unpack(level.getGameTime(), level.nextSubTickCount()));
            }
        }

        private void finishShapes(LevelChunk target) {
            ShortList[] marked = result.getPostProcessing();
            for (int index = 0; index < marked.length; index++) {
                if (marked[index] != null) {
                    target.addPackedPostProcess(marked[index], index);
                }
            }
            // Without all neighbours the marks stay in the chunk and the game applies them once it ticks.
            if (hasNeighbours(target.getPos())) {
                target.postProcessGeneration(level);
            }
        }

        private boolean hasNeighbours(ChunkPos center) {
            for (int offset = 0; offset < 9; offset++) {
                if (level.getChunkSource().getChunkNow(center.x() + offset % 3 - 1, center.z() + offset / 3 - 1) == null) {
                    return false;
                }
            }
            return true;
        }
    }

    private final class Region extends WorldGenRegion {
        private final ChunkPos center;

        private Region(ProtoChunk center) {
            super(NativeContentReplacement.this.level,
                    StaticCache2D.create(center.getPos().x(), center.getPos().z(), 0, (x, z) -> null), STEP, center);
            this.center = center.getPos();
        }

        @Override
        public ChunkAccess getChunk(int chunkX, int chunkZ) {
            return copy(chunkX, chunkZ);
        }

        @Override
        public ChunkAccess getChunk(int chunkX, int chunkZ, ChunkStatus status, boolean create) {
            if (status == ChunkStatus.STRUCTURE_STARTS) {
                return origin(chunkX, chunkZ);
            }
            return create || hasChunk(chunkX, chunkZ) ? copy(chunkX, chunkZ) : null;
        }

        @Override
        public ChunkAccess getChunkIfLoadedImmediately(int chunkX, int chunkZ) {
            return hasChunk(chunkX, chunkZ) ? copy(chunkX, chunkZ) : null;
        }

        @Override
        public boolean hasChunk(int chunkX, int chunkZ) {
            return center.getChessboardDistance(chunkX, chunkZ) <= STEP.blockStateWriteRadius();
        }
    }

    private record Surroundings(NativeTerrainAccess.ReplacedSurroundings around) implements NativeFeatureReplay.Surroundings {
        @Override
        public NativeReplacedGround ground(int chunkX, int chunkZ) {
            return (NativeBukkitGround) around.ground(chunkX, chunkZ);
        }

        @Override
        public void within(int chunkX, int chunkZ, Runnable work) {
            around.within(chunkX, chunkZ, work);
        }
    }
}
