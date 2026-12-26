package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pools.JigsawJunction;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.structures.IglooPieces;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntPredicate;
import java.util.function.Supplier;

/**
 * The structures of other dimensions in their land. A start is made at the heights of its own dimension, so it is the one
 * of a normal world with the same seed, and then moves with the ground. All answers depend on seed and position alone.
 * Thread-safe.
 */
public final class NativeLandStructures<D> {
    private static final int WIDTH = 16;
    private static final int CELL = 4;
    /** How many chunks a structure reaches beyond the one it starts in, as in the game. */
    private static final int REACH = 8;
    private static final int BEARD = 12;
    private static final int REMEMBERED = 1 << 14;
    private static final int NO_LAND = -1;

    private final NativeLandPolicy<D> policy;
    private final NativeLandStarts game;
    private final Map<Integer, List<Place>> runtimes = new ConcurrentHashMap<>();

    public NativeLandStructures(NativeLandPolicy<D> policy, NativeLandStarts game) {
        this.policy = Objects.requireNonNull(policy);
        this.game = Objects.requireNonNull(game);
    }

    /**
     * Lets the ground follow the structures. Comes before the first chunk.
     *
     * @param runtime what makes the ground
     */
    public void install(NativeLandPolicy<?> runtime) {
        runtime.beards(this::beard);
    }

    /** Every land of the world, none in a world without. */
    public List<Place> places() {
        if (policy.dimension() == null) {
            return List.of();
        }
        int runtime = policy.runtimeId();
        List<Place> known = runtimes.get(runtime);
        return known != null ? known : runtimes.computeIfAbsent(runtime, id -> policy.lands().stream().map(Place::new).toList());
    }

    public void evictRuntime(int runtimeId) {
        runtimes.remove(runtimeId);
    }

    /** New starts of a chunk at their place in the world. */
    public List<StructureStart> starts(ChunkPos chunk) {
        List<StructureStart> moved = new ArrayList<>();
        for (Place place : places()) {
            if (place.known(chunk).structures.isEmpty()) {
                continue;
            }
            for (StructureStart start : place.make(chunk)) {
                move(start, place.land.id());
                moved.add(new StructureStart(start.getStructure(), chunk, 0, new PiecesContainer(List.copyOf(start.getPieces()))));
            }
        }
        return moved;
    }

    /** The land that a start in the world belongs to, or null. */
    public Place place(StructureStart start) {
        for (Place place : places()) {
            if (place.known(start.getChunkPos()).structures.contains(start.getStructure())) {
                return place;
            }
        }
        return null;
    }

    /** Whether ground that is no land's is in a chunk or up to two beside it. Without any, Iris' own structures do not start there. */
    public boolean hasOwnGround(ChunkPos chunk) {
        return hasOwner(chunk, 2, owner -> owner == NO_LAND);
    }

    private boolean hasOwner(ChunkPos chunk, int beside, IntPredicate wanted) {
        for (int x = -beside; x <= beside; x++) {
            for (int z = -beside; z <= beside; z++) {
                if (wanted.test(policy.single(chunk.getMiddleBlockX() + x * WIDTH, chunk.getMiddleBlockZ() + z * WIDTH))) {
                    return true;
                }
            }
        }
        return false;
    }

    private void move(StructureStart start, int land) {
        List<StructurePiece> pieces = start.getPieces();
        if (isUnderground(start.getStructure().step())) {
            BlockPos middle = around(pieces).getCenter();
            move(pieces, blocks(land, middle, middle.getY()));
            return;
        }
        for (List<StructurePiece> group : groups(pieces)) {
            StructurePiece lowest = group.getFirst();
            for (StructurePiece piece : group) {
                lowest = piece.getBoundingBox().minY() < lowest.getBoundingBox().minY() ? piece : lowest;
            }
            int ground = lowest.getBoundingBox().minY() + (lowest instanceof PoolElementStructurePiece pool ? pool.getGroundLevelDelta() : 0);
            move(group, blocks(land, stand(land, group), ground));
        }
    }

    private void move(List<StructurePiece> pieces, int blocks) {
        for (StructurePiece piece : pieces) {
            // An igloo is built at Y 90 and finds the ground from there.
            if (blocks != 0 && !(piece instanceof IglooPieces.IglooPiece)) {
                game.move(piece, blocks);
            }
        }
    }

    private int blocks(int land, BlockPos column, int landY) {
        return policy.structureY(land, column.getX(), landY, column.getZ()) - landY;
    }

    private static BoundingBox around(List<StructurePiece> pieces) {
        return BoundingBox.encapsulatingBoxes(pieces.stream().map(StructurePiece::getBoundingBox).toList()).orElseThrow();
    }

    /** The column that a building moves with: the one of its own on the land that is next to its middle, which can lie in a yard. */
    private BlockPos stand(int land, List<StructurePiece> group) {
        BlockPos middle = around(group).getCenter();
        BlockPos stand = null;
        for (StructurePiece piece : group) {
            BoundingBox box = piece.getBoundingBox();
            BlockPos next = new BlockPos(Math.clamp(middle.getX(), box.minX(), box.maxX()), middle.getY(), Math.clamp(middle.getZ(), box.minZ(), box.maxZ()));
            if (policy.owner(next.getX(), next.getZ()) == land && (stand == null || next.distSqr(middle) < stand.distSqr(middle))) {
                stand = next;
            }
        }
        return stand == null ? middle : stand;
    }

    private static boolean isUnderground(GenerationStep.Decoration step) {
        return step == GenerationStep.Decoration.UNDERGROUND_STRUCTURES || step == GenerationStep.Decoration.UNDERGROUND_DECORATION
                || step == GenerationStep.Decoration.STRONGHOLDS;
    }

    /** What has to move as one: buildings that touch, and everything that is not put together from pools. */
    private static List<List<StructurePiece>> groups(List<StructurePiece> pieces) {
        List<List<StructurePiece>> groups = new ArrayList<>();
        for (StructurePiece piece : pieces) {
            List<StructurePiece> joined = new ArrayList<>(List.of(piece));
            if (!isLoose(piece)) {
                groups.removeIf(group -> group.stream().anyMatch(other -> belongTogether(piece, other)) && joined.addAll(group));
            }
            groups.add(joined);
        }
        return groups;
    }

    /** Streets and the like, which follow the ground by themselves. */
    private static boolean isLoose(StructurePiece piece) {
        return piece instanceof PoolElementStructurePiece pool
                && pool.getElement().getProjection() == StructureTemplatePool.Projection.TERRAIN_MATCHING;
    }

    private static boolean belongTogether(StructurePiece piece, StructurePiece other) {
        if (isLoose(other)) {
            return false;
        }
        return !(piece instanceof PoolElementStructurePiece) && !(other instanceof PoolElementStructurePiece)
                || piece.getBoundingBox().inflatedBy(1).intersects(other.getBoundingBox());
    }

    private NativeLandPolicy.Beard beard(int land, int chunkX, int chunkZ) {
        List<NativeLandPolicy.Piece> pieces = new ArrayList<>();
        List<NativeLandPolicy.Junction> junctions = new ArrayList<>();
        Place place = places().get(land);
        int minX = chunkX * WIDTH;
        int minZ = chunkZ * WIDTH;
        for (int x = chunkX - REACH; x <= chunkX + REACH; x++) {
            for (int z = chunkZ - REACH; z <= chunkZ + REACH; z++) {
                for (Part part : place.known(x, z).parts) {
                    part.shape(minX, minZ, pieces, junctions);
                }
            }
        }
        return pieces.isEmpty() && junctions.isEmpty() ? null : new NativeLandPolicy.Beard(pieces, junctions);
    }

    /** One land as its own dimension has it. */
    public final class Place {
        private final NativeLandPolicy.Land land;
        private final ChunkGenerator generator;
        private final ChunkGeneratorStructureState state;
        private final Map<Long, Known> chunks = new ConcurrentHashMap<>();

        private Place(NativeLandPolicy.Land land) {
            this.land = land;
            generator = generator(true);
            // Strongholds look for their places all over the dimension, as if there were nothing else.
            state = game.places(generator(false));
            state.ensureStructuresGenerated();
        }

        private ChunkGenerator generator(boolean walled) {
            Registry<Biome> biomes = game.registryAccess().lookupOrThrow(Registries.BIOME);
            return new NativeLandGenerator(policy, land.id(), new NativeLandBiomeSource(policy, land.id(), biomes, walled),
                    biome -> biome.value().getGenerationSettings());
        }

        /** The first Y above the land's sea in the world. */
        public int seaLevel() {
            return land.seaLevel() + land.offset();
        }

        /** Where structures of the land can start. Beyond its border they do not. */
        public ChunkGeneratorStructureState state() {
            return state;
        }

        /** Whether a structure of the land starts in a chunk. Searches ask this for hundreds of chunks, and a whole start is slow to make. */
        public boolean starts(ChunkPos chunk, Structure structure) {
            return isPlaced(chunk, structure) && game.canStart(generator, state, land, chunk, structure)
                    && known(chunk).structures.contains(structure);
        }

        private boolean isPlaced(ChunkPos chunk, Structure structure) {
            for (Holder<StructureSet> set : state.possibleStructureSets()) {
                if (set.value().structures().stream().anyMatch(entry -> entry.structure().value() == structure)
                        && set.value().placement().isStructureChunk(state, chunk.getMinBlockX() / WIDTH, chunk.getMinBlockZ() / WIDTH)) {
                    return true;
                }
            }
            return false;
        }

        /** Whether the land is in a chunk or right beside it, because the block that decides can lie a little outside. */
        public boolean reaches(ChunkPos chunk) {
            return hasOwner(chunk, 1, owner -> owner == land.id());
        }

        /** Whether a structure of the land reaches into a bend or out of the land. The ground there has to be fitted to it. */
        public boolean isBent(StructureStart start) {
            return known(start.getChunkPos()).bent.computeIfAbsent(start.getStructure(),
                    structure -> start.getPieces().stream().anyMatch(piece -> isBent(piece.getBoundingBox())));
        }

        private boolean isBent(BoundingBox box) {
            for (int x = box.minX(); x < box.maxX() + CELL; x += CELL) {
                for (int z = box.minZ(); z < box.maxZ() + CELL; z += CELL) {
                    if (policy.isBent(land.id(), Math.min(x, box.maxX()), Math.min(z, box.maxZ()))) {
                        return true;
                    }
                }
            }
            return false;
        }

        private List<StructureStart> make(ChunkPos chunk) {
            return game.starts(generator, state, land, chunk).stream().filter(game::fits).toList();
        }

        private Known known(ChunkPos chunk) {
            return known(chunk.getMinBlockX() / WIDTH, chunk.getMinBlockZ() / WIDTH);
        }

        private Known known(int chunkX, int chunkZ) {
            long key = (long) chunkX << 32 | chunkZ & 0xFFFFFFFFL;
            Known known = chunks.get(key);
            if (known == null) {
                if (chunks.size() > REMEMBERED) {
                    chunks.clear();
                }
                known = chunks.computeIfAbsent(key, missing -> new Known());
            }
            known.read(() -> make(new ChunkPos(chunkX, chunkZ)));
            return known;
        }
    }

    /** What starts in a chunk, in land Y. */
    private static final class Known {
        private final Map<Structure, Boolean> bent = new ConcurrentHashMap<>();
        private List<Structure> structures;
        private List<Part> parts;

        private synchronized void read(Supplier<List<StructureStart>> starts) {
            if (parts != null) {
                return;
            }
            List<StructureStart> made = starts.get();
            structures = made.stream().map(StructureStart::getStructure).toList();
            parts = made.stream().filter(start -> start.getStructure().terrainAdaptation() != TerrainAdjustment.NONE)
                    .flatMap(start -> start.getPieces().stream().map(piece -> Part.of(piece, start.getStructure().terrainAdaptation()))).toList();
        }
    }

    /**
     * What one piece does to the ground.
     *
     * @param piece null for a piece that only has junctions
     */
    private record Part(BoundingBox box, NativeLandPolicy.Piece piece, List<NativeLandPolicy.Junction> junctions) {
        private static Part of(StructurePiece piece, TerrainAdjustment adjustment) {
            BoundingBox box = piece.getBoundingBox();
            if (!(piece instanceof PoolElementStructurePiece pool)) {
                return new Part(box, describe(box, adjustment, 0), List.of());
            }
            boolean rigid = pool.getElement().getProjection() == StructureTemplatePool.Projection.RIGID;
            return new Part(box, rigid ? describe(box, adjustment, pool.getGroundLevelDelta()) : null, pool.getJunctions().stream()
                    .map(junction -> new NativeLandPolicy.Junction(junction.getSourceX(), junction.getSourceGroundY(), junction.getSourceZ())).toList());
        }

        private static NativeLandPolicy.Piece describe(BoundingBox box, TerrainAdjustment adjustment, int groundDelta) {
            return new NativeLandPolicy.Piece(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ(),
                    adjustment.getSerializedName(), groundDelta);
        }

        /** The same choice as the game's own for the chunk at a corner. */
        private void shape(int minX, int minZ, List<NativeLandPolicy.Piece> pieces, List<NativeLandPolicy.Junction> shaped) {
            int far = WIDTH - 1 + BEARD;
            if (!box.intersects(minX - BEARD, minZ - BEARD, minX + far, minZ + far)) {
                return;
            }
            if (piece != null) {
                pieces.add(piece);
            }
            for (NativeLandPolicy.Junction junction : junctions) {
                if (junction.x() > minX - BEARD && junction.z() > minZ - BEARD && junction.x() < minX + far && junction.z() < minZ + far) {
                    shaped.add(junction);
                }
            }
        }
    }
}
