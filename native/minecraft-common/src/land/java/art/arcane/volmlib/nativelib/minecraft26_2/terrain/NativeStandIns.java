package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import art.arcane.volmlib.nativelib.terrain.structure.StructureStagePolicy;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.NetherFortressPieces;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tells the game which of its structures one of the generator's own stands in for. Every chunk has a start of its own with the
 * boxes that reach into it. Spawning, advancements and plugins read it, and nothing is ever placed for it.
 */
public final class NativeStandIns {
    /** How often such a start counts as found. The game saves the count, and no map leads to a start that is found. */
    private static final int MARK = 0x49524953;

    private NativeStandIns() {
    }

    public static boolean isStandIn(StructureStart start) {
        return start != null && start.getReferences() == MARK;
    }

    /** The references of the chunk to structures the game placed. */
    public static Map<Structure, LongSet> placedReferences(ChunkAccess chunk) {
        return without(chunk, standIns(chunk));
    }

    /** The starts of the chunk that the game placed. Another thread may be finishing the chunk meanwhile. */
    public static Map<Structure, StructureStart> placedStarts(ChunkAccess chunk) {
        if (chunk.getAllStarts().isEmpty()) {
            return Map.of();
        }
        synchronized (lock(chunk)) {
            Map<Structure, StructureStart> placed = new HashMap<>(chunk.getAllStarts());
            placed.values().removeIf(NativeStandIns::isStandIn);
            return placed;
        }
    }

    /** Replaces the ones the chunk has. */
    public static <C> void write(LevelReader level, ChunkAccess chunk, StructureStagePolicy<C, ?, ?> policy, C context) {
        List<StructureStagePolicy.StandInPart> parts = policy.standInsAt(context, chunk.getPos().x(), chunk.getPos().z());
        remove(chunk);
        if (parts.isEmpty()) {
            return;
        }
        Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        for (StructureStagePolicy.StandInPart part : parts) {
            Identifier key = Identifier.tryParse(part.key());
            Structure structure = key == null ? null : registry.getOptional(key).orElse(null);
            StructureStart present = structure == null ? null : chunk.getAllStarts().get(structure);
            if (structure != null && (present == null || isStandIn(present))) {
                List<StructurePiece> pieces = present == null ? new ArrayList<>() : new ArrayList<>(present.getPieces());
                pieces.addAll(pieces(part));
                put(chunk, structure, new StructureStart(structure, chunk.getPos(), MARK, new PiecesContainer(pieces)));
            }
        }
    }

    /** Gives a chunk the ones another chunk of the same place has. */
    public static void copy(ChunkAccess from, ChunkAccess to) {
        remove(to);
        standIns(from).forEach((structure, start) -> put(to, structure, start));
    }

    private static void put(ChunkAccess chunk, Structure structure, StructureStart start) {
        synchronized (lock(chunk)) {
            chunk.setStartForStructure(structure, start);
        }
        chunk.addReferenceForStructure(structure, own(chunk));
    }

    private static void remove(ChunkAccess chunk) {
        Map<Structure, StructureStart> standIns = standIns(chunk);
        if (!standIns.isEmpty()) {
            chunk.setAllReferences(without(chunk, standIns));
            synchronized (lock(chunk)) {
                chunk.setAllStarts(placedStarts(chunk));
            }
        }
    }

    private static Map<Structure, StructureStart> standIns(ChunkAccess chunk) {
        Map<Structure, StructureStart> starts = chunk.getAllStarts();
        if (starts.isEmpty()) {
            return Map.of();
        }
        Map<Structure, StructureStart> found = new HashMap<>(starts);
        found.values().removeIf(start -> !isStandIn(start));
        return found;
    }

    private static Map<Structure, LongSet> without(ChunkAccess chunk, Map<Structure, StructureStart> standIns) {
        if (standIns.isEmpty()) {
            return chunk.getAllReferences();
        }
        Map<Structure, LongSet> kept = new HashMap<>(chunk.getAllReferences());
        for (Structure structure : standIns.keySet()) {
            LongSet references = new LongOpenHashSet(kept.getOrDefault(structure, LongSet.of()));
            references.remove(own(chunk));
            if (references.isEmpty()) {
                kept.remove(structure);
            } else {
                kept.put(structure, references);
            }
        }
        return kept;
    }

    private static Object lock(ChunkAccess chunk) {
        return chunk instanceof ImposterProtoChunk finished ? finished.getWrapped() : chunk;
    }

    private static long own(ChunkAccess chunk) {
        return ChunkPos.pack(chunk.getPos().x(), chunk.getPos().z());
    }

    /** Two corners span the whole, because some of the game's rules ask for that and others for a piece. */
    private static List<StructurePiece> pieces(StructureStagePolicy.StandInPart part) {
        StructureStagePolicy.Box whole = part.whole();
        List<StructurePiece> pieces = new ArrayList<>(part.pieces().size() + 2);
        for (StructureStagePolicy.Box box : part.pieces()) {
            pieces.add(piece(new BoundingBox(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())));
        }
        pieces.add(piece(new BoundingBox(whole.minX(), whole.minY(), whole.minZ(), whole.minX(), whole.minY(), whole.minZ())));
        pieces.add(piece(new BoundingBox(whole.maxX(), whole.maxY(), whole.maxZ(), whole.maxX(), whole.maxY(), whole.maxZ())));
        return pieces;
    }

    /** One of the few kinds of piece the game reads back with the box it was saved with. */
    private static StructurePiece piece(BoundingBox box) {
        return new NetherFortressPieces.CastleSmallCorridorCrossingPiece(0, box, Direction.NORTH);
    }
}
