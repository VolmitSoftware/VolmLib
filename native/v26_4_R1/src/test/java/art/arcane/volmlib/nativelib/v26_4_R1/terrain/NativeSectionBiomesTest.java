package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import com.mojang.serialization.Lifecycle;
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
import static org.mockito.Mockito.mock;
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
