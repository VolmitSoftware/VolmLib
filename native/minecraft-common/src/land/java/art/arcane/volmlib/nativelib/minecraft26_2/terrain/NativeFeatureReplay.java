package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import art.arcane.volmlib.nativelib.terrain.NativeBlockChangeSet;
import com.google.common.collect.ImmutableList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkDependencies;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStep;

import java.util.function.Supplier;

/**
 * Places the features of one chunk again, with those of its neighbours because they reach in. All of it happens on
 * private chunks, and only the chunk itself is kept.
 */
public final class NativeFeatureReplay {
    private static final int REACH = 1;
    private static final ChunkStep STEP = new ChunkStep(ChunkStatus.FEATURES, new ChunkDependencies(ImmutableList.of()),
            new ChunkDependencies(ImmutableList.of(ChunkStatus.FEATURES.getParent())), REACH, null);

    private final ServerLevel level;
    private final ChunkPos target;
    private final Supplier<NativePrivateChunk> replaced;
    private final Surroundings surroundings;
    private final Long2ObjectOpenHashMap<ChunkAccess> chunks = new Long2ObjectOpenHashMap<>();

    /** The chunks around the replaced one, as its generator makes them. */
    public interface Surroundings {
        NativeReplacedGround ground(int chunkX, int chunkZ);

        /** Runs work in the generation scope of a chunk. */
        void within(int chunkX, int chunkZ, Runnable work);
    }

    @FunctionalInterface
    public interface Stage {
        /** Asked in the scope of the chunk. Without features neither its biomes nor its ground are made. */
        default boolean places(ServerLevel level, int chunkX, int chunkZ) {
            return true;
        }

        /** @param replaced the one chunk whose changed blocks matter */
        void place(WorldGenLevel level, ChunkAccess center, NativeBlockChangeSet.Bounds replaced);
    }

    /** @param replaced asked for once, when a feature first looks at a block of the chunk */
    public NativeFeatureReplay(ServerLevel level, ChunkPos target, Supplier<NativePrivateChunk> replaced, Surroundings surroundings) {
        this.level = level;
        this.target = target;
        this.replaced = replaced;
        this.surroundings = surroundings;
    }

    /** Always goes through the chunks in the same order, so features that overlap look the same from every chunk. */
    public void run(Stage stage) {
        NativeBlockChangeSet.Bounds bounds = new NativeBlockChangeSet.Bounds(
                target.x(), target.z(), target.x(), target.z(), level.getMinY(), level.getHeight());
        for (int chunkX = target.x() - REACH; chunkX <= target.x() + REACH; chunkX++) {
            for (int chunkZ = target.z() - REACH; chunkZ <= target.z() + REACH; chunkZ++) {
                place(stage, chunkX, chunkZ, bounds);
            }
        }
    }

    private void place(Stage stage, int chunkX, int chunkZ, NativeBlockChangeSet.Bounds bounds) {
        surroundings.within(chunkX, chunkZ, () -> {
            if (stage.places(level, chunkX, chunkZ)) {
                ChunkAccess center = biomes(chunkX, chunkZ);
                stage.place(new Region(center), center, bounds);
            }
        });
    }

    private ChunkAccess biomes(int chunkX, int chunkZ) {
        return surroundings.ground(chunkX, chunkZ).biomes(surroundings, chunkX, chunkZ);
    }

    private ChunkAccess blocks(int chunkX, int chunkZ) {
        long key = ChunkPos.pack(chunkX, chunkZ);
        ChunkAccess known = chunks.get(key);
        if (known == null) {
            known = chunkX == target.x() && chunkZ == target.z() ? replaced.get()
                    : NativePrivateChunk.copyOf(level, surroundings.ground(chunkX, chunkZ).terrain(surroundings, chunkX, chunkZ));
            chunks.put(key, known);
        }
        return known;
    }

    private final class Region extends WorldGenRegion {
        private final int centerX;
        private final int centerZ;

        private Region(ChunkAccess center) {
            super(NativeFeatureReplay.this.level,
                    StaticCache2D.create(center.getPos().x(), center.getPos().z(), 0, (x, z) -> null), STEP, center);
            this.centerX = center.getPos().x();
            this.centerZ = center.getPos().z();
        }

        @Override
        public ChunkAccess getChunk(int chunkX, int chunkZ) {
            return hasChunk(chunkX, chunkZ) ? blocks(chunkX, chunkZ) : biomes(chunkX, chunkZ);
        }

        @Override
        public ChunkAccess getChunk(int chunkX, int chunkZ, ChunkStatus status, boolean create) {
            if (status == ChunkStatus.BIOMES) {
                return biomes(chunkX, chunkZ);
            }
            return create || hasChunk(chunkX, chunkZ) ? getChunk(chunkX, chunkZ) : null;
        }

        @Override
        public boolean hasChunk(int chunkX, int chunkZ) {
            return Math.abs(chunkX - centerX) <= REACH && Math.abs(chunkZ - centerZ) <= REACH;
        }
    }
}
