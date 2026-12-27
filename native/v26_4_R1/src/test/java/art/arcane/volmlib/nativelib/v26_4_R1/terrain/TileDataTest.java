package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class TileDataTest {
    private static final BlockPos AT = new BlockPos(3, 40, 5);
    private static final String ZOMBIES = """
            {normal_config: {spawn_range: 3, total_mobs: 6.0f, ticks_between_spawn: 20,
             spawn_potentials: [{weight: 1, data: {entity: {id: "minecraft:zombie"}}}]}}""";

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    // A trial spawner that ticks before it has a config remembers an empty mob, and then never wakes.
    @Test
    public void aSpawnerForgetsTheEmptyMobItFoundBeforeItsDataCame() throws Exception {
        World world = new World(Blocks.TRIAL_SPAWNER.defaultBlockState(), "{spawn_data: {entity: {}}}");

        mock(NativeBlockAccessImpl.class, CALLS_REAL_METHODS).merge(world.level, AT, TagParser.parseCompoundFully(ZOMBIES));

        CompoundTag saved = world.saved();
        assertEquals("[{data:{entity:{id:\"minecraft:zombie\"}},weight:1}]",
                saved.getCompoundOrEmpty("normal_config").getListOrEmpty("spawn_potentials").toString());
        assertTrue(saved.toString(), !saved.contains("spawn_data"));
    }

    private static final class World {
        private final ServerLevel level = mock(ServerLevel.class);
        private final Map<BlockPos, BlockEntity> entities = new HashMap<>();
        private final HolderLookup.Provider registries;

        private World(BlockState state, String lived) throws Exception {
            RegistryAccess access = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
            registries = access;
            when(level.registryAccess()).thenReturn(access);
            when(level.getBlockState(AT)).thenReturn(state);
            when(level.getBlockEntity(AT)).thenAnswer(call -> entities.get(AT));
            doAnswer(call -> {
                BlockEntity entity = call.getArgument(0);
                entity.setLevel(level);
                entities.put(AT, entity);
                return null;
            }).when(level).setBlockEntity(any());
            CompoundTag tag = TagParser.parseCompoundFully(lived);
            tag.putString("id", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
            level.setBlockEntity(BlockEntity.loadStatic(AT, state, tag, access));
        }

        private CompoundTag saved() {
            return entities.get(AT).saveWithoutMetadata(registries);
        }
    }
}
