package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseColumn;
import org.junit.BeforeClass;
import org.junit.Test;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.function.UnaryOperator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class NativeTransitionColumnTest {
    private static final LevelHeightAccessor HEIGHT = LevelHeightAccessor.create(-64, 384);

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        bindHeightmapTag(Blocks.STONE);
    }

    private static void bindHeightmapTag(Block block) {
        try {
            Method bindTags = Holder.Reference.class.getDeclaredMethod("bindTags", Collection.class);
            bindTags.setAccessible(true);
            bindTags.invoke(block.builtInRegistryHolder(), List.of(BlockTags.BLOCKS_MOTION_IN_HEIGHTMAP));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    @Test
    public void savedColumnsKeepSolidFluidAndAirLayersInTheNoiseColumn() {
        NoiseColumn column = NativeTransitionColumn.column(y -> y <= 60 ? "minecraft:stone"
                        : y == 61 ? "minecraft:short_grass"
                        : y <= 63 ? "minecraft:water"
                        : "minecraft:air",
                HEIGHT, UnaryOperator.identity());

        assertTrue(column.isSolid(-64));
        assertTrue(column.isSolid(60));
        assertFalse(column.isSolid(61));
        assertFalse(column.isEmpty(61));
        assertEquals(Blocks.SHORT_GRASS.defaultBlockState(), column.getBlock(61));
        assertFalse(column.isSolid(62));
        assertEquals(Blocks.WATER.defaultBlockState(), column.getBlock(63));
        assertTrue(column.isEmpty(64));
        assertEquals(63, column.topBlockY());
        assertEquals(60, column.findTopSolidBlockY());
    }

    @Test
    public void savedColumnsResolveTheSameHeightsAsVanillaColumnHeights() {
        NoiseColumn column = NativeTransitionColumn.column(y -> y <= 40 ? "minecraft:stone"
                        : y <= 50 ? "minecraft:water" : "minecraft:air",
                HEIGHT, UnaryOperator.identity());

        assertEquals(column.topBlockY() + 1, NativeTransitionColumn.height(
                y -> y <= 40 ? "minecraft:stone" : y <= 50 ? "minecraft:water" : "minecraft:air",
                Heightmap.Types.WORLD_SURFACE_WG, HEIGHT, UnaryOperator.identity()));
        assertEquals(column.findTopSolidBlockY() + 1, NativeTransitionColumn.height(
                y -> y <= 40 ? "minecraft:stone" : y <= 50 ? "minecraft:water" : "minecraft:air",
                Heightmap.Types.OCEAN_FLOOR_WG, HEIGHT, UnaryOperator.identity()));
    }
}
