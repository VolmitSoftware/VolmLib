package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import org.junit.BeforeClass;
import org.junit.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class NativeStructureDecorationClearerTest {
    private static final BoundingBox CHUNK = new BoundingBox(0, -64, 0, 15, 319, 15);
    private static BlockState CAVE;

    private final Map<BlockPos, BlockState> blocks = new HashMap<>();

    @BeforeClass
    public static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        CAVE = Blocks.CAVE_AIR.defaultBlockState();
    }

    @Test
    public void hangingAndStandingDecorationsGoWhenTheirRockIsDug() {
        BlockState hanging = Blocks.POINTED_DRIPSTONE.defaultBlockState().setValue(BlockStateProperties.VERTICAL_DIRECTION, Direction.DOWN);
        BlockState cluster = Blocks.AMETHYST_CLUSTER.defaultBlockState();
        blocks.put(new BlockPos(4, 23, 4), hanging);
        blocks.put(new BlockPos(4, 22, 4), hanging);
        blocks.put(new BlockPos(5, 21, 5), cluster);
        blocks.put(new BlockPos(6, 21, 6), cluster);
        blocks.put(new BlockPos(6, 20, 6), Blocks.CALCITE.defaultBlockState());

        clear(new BoundingBox(3, 20, 3, 8, 24, 8));

        assertEquals(CAVE, blocks.get(new BlockPos(4, 23, 4)));
        assertEquals(CAVE, blocks.get(new BlockPos(4, 22, 4)));
        assertEquals(CAVE, blocks.get(new BlockPos(5, 21, 5)));
        assertEquals(cluster, blocks.get(new BlockPos(6, 21, 6)));
    }

    @Test
    public void decorationsJustOutsideTheDugSpaceGoToo() {
        BlockState cluster = Blocks.AMETHYST_CLUSTER.defaultBlockState();
        blocks.put(new BlockPos(5, 25, 5), cluster);
        blocks.put(new BlockPos(5, 27, 5), cluster);

        clear(new BoundingBox(3, 20, 3, 8, 24, 8));

        assertEquals(CAVE, blocks.get(new BlockPos(5, 25, 5)));
        assertEquals(cluster, blocks.get(new BlockPos(5, 27, 5)));
    }

    @Test
    public void longSpikesGoToTheirTip() {
        BlockState hanging = Blocks.POINTED_DRIPSTONE.defaultBlockState().setValue(BlockStateProperties.VERTICAL_DIRECTION, Direction.DOWN);
        for (int y = 14; y <= 19; y++) {
            blocks.put(new BlockPos(4, y, 4), hanging);
        }

        clear(new BoundingBox(3, 20, 3, 8, 24, 8));

        for (int y = 14; y <= 19; y++) {
            assertEquals(CAVE, blocks.get(new BlockPos(4, y, 4)));
        }
    }

    @Test
    public void bothHalvesOfATallPlantGo() {
        blocks.put(new BlockPos(5, 21, 5), Blocks.TALL_GRASS.defaultBlockState());
        blocks.put(new BlockPos(5, 22, 5), Blocks.TALL_GRASS.defaultBlockState()
                .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));

        clear(new BoundingBox(3, 20, 3, 8, 24, 8));

        assertEquals(CAVE, blocks.get(new BlockPos(5, 21, 5)));
        assertEquals(CAVE, blocks.get(new BlockPos(5, 22, 5)));
    }

    @Test
    public void waterloggedDecorationsLeaveTheirWater() {
        blocks.put(new BlockPos(5, 21, 5), Blocks.AMETHYST_CLUSTER.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));

        clear(new BoundingBox(3, 20, 3, 8, 24, 8));

        assertEquals(Blocks.WATER.defaultBlockState(), blocks.get(new BlockPos(5, 21, 5)));
    }

    @Test
    public void plantsOnUnusualGroundStay() {
        blocks.put(new BlockPos(5, 20, 5), Blocks.CALCITE.defaultBlockState());
        blocks.put(new BlockPos(5, 21, 5), Blocks.SHORT_GRASS.defaultBlockState());

        clear(new BoundingBox(3, 20, 3, 8, 24, 8));

        assertEquals(Blocks.SHORT_GRASS.defaultBlockState(), blocks.get(new BlockPos(5, 21, 5)));
    }

    @Test
    public void decorationsHeldByTheNextChunkStay() {
        BlockState cluster = Blocks.AMETHYST_CLUSTER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST);
        blocks.put(new BlockPos(0, 22, 5), cluster);
        blocks.put(new BlockPos(3, 22, 5), cluster);

        clear(new BoundingBox(-4, 20, 3, 8, 24, 8));

        assertEquals(cluster, blocks.get(new BlockPos(0, 22, 5)));
        assertEquals(CAVE, blocks.get(new BlockPos(3, 22, 5)));
    }

    @Test
    public void iceGoesWithTheRockItHungFrom() {
        BlockState icicle = Blocks.ICICLE.defaultBlockState().setValue(BlockStateProperties.VERTICAL_DIRECTION, Direction.DOWN);
        blocks.put(new BlockPos(4, 23, 4), icicle);
        blocks.put(new BlockPos(4, 22, 4), icicle);
        blocks.put(new BlockPos(6, 21, 6), Blocks.ICE_CRYSTAL.defaultBlockState());
        blocks.put(new BlockPos(6, 20, 6), Blocks.PACKED_ICE.defaultBlockState());
        blocks.put(new BlockPos(7, 21, 6), Blocks.ICE_CRYSTAL.defaultBlockState());

        clear(new BoundingBox(3, 20, 3, 8, 24, 8));

        assertEquals(CAVE, blocks.get(new BlockPos(4, 23, 4)));
        assertEquals(CAVE, blocks.get(new BlockPos(4, 22, 4)));
        assertEquals(Blocks.ICE_CRYSTAL.defaultBlockState(), blocks.get(new BlockPos(6, 21, 6)));
        assertEquals(CAVE, blocks.get(new BlockPos(7, 21, 6)));
    }

    private void clear(BoundingBox dug) {
        StructurePiece piece = mock(StructurePiece.class);
        when(piece.getBoundingBox()).thenReturn(dug);
        NativeStructureDecorationClearer.clearLooseDecorations(world(), CHUNK, List.of(piece));
    }

    private WorldGenLevel world() {
        InvocationHandler handler = (proxy, method, arguments) -> switch (method.getName()) {
            case "getMinY" -> -64;
            case "getHeight" -> 384;
            case "getRawBrightness" -> 0;
            case "getBlockState" -> blocks.getOrDefault((BlockPos) arguments[0], CAVE);
            case "getFluidState" -> blocks.getOrDefault((BlockPos) arguments[0], CAVE).getFluidState();
            case "setBlock" -> {
                blocks.put(((BlockPos) arguments[0]).immutable(), (BlockState) arguments[1]);
                yield true;
            }
            case "toString" -> "decoration-world";
            default -> throw new UnsupportedOperationException(method.toString());
        };
        return (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[]{WorldGenLevel.class}, handler);
    }
}
