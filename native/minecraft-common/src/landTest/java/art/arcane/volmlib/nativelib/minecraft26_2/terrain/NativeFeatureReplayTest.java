package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import art.arcane.volmlib.nativelib.terrain.NativeBlockChangeSet;
import com.mojang.serialization.Lifecycle;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.RandomState;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class NativeFeatureReplayTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final ChunkPos TARGET = new ChunkPos(0, 0);
    private static final BlockPos INSIDE = new BlockPos(15, 4, 5);
    private static final BlockPos OUTSIDE = new BlockPos(16, 4, 5);

    private final ServerLevel level = level();
    private final Holder<Biome> plains = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
    private final Map<ChunkPos, Ground> grounds = new HashMap<>();
    private final List<ChunkPos> scopes = new ArrayList<>();

    @Test
    public void bothSidesOfABorderGetTheirPartOfOneFeature() {
        NativeFeatureReplay.Stage geode = (region, center, replaced) -> {
            if (center.getPos().equals(new ChunkPos(1, 0))) {
                assertTrue(region.setBlock(INSIDE, Blocks.BUDDING_AMETHYST.defaultBlockState(), 2));
                assertTrue(region.setBlock(OUTSIDE, Blocks.AMETHYST_BLOCK.defaultBlockState(), 2));
            }
        };

        NativePrivateChunk left = replay(TARGET, geode);
        NativePrivateChunk right = replay(new ChunkPos(1, 0), geode);

        assertEquals(Blocks.BUDDING_AMETHYST, block(left, INSIDE));
        assertEquals(Blocks.STONE, block(right, INSIDE));
        assertEquals(Blocks.AMETHYST_BLOCK, block(right, OUTSIDE));
        verify(level, never()).getChunk(anyInt(), anyInt());
        verify(level, never()).updatePOIOnBlockStateChange(any(), any(), any());
    }

    @Test
    public void aFeatureSeesWhatAnEarlierOneLeftInANeighbour() {
        List<Block> seen = new ArrayList<>();
        BlockPos besideTarget = new BlockPos(-3, 4, 5);
        replay(TARGET, (region, center, replaced) -> {
            if (region.hasChunk(-1, 0)) {
                seen.add(region.getBlockState(besideTarget).getBlock());
                region.setBlock(besideTarget, Blocks.CALCITE.defaultBlockState(), 2);
            }
        });

        assertEquals(6, seen.size());
        assertEquals(Blocks.STONE, seen.getFirst());
        assertEquals(5, seen.stream().filter(Blocks.CALCITE::equals).count());
        assertEquals(Blocks.STONE, block(grounds.get(new ChunkPos(-1, 0)).terrain, besideTarget));
    }

    @Test
    public void everyChunkPlacesItsFeaturesInItsOwnScope() {
        List<ChunkPos> placed = new ArrayList<>();
        replay(TARGET, (region, center, replaced) -> {
            assertEquals(center.getPos(), scopes.getLast());
            assertEquals(0, replaced.minChunkX());
            assertEquals(0, replaced.maxChunkZ());
            placed.add(center.getPos());
        });

        assertEquals(9, placed.size());
        assertEquals(new ChunkPos(-1, -1), placed.getFirst());
        assertEquals(new ChunkPos(1, 1), placed.getLast());
    }

    @Test
    public void terrainIsOnlyMadeWhereAFeatureLooksAtBlocks() {
        replay(TARGET, (region, center, replaced) -> {
            region.getBiome(new BlockPos(20, 4, 5));
            region.getChunk(center.getPos().x() + 1, center.getPos().z(), ChunkStatus.BIOMES).getSections();
        });
        assertTrue(grounds.values().stream().allMatch(ground -> ground.terrain == null));

        replay(TARGET, (region, center, replaced) -> region.getBlockState(new BlockPos(-20, 4, 5)));
        replay(TARGET, (region, center, replaced) -> region.getBlockState(new BlockPos(-20, 4, 5)));

        assertEquals(List.of(new ChunkPos(-2, 0)), grounds.values().stream()
                .filter(ground -> ground.terrain != null).map(ground -> ground.position).toList());
        assertEquals(1, grounds.get(new ChunkPos(-2, 0)).terrainMade);
    }

    @Test
    public void theGroundOfOneChunkServesEveryReplayOfThePass() {
        NativeFeatureReplay.Stage looking = (region, center, replaced) -> region.getBlockState(center.getPos().getWorldPosition());
        replay(TARGET, looking);
        replay(new ChunkPos(1, 0), looking);
        replay(new ChunkPos(2, 1), looking);

        for (Ground ground : grounds.values()) {
            assertEquals(1, ground.cellsMade);
            assertTrue(ground.biomesMade <= 1 && ground.terrainMade <= 1);
        }
    }

    @Test
    public void withoutFeaturesNothingIsMade() {
        List<ChunkPos> asked = new ArrayList<>();
        replay(TARGET, new NativeFeatureReplay.Stage() {
            @Override
            public boolean places(ServerLevel level, int chunkX, int chunkZ) {
                assertEquals(new ChunkPos(chunkX, chunkZ), scopes.getLast());
                asked.add(new ChunkPos(chunkX, chunkZ));
                return false;
            }

            @Override
            public void place(WorldGenLevel level, ChunkAccess center, NativeBlockChangeSet.Bounds replaced) {
                throw new AssertionError("Nothing to place at " + center.getPos());
            }
        });

        assertEquals(9, asked.size());
        assertTrue(grounds.isEmpty());
    }

    @Test
    public void theBiomesOfAChunkAlsoFollowTheCellsBesideIt() {
        replay(TARGET, (region, center, replaced) -> { });

        assertEquals(Set.of(), grounds.values().stream().filter(ground -> ground.biomesMade > 0)
                .filter(ground -> Math.abs(ground.position.x()) > 1 || Math.abs(ground.position.z()) > 1).collect(Collectors.toSet()));
        assertEquals(1, grounds.get(new ChunkPos(2, 2)).cellsMade);
        assertEquals(List.of(new ChunkPos(2, 2)), grounds.get(new ChunkPos(2, 2)).scopes);
        assertTrue(scopes.isEmpty());
    }

    @Test
    public void aFeatureCannotReachFurtherThanTheNextChunk() {
        replay(TARGET, (region, center, replaced) -> {
            int chunkX = center.getPos().x() + 2;
            assertFalse(region.hasChunk(chunkX, 0));
            assertNull(region.getChunk(chunkX, 0, ChunkStatus.FULL, false));
            assertFalse(region.setBlock(new BlockPos(chunkX << 4, 4, 5), Blocks.STONE.defaultBlockState(), 2));
        });
    }

    private NativePrivateChunk replay(ChunkPos target, NativeFeatureReplay.Stage stage) {
        NativePrivateChunk replaced = stone(target);
        new NativeFeatureReplay(level, target, () -> replaced, new NativeFeatureReplay.Surroundings() {
            @Override
            public NativeReplacedGround ground(int chunkX, int chunkZ) {
                return grounds.computeIfAbsent(new ChunkPos(chunkX, chunkZ), Ground::new);
            }

            @Override
            public void within(int chunkX, int chunkZ, Runnable work) {
                scopes.add(new ChunkPos(chunkX, chunkZ));
                work.run();
                scopes.removeLast();
            }
        }).run(stage);
        return replaced;
    }

    private NativePrivateChunk stone(ChunkPos position) {
        NativePrivateChunk chunk = new NativePrivateChunk(level, position, null);
        for (int cell = 0; cell < 4096; cell++) {
            chunk.getSection(0).setBlockState(cell & 15, cell >> 8, cell >> 4 & 15, Blocks.STONE.defaultBlockState(), false);
        }
        return chunk;
    }

    private static Block block(ChunkAccess chunk, BlockPos position) {
        return chunk.getBlockState(position).getBlock();
    }

    private static ServerLevel level() {
        MappedRegistry<Biome> biomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
        biomes.register(Biomes.PLAINS, new Biome.BiomeBuilder().temperature(0.5F).downfall(0.5F)
                .specialEffects(mock(BiomeSpecialEffects.class))
                .mobSpawnSettings(MobSpawnSettings.EMPTY)
                .generationSettings(BiomeGenerationSettings.EMPTY)
                .build(), RegistrationInfo.BUILT_IN);
        RegistryAccess registries = new RegistryAccess.ImmutableRegistryAccess(List.of(biomes.freeze()));
        PalettedContainerFactory containers = PalettedContainerFactory.create(registries);
        ServerChunkCache chunks = mock(ServerChunkCache.class);
        when(chunks.randomState()).thenReturn(mock(RandomState.class, RETURNS_DEEP_STUBS));
        ServerLevel level = mock(ServerLevel.class, RETURNS_DEEP_STUBS);
        when(level.registryAccess()).thenReturn(registries);
        when(level.palettedContainerFactory()).thenReturn(containers);
        when(level.getMinY()).thenReturn(0);
        when(level.getHeight()).thenReturn(16);
        when(level.getMaxY()).thenReturn(15);
        when(level.getSectionsCount()).thenReturn(1);
        when(level.getChunkSource()).thenReturn(chunks);
        return level;
    }

    private final class Ground extends NativeReplacedGround {
        private final ChunkPos position;
        private NativePrivateChunk terrain;
        private final List<ChunkPos> scopes = new ArrayList<>();
        private int cellsMade;
        private int biomesMade;
        private int terrainMade;

        private Ground(ChunkPos position) {
            this.position = position;
        }

        @Override
        protected NativeBiomeCells createCells() {
            cellsMade++;
            scopes.add(NativeFeatureReplayTest.this.scopes.getLast());
            return new NativeBiomeCells(level, position, (x, y, z) -> plains);
        }

        @Override
        protected ChunkAccess createBiomes(NativeBiomeCells.Source cells) {
            biomesMade++;
            int firstX = QuartPos.fromBlock(position.getMinBlockX());
            int firstZ = QuartPos.fromBlock(position.getMinBlockZ());
            cells.at(firstX, 0, firstZ);
            cells.at(firstX - 1, 0, firstZ - 1);
            cells.at(firstX + 4, 0, firstZ + 4);
            return new NativePrivateChunk(level, position, null);
        }

        @Override
        protected ChunkAccess createTerrain(ChunkAccess biomes) {
            terrainMade++;
            terrain = stone(position);
            return terrain;
        }
    }
}
