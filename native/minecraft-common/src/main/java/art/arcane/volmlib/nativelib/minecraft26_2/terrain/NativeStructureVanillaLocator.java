package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import com.mojang.datafixers.util.Pair;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

public final class NativeStructureVanillaLocator {
    private static final int MAX_CANDIDATE_CHECKS = 4_096;
    private static final int MAX_STRUCTURE_CHECKS = 512;
    private static final int MAX_CHUNK_LOADS = 64;
    private NativeStructureVanillaLocator() {
    }

    /** The one of two candidates that is nearer, where each may be null. */
    public static Candidate nearer(BlockPos origin, Candidate first, Candidate second) {
        if (first == null || second == null) {
            return first == null ? second : first;
        }
        return horizontalDistance(origin, second.result().getFirst()) < horizontalDistance(origin, first.result().getFirst()) ? second : first;
    }

    private static long horizontalDistance(BlockPos origin, BlockPos at) {
        long x = (long) at.getX() - origin.getX();
        long z = (long) at.getZ() - origin.getZ();
        return x * x + z * z;
    }

    public static Candidate predict(Search search, HolderSet<Structure> holders,
                             BlockPos origin, int radius, boolean findUnexplored) {
        ServerLevel level = search.level();
        if (SharedConstants.DEBUG_DISABLE_FEATURES
                || !level.getServer().getWorldGenSettings().options().generateStructures()) {
            return null;
        }
        ChunkGeneratorStructureState state = search.state();
        Map<StructurePlacement, Set<Holder<Structure>>> byPlacement = new LinkedHashMap<>();
        for (Holder<Structure> holder : holders) {
            for (StructurePlacement placement : state.getPlacementsForStructure(holder)) {
                byPlacement.computeIfAbsent(placement, ignored -> new LinkedHashSet<>()).add(holder);
            }
        }
        if (byPlacement.isEmpty()) {
            return null;
        }

        SearchBudget budget = new SearchBudget();
        Candidate best = null;
        double bestDistance = Double.MAX_VALUE;
        List<Map.Entry<RandomSpreadStructurePlacement, Set<Holder<Structure>>>> randomPlacements =
                new ArrayList<>(byPlacement.size());
        for (Map.Entry<StructurePlacement, Set<Holder<Structure>>> entry : byPlacement.entrySet()) {
            StructurePlacement placement = entry.getKey();
            if (placement instanceof ConcentricRingsStructurePlacement concentric) {
                Candidate candidate = predictConcentric(
                        entry.getValue(), search, origin, findUnexplored,
                        state, concentric, budget);
                if (candidate != null) {
                    double distance = origin.distSqr(candidate.result().getFirst());
                    if (distance < bestDistance) {
                        best = candidate;
                        bestDistance = distance;
                    }
                }
                if (budget.exhausted) {
                    return best;
                }
            } else if (placement instanceof RandomSpreadStructurePlacement randomSpread) {
                randomPlacements.add(Map.entry(randomSpread, entry.getValue()));
            }
        }

        if (randomPlacements.isEmpty()) {
            return best;
        }
        int searchRadius = Math.max(0, radius);
        for (int ring = 0; ring <= searchRadius; ring++) {
            boolean foundInRing = false;
            for (Map.Entry<RandomSpreadStructurePlacement, Set<Holder<Structure>>> entry
                    : randomPlacements) {
                Candidate candidate = predictRandomSpread(
                        entry.getValue(), search,
                        origin, ring, findUnexplored,
                        state.getLevelSeed(), entry.getKey(), budget);
                if (candidate == null) {
                    if (budget.exhausted) {
                        return best;
                    }
                    continue;
                }
                foundInRing = true;
                double distance = origin.distSqr(candidate.result().getFirst());
                if (distance < bestDistance) {
                    best = candidate;
                    bestDistance = distance;
                }
            }
            if (foundInRing) {
                return best;
            }
        }
        return best;
    }

    private static Candidate predictConcentric(Set<Holder<Structure>> holders,
                                                Search search,
                                                BlockPos origin,
                                                boolean findUnexplored,
                                                ChunkGeneratorStructureState state,
                                                ConcentricRingsStructurePlacement placement, SearchBudget budget) {
        List<ChunkPos> positions = state.getRingPositionsFor(placement);
        if (positions == null) {
            throw new IllegalStateException(
                    "Tried to locate structures for an unavailable concentric placement");
        }
        Candidate best = null;
        double bestDistance = Double.MAX_VALUE;
        for (ChunkPos position : positions) {
            if (!budget.claimCandidate()) {
                return best;
            }
            BlockPos locatePosition = new BlockPos(
                    SectionPos.sectionToBlockCoord(position.x(), 8),
                    32,
                    SectionPos.sectionToBlockCoord(position.z(), 8));
            double distance = locatePosition.distSqr(origin);
            if (best != null && distance >= bestDistance || !search.canBeNearer(origin, placement, position)) {
                continue;
            }
            Candidate candidate = predictAt(
                    holders, search, findUnexplored, placement, position, budget);
            if (candidate != null) {
                best = candidate;
                bestDistance = distance;
            }
            if (budget.exhausted) {
                return best;
            }
        }
        return best;
    }

    private static Candidate predictRandomSpread(Set<Holder<Structure>> holders,
                                                  Search search,
                                                  BlockPos origin,
                                                  int ring, boolean findUnexplored,
                                                  long seed,
                                                  RandomSpreadStructurePlacement placement, SearchBudget budget) {
        List<ChunkPos> positions = ring(origin, ring, seed, placement);
        boolean isWorthIt = positions.stream().anyMatch(position -> search.canBeNearer(origin, placement, position));
        for (ChunkPos position : positions) {
            if (!budget.claimCandidate()) {
                return null;
            }
            if (!isWorthIt) {
                continue;
            }
            Candidate candidate = predictAt(
                    holders, search,
                    findUnexplored, placement, position, budget);
            if (candidate != null || budget.exhausted) {
                return candidate;
            }
        }
        return null;
    }

    private static List<ChunkPos> ring(BlockPos origin, int ring, long seed, RandomSpreadStructurePlacement placement) {
        int centerChunkX = SectionPos.blockToSectionCoord(origin.getX());
        int centerChunkZ = SectionPos.blockToSectionCoord(origin.getZ());
        int spacing = placement.spacing();
        List<ChunkPos> positions = new ArrayList<>(Math.max(1, 8 * ring));
        for (int offsetX = -ring; offsetX <= ring; offsetX++) {
            boolean edgeX = offsetX == -ring || offsetX == ring;
            for (int offsetZ = -ring; offsetZ <= ring; offsetZ++) {
                boolean edgeZ = offsetZ == -ring || offsetZ == ring;
                if (!edgeX && !edgeZ) {
                    continue;
                }
                positions.add(placement.getPotentialStructureChunk(
                        seed, centerChunkX + spacing * offsetX, centerChunkZ + spacing * offsetZ));
            }
        }
        return positions;
    }

    private static Candidate predictAt(Set<Holder<Structure>> holders,
                                       Search search,
                                       boolean findUnexplored,
                                       StructurePlacement placement,
                                       ChunkPos candidatePosition, SearchBudget budget) {
        if (search.reaches() != null && !search.reaches().test(candidatePosition)) {
            return null;
        }
        for (Holder<Structure> holder : holders) {
            if (!budget.claimStructureCheck()) {
                return null;
            }
            Structure structure = holder.value();
            StructureCheckResult result = search.check(candidatePosition, structure, placement, findUnexplored);
            if (result == StructureCheckResult.START_NOT_PRESENT) {
                continue;
            }
            if (!findUnexplored && result == StructureCheckResult.START_PRESENT) {
                return new Candidate(
                        Pair.of(placement.getLocatePos(candidatePosition), holder), null);
            }
            if (!budget.claimChunkLoad()) {
                return null;
            }
            ChunkAccess chunk = search.level().getChunk(
                    candidatePosition.x(), candidatePosition.z(), ChunkStatus.STRUCTURE_STARTS);
            StructureStart start = NativeWorldgenVersion.startForStructure(
                    search.level().structureManager(), structure, chunk);
            if (start == null || !start.isValid()
                    || findUnexplored && !start.canBeReferenced()) {
                continue;
            }
            return new Candidate(
                    Pair.of(placement.getLocatePos(start.getChunkPos()), holder),
                    findUnexplored ? start : null);
        }
        return null;
    }

    /**
     * @param state     where the structures can stand
     * @param reaches   which chunks are worth a look, or null for all
     * @param starts    whether one starts in a chunk, or null to ask what the world has saved and its own generator
     * @param elsewhere what another search has found, or null. This one leaves out what is farther away
     */
    public record Search(ServerLevel level, ChunkGeneratorStructureState state, Predicate<ChunkPos> reaches, BiPredicate<ChunkPos, Structure> starts, Candidate elsewhere) {
        private boolean canBeNearer(BlockPos origin, StructurePlacement placement, ChunkPos chunk) {
            return elsewhere == null || horizontalDistance(origin, placement.getLocatePos(chunk)) <= horizontalDistance(origin, elsewhere.result().getFirst());
        }

        private StructureCheckResult check(ChunkPos chunk, Structure structure, StructurePlacement placement, boolean findUnexplored) {
            if (starts == null) {
                return level.structureManager().checkStructurePresence(chunk, structure, placement, findUnexplored);
            }
            // Only the chunk itself knows whether a plugin cancelled the start.
            return starts.test(chunk, structure) ? StructureCheckResult.CHUNK_LOAD_NEEDED : StructureCheckResult.START_NOT_PRESENT;
        }
    }

    private static final class SearchBudget {
        private int candidateChecks;
        private int structureChecks;
        private int chunkLoads;
        private boolean exhausted;

        private boolean claimCandidate() {
            if (candidateChecks >= MAX_CANDIDATE_CHECKS) {
                exhausted = true;
                return false;
            }
            candidateChecks++;
            return true;
        }

        private boolean claimStructureCheck() {
            if (structureChecks >= MAX_STRUCTURE_CHECKS) {
                exhausted = true;
                return false;
            }
            structureChecks++;
            return true;
        }

        private boolean claimChunkLoad() {
            if (chunkLoads >= MAX_CHUNK_LOADS) {
                exhausted = true;
                return false;
            }
            chunkLoads++;
            return true;
        }
    }

    public static final class Candidate {
        private final Pair<BlockPos, Holder<Structure>> result;
        private final StructureStart referenceStart;
        private final AtomicBoolean committed;

        private Candidate(Pair<BlockPos, Holder<Structure>> result,
                          StructureStart referenceStart) {
            this.result = result;
            this.referenceStart = referenceStart;
            this.committed = new AtomicBoolean();
        }

        public Pair<BlockPos, Holder<Structure>> result() {
            return result;
        }

        public boolean reference(StructureManager structureManager) {
            if (referenceStart == null || !committed.compareAndSet(false, true)) {
                return false;
            }
            if (!referenceStart.canBeReferenced()) {
                return false;
            }
            structureManager.addReference(referenceStart);
            return true;
        }
    }
}
