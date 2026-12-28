package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import art.arcane.volmlib.nativelib.terrain.NativeBiomeSourcePolicy;
import art.arcane.volmlib.nativelib.terrain.NativeGenerationLease;
import art.arcane.volmlib.nativelib.terrain.NativeGenerationRoute;
import art.arcane.volmlib.nativelib.terrain.NativeGenerationScope;
import art.arcane.volmlib.nativelib.terrain.NativeTerrainPipelinePolicy;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import org.junit.BeforeClass;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.util.concurrent.CompletableFuture;

import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class NativeNoiseBiomeStageTest {
    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    @SuppressWarnings("unchecked")
    public void noiseBiomeStageFillsTheProtoChunkFromTheVisibleResolverInsideTheRoute() {
        NativeTerrainPipelinePolicy<NativeGenerationRoute> policy = mock(NativeTerrainPipelinePolicy.class);
        NativeBiomeSourcePolicy<Holder<Biome>> biomes = mock(NativeBiomeSourcePolicy.class);
        NativeGenerationScope stage = mock(NativeGenerationScope.class);
        NativeGenerationLease lease = mock(NativeGenerationLease.class);
        NativeGenerationRoute route = mock(NativeGenerationRoute.class);
        Holder<Biome> biome = Holder.direct(mock(Biome.class));
        ProtoChunk chunk = mock(ProtoChunk.class);
        PalettedContainerFactory containers = mock(PalettedContainerFactory.class);
        when(chunk.getPos()).thenReturn(new ChunkPos(4, -2));
        when(policy.acquireStage(anyString())).thenReturn(stage);
        when(policy.acquireLease(anyString())).thenReturn(lease);
        when(policy.openRoute(4, -2, "bukkit_nms_create_biomes")).thenReturn(route);
        when(biomes.visibleResolver()).thenReturn((quartX, quartY, quartZ) ->
                quartX == 16 && quartY == -3 && quartZ == -8 ? biome : null);
        NativeTerrainPipeline<NativeGenerationRoute> pipeline = new NativeTerrainPipeline<>(
                new NativeTerrainPipeline.Configuration<>(mock(ChunkGenerator.class), policy, biomes, -64));

        CompletableFuture<ChunkAccess> result = pipeline.createNoiseBiomes(chunk, containers);

        assertTrue(result.isDone());
        assertSame(chunk, result.join());
        ArgumentCaptor<NoiseBiomeResolver> resolver = ArgumentCaptor.forClass(NoiseBiomeResolver.class);
        verify(chunk).fillNoiseBiomesFromNoise(any(PalettedContainerFactory.class), resolver.capture());
        assertSame(biome, resolver.getValue().getNoiseBiome(16, -3, -8));
        verify(biomes).prepareVisibleBiomeBatch();
        verify(lease).close();
        verify(route).close();
        verify(stage).close();
    }
}
