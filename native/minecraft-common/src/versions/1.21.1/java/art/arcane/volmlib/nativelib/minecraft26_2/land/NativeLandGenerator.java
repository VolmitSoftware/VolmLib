package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** Answers what features and structures ask about a land, at the land's own heights. It makes no chunks. */
final class NativeLandGenerator extends ChunkGenerator {
    private final NativeLandPolicy<?> policy;
    private final NativeLandPolicy.Land land;

    NativeLandGenerator(NativeLandPolicy<?> policy, int land, BiomeSource source, Function<Holder<Biome>, BiomeGenerationSettings> settings) {
        super(source, settings);
        this.policy = policy;
        this.land = policy.lands().get(land);
    }

    @Override
    public int getMinY() {
        return land.groundMinimumY();
    }

    @Override
    public int getGenDepth() {
        return land.groundHeight();
    }

    @Override
    public int getSeaLevel() {
        return land.seaLevel();
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor heights, RandomState random) {
        return switch (type) {
            case OCEAN_FLOOR, OCEAN_FLOOR_WG -> policy.baseFloor(land.id(), x, z);
            default -> policy.baseSurface(land.id(), x, z);
        };
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heights, RandomState random) {
        return new NoiseColumn(land.minimumY(), Arrays.stream(policy.baseColumn(land.id(), x, z)).map(NativeLandStates::of).toArray(BlockState[]::new));
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        throw makesNoChunks();
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random, StructureManager structures, ChunkAccess chunk) {
        throw makesNoChunks();
    }

    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structures, RandomState random, ChunkAccess chunk) {
        throw makesNoChunks();
    }

    @Override
    public void applyCarvers(WorldGenRegion region, long seed, RandomState random, BiomeManager biomes, StructureManager structures, ChunkAccess chunk,
                             GenerationStep.Carving step) {
        throw makesNoChunks();
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion region) {
        throw makesNoChunks();
    }

    @Override
    public void addDebugScreenInfo(List<String> lines, RandomState random, BlockPos feet) {
    }

    private static UnsupportedOperationException makesNoChunks() {
        return new UnsupportedOperationException("The generator of a land only answers questions about it");
    }
}
