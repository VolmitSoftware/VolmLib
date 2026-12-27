package art.arcane.volmlib.nativelib.v26_2_R1.terrain;

import art.arcane.volmlib.nativelib.terrain.NativeBlockChangeSet;
import art.arcane.volmlib.nativelib.terrain.feature.NativeImportedFeatureControl;
import art.arcane.volmlib.nativelib.terrain.feature.NativeImportedFeaturePolicy;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A dimension that takes the features of mods and none of Minecraft's. */
public class NativeModFeatureTest {
    private static final String PLAINS = "minecraft:plains";
    private static final String CUSTOM = "pack:meadow";

    private final List<String> placed = new ArrayList<>();
    private final WorldGenLevel level = mock(WorldGenLevel.class);
    private final ChunkAccess chunk = mock(ChunkAccess.class);
    private final RegistryAccess registries = mock(RegistryAccess.class);
    private final NativeImportedFeaturePolicy<Object> policy = policy();
    private final NativeImportedFeatureStage<Object> stage = new NativeImportedFeatureStage<>(policy);

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void biomesWithoutModFeaturesLeaveTheChunkAlone() {
        Holder.Reference<Biome> plains = biome(PLAINS, feature("minecraft:ore_iron"), feature("minecraft:trees_plains"));
        world(plains, plains);

        stage.prepare(level);
        stage.run(level, chunk, mock(ChunkGenerator.class));
        stage.prepare(level);
        stage.run(level, chunk, mock(ChunkGenerator.class));

        assertNull(stage.generationSettings(plains));
        verify(level, times(1)).registryAccess();
        verify(chunk, never()).getSections();
        verify(policy, never()).placement(anyInt(), anyInt());
        verify(policy, never()).trackedBlockPositions(any());
        assertEquals(List.of(), placed);
    }

    @Test
    public void modFeaturesOfAVanillaBiomeAreTheOnlyOnesPlaced() {
        Holder.Reference<Biome> plains = biome(PLAINS, feature("minecraft:ore_iron"), feature("mod:ore_tin"), feature("minecraft:trees_plains"));
        world(plains, plains);

        stage.prepare(level);
        stage.run(level, chunk, mock(ChunkGenerator.class));

        assertEquals(List.of("mod:ore_tin"), placed);
        assertEquals(List.of("mod:ore_tin"), keys(stage.generationSettings(plains)));
    }

    @Test
    public void aCustomBiomeTakesTheModFeaturesOfItsDerivative() {
        Holder.Reference<Biome> plains = biome(PLAINS, feature("minecraft:ore_iron"), feature("mod:ore_tin"));
        Holder.Reference<Biome> custom = biome(CUSTOM);
        when(policy.visibleBiomeKeys()).thenReturn(Set.of(CUSTOM));
        when(policy.customBiomeDerivatives()).thenReturn(List.of(
                new NativeImportedFeaturePolicy.DerivativeGroup("meadow", PLAINS, List.of(CUSTOM))));
        world(custom, plains, custom);

        stage.prepare(level);
        stage.run(level, chunk, mock(ChunkGenerator.class));

        assertEquals(List.of("mod:ore_tin"), placed);
        assertEquals(List.of("mod:ore_tin"), keys(stage.generationSettings(custom)));
    }

    @SuppressWarnings("unchecked")
    private static NativeImportedFeaturePolicy<Object> policy() {
        NativeImportedFeaturePolicy<Object> policy = mock(NativeImportedFeaturePolicy.class);
        when(policy.dimension()).thenReturn("dimension");
        when(policy.control()).thenReturn(new ModFeatures());
        when(policy.visibleBiomeKeys()).thenReturn(Set.of(PLAINS));
        when(policy.customBiomeDerivatives()).thenReturn(List.of());
        when(policy.trackedBlockPositions(any())).thenReturn(NativeBlockChangeSet.disabled());
        when(policy.placement(anyInt(), anyInt())).thenReturn(new NativeImportedFeaturePolicy.Placement(
                false, false, null, null, null, null, (int step) -> true));
        return policy;
    }

    @SafeVarargs
    @SuppressWarnings("unchecked")
    private void world(Holder.Reference<Biome> present, Holder.Reference<Biome>... registered) {
        Registry<Biome> biomes = mock(Registry.class);
        when(biomes.listElements()).thenAnswer(invocation -> Stream.of(registered));
        for (Holder.Reference<Biome> biome : registered) {
            when(biomes.get(biome.unwrapKey().orElseThrow().identifier())).thenReturn(Optional.of(biome));
        }
        when(registries.lookupOrThrow(Registries.BIOME)).thenReturn(biomes);
        when(registries.lookupOrThrow(Registries.PLACED_FEATURE)).thenReturn(mock(Registry.class));
        when(level.registryAccess()).thenReturn(registries);
        when(level.getMinSectionY()).thenReturn(-4);
        when(level.getHeight()).thenReturn(384);
        when(level.getChunk(anyInt(), anyInt(), eq(ChunkStatus.BIOMES))).thenReturn(chunk);
        when(level.getBiome(any())).thenReturn(present);
        when(chunk.getPos()).thenReturn(new ChunkPos(0, 0));
        LevelChunkSection section = mock(LevelChunkSection.class);
        PalettedContainerRO<Holder<Biome>> palette = mock(PalettedContainerRO.class);
        when(chunk.getSections()).thenReturn(new LevelChunkSection[]{section});
        when(section.getBiomes()).thenReturn(palette);
        doAnswer(invocation -> {
            invocation.<Consumer<Holder<Biome>>>getArgument(0).accept(present);
            return null;
        }).when(palette).getAll(any());
        clearInvocations(chunk, level);
    }

    @SafeVarargs
    @SuppressWarnings("unchecked")
    private static Holder.Reference<Biome> biome(String key, Holder<PlacedFeature>... features) {
        BiomeGenerationSettings.PlainBuilder settings = new BiomeGenerationSettings.PlainBuilder();
        for (Holder<PlacedFeature> feature : features) {
            settings.addFeature(6, feature);
        }
        Biome biome = mock(Biome.class);
        when(biome.getGenerationSettings()).thenReturn(settings.build());
        Holder.Reference<Biome> holder = mock(Holder.Reference.class);
        when(holder.unwrapKey()).thenReturn(Optional.of(ResourceKey.create(Registries.BIOME, Identifier.parse(key))));
        when(holder.value()).thenReturn(biome);
        when(holder.tags()).thenAnswer(invocation -> Stream.of());
        return holder;
    }

    @SuppressWarnings("unchecked")
    private Holder<PlacedFeature> feature(String key) {
        Feature<NoneFeatureConfiguration> feature = mock(Feature.class);
        when(feature.place(any(), any(), any(), any(), any())).thenAnswer(invocation -> placed.add(key));
        Holder.Reference<PlacedFeature> holder = mock(Holder.Reference.class);
        when(holder.unwrapKey()).thenReturn(Optional.of(ResourceKey.create(Registries.PLACED_FEATURE, Identifier.parse(key))));
        when(holder.value()).thenReturn(new PlacedFeature(
                Holder.direct(new ConfiguredFeature<>(feature, NoneFeatureConfiguration.INSTANCE)), List.of()));
        return holder;
    }

    private static List<String> keys(BiomeGenerationSettings settings) {
        List<String> keys = new ArrayList<>();
        for (HolderSet<PlacedFeature> step : settings.features()) {
            step.forEach((Holder<PlacedFeature> feature) -> keys.add(feature.unwrapKey().orElseThrow().identifier().toString()));
        }
        return keys;
    }

    private static final class ModFeatures implements NativeImportedFeatureControl {
        @Override
        public boolean shouldGenerateFeatures() {
            return true;
        }

        @Override
        public boolean shouldGenerate(String featureKey, int step) {
            return !featureKey.startsWith("minecraft:");
        }

        @Override
        public boolean narrowsBiomes() {
            return true;
        }

        @Override
        public boolean shouldGenerateInBiome(String biomeKey, Set<String> biomeTags, String featureKey) {
            return !featureKey.startsWith("minecraft:");
        }
    }
}
