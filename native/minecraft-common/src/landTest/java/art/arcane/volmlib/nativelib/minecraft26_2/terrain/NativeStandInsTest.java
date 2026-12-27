package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import art.arcane.volmlib.nativelib.terrain.structure.StructureStagePolicy;
import art.arcane.volmlib.nativelib.terrain.structure.StructureStagePolicy.Box;
import art.arcane.volmlib.nativelib.terrain.structure.StructureStagePolicy.StandInPart;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.structures.NetherFortressPieces;
import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class NativeStandInsTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final StandInPart OUTPOST = new StandInPart("minecraft:pillager_outpost", new Box(-20, 60, 40, 70, 110, 130),
            List.of(new Box(30, 60, 60, 45, 90, 75)));

    private final Structure outpost = mock(Structure.class);
    private final Structure mineshaft = mock(Structure.class);
    private final LevelReader level = mock(LevelReader.class);
    @SuppressWarnings("unchecked")
    private final StructureStagePolicy<Object, ?, ?> policy = mock(StructureStagePolicy.class);

    @Before
    @SuppressWarnings("unchecked")
    public void connect() {
        Registry<Structure> registry = mock(Registry.class);
        RegistryAccess access = mock(RegistryAccess.class);
        when(level.registryAccess()).thenReturn(access);
        when(access.lookupOrThrow(Registries.STRUCTURE)).thenReturn(registry);
        when(outpost.adjustBoundingBox(any())).thenAnswer(call -> call.getArgument(0));
        when(registry.getOptional(any(Identifier.class))).thenAnswer(call -> call.getArgument(0).toString().equals("minecraft:pillager_outpost")
                ? Optional.of(outpost) : Optional.empty());
        parts(OUTPOST);
    }

    @Test
    public void theGameFindsTheStructureInTheWholeBoxAndInItsPieces() {
        ChunkAccess chunk = chunk();
        NativeStandIns.write(level, chunk, policy, this);

        StructureStart start = chunk.getAllStarts().get(outpost);
        assertEquals(3, start.getPieces().size());
        assertTrue(start.getBoundingBox().isInside(new BlockPos(-20, 110, 130)));
        assertTrue(start.getPieces().stream().anyMatch(piece -> piece.getBoundingBox().isInside(new BlockPos(40, 70, 65))));
        assertFalse(start.getPieces().stream().anyMatch(piece -> piece.getBoundingBox().isInside(new BlockPos(0, 100, 100))));
        assertEquals(LongSet.of(ChunkPos.pack(2, 4)), chunk.getAllReferences().get(outpost));
    }

    @Test
    public void generationSeesOnlyWhatTheGamePlaced() {
        ChunkAccess chunk = chunk();
        StructureStart mine = new StructureStart(mineshaft, new ChunkPos(2, 4), 0, new PiecesContainer(List.of(somePiece())));
        chunk.setStartForStructure(mineshaft, mine);
        chunk.addReferenceForStructure(mineshaft, ChunkPos.pack(2, 4));
        chunk.addReferenceForStructure(outpost, ChunkPos.pack(9, 9));
        NativeStandIns.write(level, chunk, policy, this);

        assertEquals(Map.of(mineshaft, mine), NativeStandIns.placedStarts(chunk));
        assertEquals(LongSet.of(ChunkPos.pack(2, 4)), NativeStandIns.placedReferences(chunk).get(mineshaft));
        assertEquals(LongSet.of(ChunkPos.pack(9, 9)), NativeStandIns.placedReferences(chunk).get(outpost));
    }

    @Test
    public void aStartOfTheGameIsNeverReplaced() {
        ChunkAccess chunk = chunk();
        StructureStart real = new StructureStart(outpost, new ChunkPos(2, 4), 0, new PiecesContainer(List.of(somePiece())));
        chunk.setStartForStructure(outpost, real);
        NativeStandIns.write(level, chunk, policy, this);

        assertSame(real, chunk.getAllStarts().get(outpost));
    }

    @Test
    public void aSecondPassReplacesThemAndACopyTakesThemAlong() {
        ChunkAccess chunk = chunk();
        ChunkAccess other = chunk();
        NativeStandIns.write(level, other, policy, this);
        NativeStandIns.write(level, chunk, policy, this);
        parts();
        NativeStandIns.write(level, chunk, policy, this);
        assertTrue(chunk.getAllStarts().isEmpty());
        assertTrue(chunk.getAllReferences().isEmpty());

        NativeStandIns.copy(other, chunk);
        assertTrue(NativeStandIns.isStandIn(chunk.getAllStarts().get(outpost)));
        NativeStandIns.copy(chunk(), chunk);
        assertTrue(chunk.getAllStarts().isEmpty());
    }

    @Test
    public void theBoxesSurviveARestart() {
        ChunkAccess chunk = chunk();
        NativeStandIns.write(level, chunk, policy, this);
        List<String> boxes = boxes(new PiecesContainer(chunk.getAllStarts().get(outpost).getPieces()));
        StructurePieceSerializationContext context = mock(StructurePieceSerializationContext.class);
        ListTag saved = (ListTag) new PiecesContainer(chunk.getAllStarts().get(outpost).getPieces()).save(context);

        assertEquals(boxes, boxes(PiecesContainer.load(saved, context)));
        assertEquals(3, boxes.size());
    }

    private static StructurePiece somePiece() {
        return new NetherFortressPieces.CastleSmallCorridorCrossingPiece(0, new BoundingBox(32, 60, 64, 40, 70, 70), Direction.NORTH);
    }

    private static List<String> boxes(PiecesContainer pieces) {
        return pieces.pieces().stream().map(piece -> piece.getBoundingBox().toString()).toList();
    }

    private void parts(StandInPart... parts) {
        when(policy.standInsAt(any(), anyInt(), anyInt())).thenReturn(List.of(parts));
    }

    /** A chunk that keeps its starts and references like a real one. */
    @SuppressWarnings("unchecked")
    private static ChunkAccess chunk() {
        ChunkAccess chunk = mock(ChunkAccess.class);
        Map<Structure, StructureStart> starts = new HashMap<>();
        Map<Structure, LongSet> references = new HashMap<>();
        when(chunk.getPos()).thenReturn(new ChunkPos(2, 4));
        when(chunk.getAllStarts()).thenReturn(starts);
        when(chunk.getAllReferences()).thenReturn(references);
        doAnswer(call -> starts.put(call.getArgument(0), call.getArgument(1))).when(chunk).setStartForStructure(any(), any());
        doAnswer(call -> references.computeIfAbsent(call.getArgument(0), ignored -> new LongOpenHashSet()).add(call.<Long>getArgument(1).longValue()))
                .when(chunk).addReferenceForStructure(any(), anyLong());
        doAnswer(call -> {
            Map<Structure, StructureStart> all = new HashMap<>(call.<Map<Structure, StructureStart>>getArgument(0));
            starts.clear();
            starts.putAll(all);
            return null;
        }).when(chunk).setAllStarts(any());
        doAnswer(call -> {
            Map<Structure, LongSet> all = new HashMap<>(call.<Map<Structure, LongSet>>getArgument(0));
            references.clear();
            references.putAll(all);
            return null;
        }).when(chunk).setAllReferences(any());
        return chunk;
    }
}
