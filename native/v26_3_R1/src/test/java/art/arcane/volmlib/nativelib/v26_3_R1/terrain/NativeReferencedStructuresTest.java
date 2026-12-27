package art.arcane.volmlib.nativelib.v26_3_R1.terrain;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class NativeReferencedStructuresTest {
    private static final BoundingBox PIECE = new BoundingBox(0, 60, 0, 20, 70, 8);

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void chestsTrapsSpawnersAndMobsOfAnEarlierPlacementAreFreeAgain() {
        CompoundTag start = start(
                piece(StructurePieceType.DESERT_PYRAMID_PIECE, "hasPlacedChest0", "hasPlacedChest3"),
                piece(StructurePieceType.JUNGLE_PYRAMID_PIECE, "placedMainChest", "placedHiddenChest", "placedTrap1", "placedTrap2"),
                piece(StructurePieceType.SWAMPLAND_HUT, "Witch", "Cat"),
                piece(StructurePieceType.STRONGHOLD_CHEST_CORRIDOR, "Chest"),
                piece(StructurePieceType.STRONGHOLD_PORTAL_ROOM, "Mob"),
                piece(StructurePieceType.NETHER_FORTRESS_MONSTER_THRONE, "Mob"));

        NativeReferencedStructures.clearMarks(start, List.of(), List.of());

        assertFalse(mark(start, 0, "hasPlacedChest0") || mark(start, 0, "hasPlacedChest3"));
        assertFalse(mark(start, 1, "placedMainChest") || mark(start, 1, "placedHiddenChest"));
        assertFalse(mark(start, 1, "placedTrap1") || mark(start, 1, "placedTrap2"));
        assertFalse(mark(start, 2, "Witch") || mark(start, 2, "Cat"));
        assertFalse(mark(start, 3, "Chest") || mark(start, 4, "Mob") || mark(start, 5, "Mob"));
    }

    @Test
    public void propertiesThatAreNotPlacementMarksStay() {
        CompoundTag start = start(piece(StructurePieceType.MINE_SHAFT_CORRIDOR, "hr", "sc"),
                piece(StructurePieceType.STRONGHOLD_PRISON_HALL, "Mob"));

        NativeReferencedStructures.clearMarks(start, List.of(), List.of());

        assertTrue(mark(start, 0, "hr") && mark(start, 0, "sc") && mark(start, 1, "Mob"));
    }

    @Test
    public void aFortressTurnWantsItsChestAgainOnlyWhereOneStood() {
        CompoundTag start = start(piece(StructurePieceType.NETHER_FORTRESS_CASTLE_SMALL_CORRIDOR_LEFT_TURN),
                piece(StructurePieceType.NETHER_FORTRESS_CASTLE_SMALL_CORRIDOR_RIGHT_TURN));
        NativeReferencedStructures.clearMarks(start, List.of(new BlockPos(3, 62, 100)), List.of());
        assertFalse(mark(start, 0, "Chest") || mark(start, 1, "Chest"));

        NativeReferencedStructures.clearMarks(start, List.of(new BlockPos(3, 62, 3)), List.of());
        assertTrue(mark(start, 0, "Chest") && mark(start, 1, "Chest"));
    }

    @Test
    public void aSpiderCorridorKeepsItsMarkWhileTheSpawnerStandsInAnotherChunk() {
        CompoundTag start = start(piece(StructurePieceType.MINE_SHAFT_CORRIDOR, "sc", "hps"));
        NativeReferencedStructures.clearMarks(start, List.of(), List.of(new BlockPos(18, 62, 3)));
        assertTrue(mark(start, 0, "hps"));

        NativeReferencedStructures.clearMarks(start, List.of(), List.of(new BlockPos(18, 62, 50)));
        assertFalse(mark(start, 0, "hps"));
    }

    private static CompoundTag start(CompoundTag... pieces) {
        ListTag children = new ListTag();
        children.addAll(List.of(pieces));
        CompoundTag start = new CompoundTag();
        start.put("Children", children);
        return start;
    }

    private static CompoundTag piece(StructurePieceType type, String... marks) {
        CompoundTag piece = new CompoundTag();
        piece.putString("id", BuiltInRegistries.STRUCTURE_PIECE.getKey(type).toString());
        piece.store("BB", BoundingBox.CODEC, PIECE);
        for (String mark : marks) {
            piece.putBoolean(mark, true);
        }
        return piece;
    }

    private static boolean mark(CompoundTag start, int piece, String mark) {
        return start.getListOrEmpty("Children").getCompoundOrEmpty(piece).getBooleanOr(mark, false);
    }
}
