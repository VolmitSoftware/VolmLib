/*
 * Iris is a World Generator for Minecraft Servers
 * Copyright (c) 2026 Arcane Arts (Volmit Software)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeStandIns;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativePrivateChunk;
import com.google.common.collect.ImmutableList;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.shorts.ShortList;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkDependencies;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pools.FeaturePoolElement;
import net.minecraft.world.level.levelgen.structure.structures.RuinedPortalPiece;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.ticks.LevelTickAccess;
import net.minecraft.world.ticks.ProtoChunkTicks;
import net.minecraft.world.ticks.SavedTick;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A new chunk for the place of a finished one. The server thread opens and commits it, one other thread may fill it. */
public final class NativeRegenerationRegion extends WorldGenRegion {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ChunkDependencies NO_DEPENDENCIES = new ChunkDependencies(ImmutableList.of());
    private static final ChunkStep STEP = new ChunkStep(ChunkStatus.FEATURES, NO_DEPENDENCIES, NO_DEPENDENCIES, 1, null);
    private static final int FEATURE_REACH = 8;

    private final ServerLevel level;
    private final NativePrivateChunk chunk;
    private final Long2ObjectOpenHashMap<NativePrivateChunk> chunks;
    private final Long2ObjectOpenHashMap<ChunkAccess> starts;
    private final List<NativeRegenerationRegion> spills;
    private final StructureManager structures;

    private NativeRegenerationRegion(ServerLevel level, NativePrivateChunk chunk, Long2ObjectOpenHashMap<NativePrivateChunk> chunks,
                                     Long2ObjectOpenHashMap<ChunkAccess> starts) {
        super(level, StaticCache2D.create(chunk.getPos().x(), chunk.getPos().z(), 0, (x, z) -> null), STEP, chunk);
        this.level = level;
        this.chunk = chunk;
        this.chunks = chunks;
        this.starts = starts;
        this.spills = new ArrayList<>();
        this.structures = level.structureManager().forWorldGenRegion(this);
        chunks.put(key(chunk.getPos()), chunk);
    }

    /** The chunks in which the structures of a chunk start. */
    static Set<ChunkPos> origins(ChunkAccess finished) {
        Set<ChunkPos> origins = new HashSet<>();
        for (LongSet positions : NativeStandIns.placedReferences(finished).values()) {
            for (long origin : positions) {
                origins.add(new ChunkPos(ChunkPos.getX(origin), ChunkPos.getZ(origin)));
            }
        }
        return origins;
    }

    /** @param origins the chunks in which the structures of the finished one start */
    static NativeRegenerationRegion open(ServerLevel level, LevelChunk finished, List<ChunkAccess> origins) {
        NativePrivateChunk chunk = new NativePrivateChunk(level, finished.getPos(), null);
        chunk.setAllReferences(NativeStandIns.placedReferences(finished));
        NativeRegenerationRegion region = new NativeRegenerationRegion(
                level, chunk, new Long2ObjectOpenHashMap<>(), new Long2ObjectOpenHashMap<>());
        region.copyNeighbours();
        region.copyStarts(finished, origins);
        region.findSpills();
        return region;
    }

    public NativePrivateChunk chunk() {
        return chunk;
    }

    public StructureManager structures() {
        return structures;
    }

    /** Neighbours that place something in this chunk. Their structure stage has to run after the one of this region. */
    public List<NativeRegenerationRegion> spills() {
        return spills;
    }

    private void copyNeighbours() {
        ChunkPos pos = chunk.getPos();
        for (int chunkX = pos.x() - 1; chunkX <= pos.x() + 1; chunkX++) {
            for (int chunkZ = pos.z() - 1; chunkZ <= pos.z() + 1; chunkZ++) {
                ChunkAccess near = isCenter(chunkX, chunkZ) ? null : generated(chunkX, chunkZ);
                if (near != null) {
                    chunks.put(ChunkPos.pack(chunkX, chunkZ), NativePrivateChunk.copyOf(level, near));
                }
            }
        }
    }

    /** Gives null for a chunk without its features. Those beside a finished chunk are in memory, and this never waits. */
    private ChunkAccess generated(int chunkX, int chunkZ) {
        LightChunk near = level.getChunkSource().getChunkForLighting(chunkX, chunkZ);
        return near instanceof ImposterProtoChunk finished ? finished.getWrapped() : (ChunkAccess) near;
    }

    /** The references alone do not say what stands here. */
    private void copyStarts(LevelChunk finished, List<ChunkAccess> origins) {
        NativeStructureReplay replay = new NativeStructureReplay(
                StructurePieceSerializationContext.fromLevel(level), chunk.getPos(), this::loadedState);
        for (ChunkAccess origin : origins) {
            ProtoChunk copy = new ProtoChunk(
                    origin.getPos(), UpgradeData.EMPTY, level, level.palettedContainerFactory(), null);
            copy.setAllStarts(unplaced(origin, replay));
            starts.put(key(origin.getPos()), copy);
        }
        chunk.setAllStarts(unplaced(finished, replay));
        starts.put(key(chunk.getPos()), chunk);
    }

    private void findSpills() {
        Map<ChunkPos, Map<Structure, LongSet>> references = new HashMap<>();
        chunk.getAllReferences().forEach((structure, origins) -> {
            for (long origin : origins) {
                StructureStart start = starts.get(origin).getStartForStructure(structure);
                if (start == null) {
                    continue;
                }
                for (StructurePiece piece : start.getPieces()) {
                    ChunkPos placedBy = placedBy(piece, chunk.getPos());
                    if (placedBy != null) {
                        references.computeIfAbsent(placedBy, ignored -> new HashMap<>())
                                .computeIfAbsent(structure, ignored -> new LongOpenHashSet()).add(origin);
                    }
                }
            }
        });
        references.forEach((pos, spilling) -> {
            NativePrivateChunk source = chunks.get(key(pos));
            if (source != null) {
                source.setAllReferences(spilling);
                spills.add(new NativeRegenerationRegion(level, source, chunks, starts));
            }
        });
        // The references come in no fixed order, and two spills may overlap.
        spills.sort(Comparator.comparingInt((NativeRegenerationRegion spill) -> spill.chunk.getPos().x())
                .thenComparingInt(spill -> spill.chunk.getPos().z()));
    }

    /** Gives the neighbour that places this piece whole where it reaches into the chunk, or null for every other piece. */
    static ChunkPos placedBy(StructurePiece piece, ChunkPos chunk) {
        boolean portal = piece instanceof RuinedPortalPiece;
        if (!portal && !(piece instanceof PoolElementStructurePiece pooled && pooled.getElement() instanceof FeaturePoolElement)) {
            return null;
        }
        int reach = portal ? 0 : FEATURE_REACH;
        BoundingBox box = piece.getBoundingBox();
        ChunkPos placedBy = new ChunkPos(box.getCenter().getX() >> 4, box.getCenter().getZ() >> 4);
        return placedBy.getChessboardDistance(chunk) == 1 && box.intersects(
                chunk.getMinBlockX() - reach, chunk.getMinBlockZ() - reach,
                chunk.getMaxBlockX() + reach, chunk.getMaxBlockZ() + reach) ? placedBy : null;
    }

    private static Map<Structure, StructureStart> unplaced(ChunkAccess source, NativeStructureReplay replay) {
        Map<Structure, StructureStart> unplaced = new HashMap<>();
        NativeStandIns.placedStarts(source).forEach((structure, start) -> unplaced.put(structure, replay.unplaced(start)));
        return unplaced;
    }

    private BlockState loadedState(BlockPos position) {
        LevelChunk loaded = level.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4);
        return loaded == null ? null : loaded.getBlockState(position);
    }

    void commitBlockEntities(LevelChunk finished) {
        for (BlockPos position : chunk.getBlockEntitiesPos()) {
            BlockEntity entity = getBlockEntity(position);
            if (entity != null) {
                finished.addAndRegisterBlockEntity(entity);
            }
        }
    }

    void commitUpdates(LevelChunk finished) {
        schedule(chunk.pendingBlockTicks(), level.getBlockTicks());
        schedule(chunk.pendingFluidTicks(), level.getFluidTicks());
        ShortList[] marks = chunk.getPostProcessing();
        System.arraycopy(marks, 0, finished.getPostProcessing(), 0, marks.length);
        // A chunk that does not tick yet does this itself once it starts to.
        if (finished.getFullStatus().isOrAfter(FullChunkStatus.BLOCK_TICKING)) {
            finished.postProcessGeneration(level);
        }
    }

    void commitEntities() {
        List<CompoundTag> entities = chunk.getEntities();
        if (entities.isEmpty()) {
            return;
        }
        try (ProblemReporter.ScopedCollector problems = new ProblemReporter.ScopedCollector(chunk.problemPath(), LOGGER)) {
            level.addWorldGenChunkEntities(EntityType.loadEntitiesRecursive(
                    TagValueInput.create(problems, level.registryAccess(), entities), level, EntitySpawnReason.LOAD));
        }
    }

    private <T> void schedule(ProtoChunkTicks<T> source, LevelTickAccess<T> target) {
        for (SavedTick<T> tick : source.scheduledTicks()) {
            target.schedule(tick.unpack(level.getGameTime(), level.nextSubTickCount()));
        }
    }

    @Override
    public ChunkAccess getChunk(int chunkX, int chunkZ, ChunkStatus status, boolean create) {
        ChunkAccess known = (status == ChunkStatus.STRUCTURE_STARTS ? starts : chunks).get(ChunkPos.pack(chunkX, chunkZ));
        return known != null || !create ? known : super.getChunk(chunkX, chunkZ, status, true);
    }

    @Override
    public boolean hasChunk(int chunkX, int chunkZ) {
        return chunks.containsKey(ChunkPos.pack(chunkX, chunkZ));
    }

    @Override
    public boolean ensureCanWrite(BlockPos position) {
        return hasChunk(position.getX() >> 4, position.getZ() >> 4);
    }

    private static long key(ChunkPos pos) {
        return ChunkPos.pack(pos.x(), pos.z());
    }

    private boolean isCenter(int chunkX, int chunkZ) {
        return chunkX == chunk.getPos().x() && chunkZ == chunk.getPos().z();
    }
}
