package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import art.arcane.volmlib.nativelib.terrain.NativeBiomeSourcePolicy;
import com.mojang.serialization.Lifecycle;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.CachedChunkBiomeResolver;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class NativeSectionBiomesTest {
    private static final int LAST = 15;

    private static PalettedContainerFactory containers;
    private static Holder<Biome> plains;
    private static Holder<Biome> desert;

    private final LevelChunkSection fresh = new LevelChunkSection(containers);
    private final LevelChunkSection old = new LevelChunkSection(containers);

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        MappedRegistry<Biome> biomes = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
        plains = register(biomes, Biomes.PLAINS);
        desert = register(biomes, Biomes.DESERT);
        containers = PalettedContainerFactory.create(new RegistryAccess.ImmutableRegistryAccess(List.of(biomes.freeze())));
    }

    @Test
    public void everyStoredCellIsCopied() {
        biomes(fresh).set(LAST, LAST, LAST, desert);

        NativeSectionBiomes.copy(chunk(fresh), chunk(old));
        biomes(fresh).set(0, 0, 0, desert);

        assertEquals(desert, old.getBiomes().get(LAST, LAST, LAST));
        assertEquals(plains, old.getBiomes().get(LAST - 1, LAST, LAST));
        assertEquals(plains, old.getBiomes().get(0, 0, 0));
    }

    @Test
    public void theServerGoesOnCountingTheBlocksOfTheSection() {
        NativeSectionBiomes.copy(chunk(fresh), chunk(old));
        old.setBlockState(1, 2, 3, Blocks.STONE.defaultBlockState(), false);

        assertFalse(old.hasOnlyAir());
    }

    @Test
    public void theBiomesOfBeforeComeBack() {
        biomes(old).set(LAST, 0, 1, desert);
        Runnable restore = NativeSectionBiomes.remember(chunk(old));
        NativeSectionBiomes.copy(chunk(fresh), chunk(old));
        assertEquals(plains, old.getBiomes().get(LAST, 0, 1));

        restore.run();

        assertEquals(desert, old.getBiomes().get(LAST, 0, 1));
        assertEquals(plains, old.getBiomes().get(0, 0, 0));
    }

    @Test
    public void mixedSectionsMatchTheServerWithAndWithoutDeviceFallback() {
        checkUpscale(-4537, 4, -18, 0x800000000ffb812eL);
        checkUpscale(7, -1, 0, 1337L);
        checkUpscale(-1, -1, -4, Long.MAX_VALUE);
    }

    private void checkUpscale(int cx, int cz, int sy, long seed) {
        ChunkAccess chunk = mock(ChunkAccess.class);
        when(chunk.getPos()).thenReturn(new ChunkPos(cx, cz));
        when(chunk.getSectionsCount()).thenReturn(4);
        when(chunk.getMinSectionY()).thenReturn(sy);
        NoiseBiomeResolver noise = (x, y, z) -> ((x ^ y ^ z) & 1) == 0 || y > sy * 4 + 9 ? plains : desert;
        BiomeResolver expected = new CachedChunkBiomeResolver(chunk, noise, seed);
        doAnswer(call -> {
            BiomeResolver actual = call.getArgument(0);
            for (int section = 0; section < 4; section++) {
                int minY = (sy + section) * 16;
                var ref = expected.fillSection(old.getBiomes(), cx*16, minY, cz*16);
                var out = actual.fillSection(fresh.getBiomes(), cx*16, minY, cz*16);
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        for (int y = 0; y < 16; y++) {
                            assertEquals(ref.get(x, y, z), out.get(x, y, z));
                        }
                    }
                }
            }
            return null;
        }).when(chunk).fillBiomes(any(BiomeResolver.class));
        QuickBiomeUpscale.fill(chunk, noise, seed, null);
        NativeBiomeSourcePolicy<?> policy = mock(NativeBiomeSourcePolicy.class);
        when(policy.selectBiomeCorners(eq(seed), any(), anyInt(), any())).thenAnswer(call -> {
            int[] cells = call.getArgument(1);
            int count = call.getArgument(2);
            byte[] choices = call.getArgument(3);
            for (int i = 0; i < count * 64; i++) {
                int at = i / 64 * 3;
                int x = cells[at], y = cells[at + 1], z = cells[at + 2];
                int bx = x*4 + 2 + (i >> 4 & 3), by = y*4 + 2 + (i & 3), bz = z*4 + 2 + (i >> 2 & 3);
                choices[i] = 8;
                if ((bx >> 4) != cx || (bz >> 4) != cz || by < sy*16 || by >= (sy+4)*16 || i % 13 == 0) continue;
                Holder<Biome> biome = expected.getBiome(bx, by, bz);
                for (int c = 0; c < 8; c++) {
                    if (noise.getNoiseBiome(x + (c >> 2), y + (c >> 1 & 1), z + (c & 1)) == biome) {
                        choices[i] = (byte) c;
                        break;
                    }
                }
            }
            return true;
        });
        QuickBiomeUpscale.fill(chunk, noise, seed, policy);
        verify(policy).selectBiomeCorners(eq(seed), any(), anyInt(), any());
    }

    private static Holder<Biome> register(MappedRegistry<Biome> biomes, ResourceKey<Biome> key) {
        return biomes.register(key, new Biome.BiomeBuilder().temperature(0.5F).downfall(0.5F)
                .specialEffects(mock(BiomeSpecialEffects.class))
                .mobSpawnSettings(MobSpawnSettings.EMPTY)
                .generationSettings(BiomeGenerationSettings.EMPTY)
                .build(), RegistrationInfo.BUILT_IN);
    }

    @SuppressWarnings("unchecked")
    private static PalettedContainer<Holder<Biome>> biomes(LevelChunkSection section) {
        return (PalettedContainer<Holder<Biome>>) section.getBiomes();
    }

    private static ChunkAccess chunk(LevelChunkSection section) {
        ChunkAccess chunk = mock(ChunkAccess.class);
        when(chunk.getSectionsCount()).thenReturn(1);
        when(chunk.getSection(0)).thenReturn(section);
        when(chunk.getSections()).thenReturn(new LevelChunkSection[]{section});
        return chunk;
    }
}
