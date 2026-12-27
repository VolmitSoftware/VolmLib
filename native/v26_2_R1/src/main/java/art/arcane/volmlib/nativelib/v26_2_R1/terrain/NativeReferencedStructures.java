package art.arcane.volmlib.nativelib.v26_2_R1.terrain;

import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeStandIns;
import art.arcane.volmlib.nativelib.terrain.NativeTerrainAccess;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * What placing the structures of a chunk again needs from the live level: the starts it refers to, without the marks
 * that keep a piece from placing its chests and mobs twice, and copies of the chunks around it.
 */
record NativeReferencedStructures(ServerLevel level, ChunkPos position, Map<Structure, List<StructureStart>> starts,
                                  Long2ObjectMap<LevelChunkSection[]> neighbours) implements NativeTerrainAccess.ReferencedStructures {
    private static final Map<String, List<String>> PLACED_MARKS = Map.of(
            id(StructurePieceType.DESERT_PYRAMID_PIECE), List.of("hasPlacedChest0", "hasPlacedChest1", "hasPlacedChest2", "hasPlacedChest3"),
            id(StructurePieceType.JUNGLE_PYRAMID_PIECE), List.of("placedMainChest", "placedHiddenChest", "placedTrap1", "placedTrap2"),
            id(StructurePieceType.SWAMPLAND_HUT), List.of("Witch", "Cat"),
            id(StructurePieceType.STRONGHOLD_CHEST_CORRIDOR), List.of("Chest"),
            id(StructurePieceType.STRONGHOLD_PORTAL_ROOM), List.of("Mob"),
            id(StructurePieceType.NETHER_FORTRESS_MONSTER_THRONE), List.of("Mob"));
    // These turns store that a chest is still wanted, so the mark works the other way round.
    private static final Set<String> CHEST_TURNS = Set.of(
            id(StructurePieceType.NETHER_FORTRESS_CASTLE_SMALL_CORRIDOR_LEFT_TURN),
            id(StructurePieceType.NETHER_FORTRESS_CASTLE_SMALL_CORRIDOR_RIGHT_TURN));
    private static final String SPIDER_CORRIDOR = id(StructurePieceType.MINE_SHAFT_CORRIDOR);
    private static final int CORRIDOR_CHUNKS = 2;
    // A neighbour may place a piece that reaches in, and that piece looks one chunk further.
    private static final int NEIGHBOUR_CHUNKS = 2;

    static CompletableFuture<NativeTerrainAccess.ReferencedStructures> read(LevelChunk chunk) {
        Map<Structure, LongSet> references = NativeStandIns.placedReferences(chunk);
        ServerLevel level = (ServerLevel) chunk.getLevel();
        if (references.isEmpty()) {
            return CompletableFuture.completedFuture(
                    new NativeReferencedStructures(level, chunk.getPos(), Map.of(), new Long2ObjectOpenHashMap<>()));
        }
        Long2ObjectMap<LevelChunkSection[]> neighbours = neighbours(level, chunk.getPos());
        Reader reader = new Reader(level, positions(chunk, Blocks.CHEST), outsideSpawners(level, chunk.getPos()));
        List<Start> resident = new ArrayList<>();
        Long2ObjectMap<List<Structure>> stored = new Long2ObjectOpenHashMap<>();
        for (Map.Entry<Structure, LongSet> reference : references.entrySet()) {
            LongIterator origins = reference.getValue().iterator();
            while (origins.hasNext()) {
                long origin = origins.nextLong();
                ChunkAccess source = level.getChunkSource().getChunk(
                        ChunkPos.getX(origin), ChunkPos.getZ(origin), ChunkStatus.STRUCTURE_STARTS, false);
                if (source == null) {
                    stored.computeIfAbsent(origin, ignored -> new ArrayList<>()).add(reference.getKey());
                } else {
                    resident.add(reader.resident(reference.getKey(), source));
                }
            }
        }
        List<CompletableFuture<List<Start>>> reads = new ArrayList<>();
        reads.add(CompletableFuture.completedFuture(resident));
        for (Long2ObjectMap.Entry<List<Structure>> origin : stored.long2ObjectEntrySet()) {
            reads.add(reader.stored(ChunkPos.unpack(origin.getLongKey()), origin.getValue()));
        }
        return CompletableFuture.allOf(reads.toArray(CompletableFuture[]::new)).thenApply(ignored ->
                new NativeReferencedStructures(level, chunk.getPos(), collect(reads), neighbours));
    }

    private static Long2ObjectMap<LevelChunkSection[]> neighbours(ServerLevel level, ChunkPos center) {
        Long2ObjectMap<LevelChunkSection[]> neighbours = new Long2ObjectOpenHashMap<>();
        for (int offsetX = -NEIGHBOUR_CHUNKS; offsetX <= NEIGHBOUR_CHUNKS; offsetX++) {
            for (int offsetZ = -NEIGHBOUR_CHUNKS; offsetZ <= NEIGHBOUR_CHUNKS; offsetZ++) {
                int chunkX = center.x() + offsetX;
                int chunkZ = center.z() + offsetZ;
                ChunkAccess neighbour = offsetX == 0 && offsetZ == 0 ? null
                        : level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FEATURES, false);
                if (neighbour != null) {
                    LevelChunkSection[] sections = new LevelChunkSection[neighbour.getSectionsCount()];
                    for (int index = 0; index < sections.length; index++) {
                        sections[index] = neighbour.getSection(index).copy();
                    }
                    neighbours.put(ChunkPos.pack(chunkX, chunkZ), sections);
                }
            }
        }
        return neighbours;
    }

    private static Map<Structure, List<StructureStart>> collect(List<CompletableFuture<List<Start>>> reads) {
        Map<Structure, List<StructureStart>> starts = new IdentityHashMap<>();
        for (CompletableFuture<List<Start>> read : reads) {
            for (Start start : read.join()) {
                if (start.start() != null && start.start().isValid()) {
                    starts.computeIfAbsent(start.structure(), ignored -> new ArrayList<>()).add(start.start());
                }
            }
        }
        return starts;
    }

    static void clearMarks(CompoundTag start, List<BlockPos> chests, List<BlockPos> outsideSpawners) {
        ListTag pieces = start.getListOrEmpty("Children");
        for (int index = 0; index < pieces.size(); index++) {
            CompoundTag piece = pieces.getCompoundOrEmpty(index);
            String id = piece.getStringOr("id", "");
            for (String mark : PLACED_MARKS.getOrDefault(id, List.of())) {
                piece.putBoolean(mark, false);
            }
            if (CHEST_TURNS.contains(id) && holds(piece, chests)) {
                piece.putBoolean("Chest", true);
            }
            if (SPIDER_CORRIDOR.equals(id) && !holds(piece, outsideSpawners)) {
                piece.putBoolean("hps", false);
            }
        }
    }

    private static boolean holds(CompoundTag piece, List<BlockPos> positions) {
        BoundingBox box = piece.read("BB", BoundingBox.CODEC).orElse(null);
        return box != null && positions.stream().anyMatch(box::isInside);
    }

    private static List<BlockPos> outsideSpawners(ServerLevel level, ChunkPos center) {
        List<BlockPos> spawners = new ArrayList<>();
        for (int offsetX = -CORRIDOR_CHUNKS; offsetX <= CORRIDOR_CHUNKS; offsetX++) {
            for (int offsetZ = -CORRIDOR_CHUNKS; offsetZ <= CORRIDOR_CHUNKS; offsetZ++) {
                LevelChunk neighbour = offsetX == 0 && offsetZ == 0 ? null
                        : level.getChunkSource().getChunkNow(center.x() + offsetX, center.z() + offsetZ);
                if (neighbour != null) {
                    spawners.addAll(positions(neighbour, Blocks.SPAWNER));
                }
            }
        }
        return spawners;
    }

    private static List<BlockPos> positions(LevelChunk chunk, Block block) {
        List<BlockPos> positions = new ArrayList<>();
        for (BlockPos position : chunk.getBlockEntitiesPos()) {
            if (chunk.getBlockState(position).getBlock() == block) {
                positions.add(position);
            }
        }
        return positions;
    }

    private static String id(StructurePieceType type) {
        return String.valueOf(BuiltInRegistries.STRUCTURE_PIECE.getKey(type));
    }

    private record Start(Structure structure, StructureStart start) {
    }

    private record Reader(ServerLevel level, List<BlockPos> chests, List<BlockPos> outsideSpawners) {
        private Start resident(Structure structure, ChunkAccess source) {
            StructureStart start = source.getStartForStructure(structure);
            // Placing changes a piece, and the next chunk may be placing it as well. Jigsaw pieces stay as they are.
            if (start == null || !start.isValid() || start.getPieces().stream().allMatch(PoolElementStructurePiece.class::isInstance)) {
                return new Start(structure, start);
            }
            CompoundTag copy = start.createTag(StructurePieceSerializationContext.fromLevel(level), start.getChunkPos());
            clearMarks(copy, chests, outsideSpawners);
            return new Start(structure, load(structure, copy));
        }

        private CompletableFuture<List<Start>> stored(ChunkPos origin, List<Structure> structures) {
            ChunkMap storage = level.getChunkSource().chunkMap;
            return storage.read(origin).thenApplyAsync(stored -> stored
                    .map(chunk -> storage.upgradeChunkTag(chunk, -1).getCompoundOrEmpty("structures").getCompoundOrEmpty("starts"))
                    .map(starts -> parse(starts, structures))
                    .orElse(List.of()), Util.backgroundExecutor());
        }

        private List<Start> parse(CompoundTag starts, List<Structure> structures) {
            Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
            List<Start> parsed = new ArrayList<>(structures.size());
            for (Structure structure : structures) {
                CompoundTag start = starts.getCompoundOrEmpty(String.valueOf(registry.getKey(structure)));
                if (!start.isEmpty()) {
                    clearMarks(start, chests, outsideSpawners);
                    parsed.add(new Start(structure, load(structure, start)));
                }
            }
            return parsed;
        }

        private StructureStart load(Structure structure, CompoundTag start) {
            return StructureStart.loadStaticStart(StructurePieceSerializationContext.fromLevel(level), start, level.getSeed());
        }
    }
}
