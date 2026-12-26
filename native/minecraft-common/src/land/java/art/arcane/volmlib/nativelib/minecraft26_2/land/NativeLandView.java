package art.arcane.volmlib.nativelib.minecraft26_2.land;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.attribute.EnvironmentAttributeReader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.LevelTickAccess;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The world as the features of one land know it, with that land's heights, bottom, sea and biomes. Ground of another owner
 * shows as a block that nothing can grow on or replace, so only leaves and other parts in the air cross the border.
 */
public abstract class NativeLandView implements WorldGenLevel {
    private static final BlockState WALL = Blocks.END_PORTAL.defaultBlockState();

    private final NativeLandFrame frame;
    private final WorldGenLevel world;
    private final boolean rigid;
    private final LevelTickAccess<Block> blockTicks;
    private final LevelTickAccess<Fluid> fluidTicks;
    private final BlockPos.MutableBlockPos read = new BlockPos.MutableBlockPos();
    private final Map<Long, NativeLandChunk> chunks = new HashMap<>();
    private LevelChunkSection emptySection;
    private int shift;

    /** @param rigid whether everything moves alike, which keeps a tree in one piece, or each column on its own */
    NativeLandView(NativeLandFrame frame, boolean rigid) {
        this.frame = frame;
        this.world = frame.world();
        this.rigid = rigid;
        this.blockTicks = new NativeLandTicks<>(this, world.getBlockTicks());
        this.fluidTicks = new NativeLandTicks<>(this, world.getFluidTicks());
    }

    /** Moves everything like the block at the origin from now on. */
    final void follow(BlockPos origin) {
        shift = frame.worldY(origin.getX(), origin.getY(), origin.getZ()) - origin.getY();
    }

    private int worldY(int x, int y, int z) {
        return rigid ? y + shift : frame.worldY(x, y, z);
    }

    final BlockPos inWorld(BlockPos position) {
        return new BlockPos(position.getX(), worldY(position.getX(), position.getY(), position.getZ()), position.getZ());
    }

    private int movedY(double x, double y, double z) {
        BlockPos position = BlockPos.containing(x, y, z);
        return worldY(position.getX(), position.getY(), position.getZ()) - position.getY();
    }

    final BlockState block(int x, int y, int z) {
        if (isOutsideBuildHeight(y)) {
            return Blocks.VOID_AIR.defaultBlockState();
        }
        BlockState state = world.getBlockState(read.set(x, worldY(x, y, z), z));
        return frame.owns(x, z) || isOpen(state) ? state : WALL;
    }

    private static boolean isOpen(BlockState state) {
        return state.isAir() || state.is(BlockTags.LEAVES) || state.canBeReplaced() && state.getFluidState().isEmpty();
    }

    final BlockState setInSection(int x, int y, int z, BlockState state, boolean checkThreading) {
        int worldY = worldY(x, y, z);
        if (world.isOutsideBuildHeight(worldY)) {
            return Blocks.AIR.defaultBlockState();
        }
        return world.getChunk(x >> 4, z >> 4).getSection(world.getSectionIndex(worldY)).setBlockState(x & 15, worldY & 15, z & 15, state, checkThreading);
    }

    final LevelChunkSection emptySection() {
        if (emptySection == null) {
            emptySection = NativeLandWorld.emptySection(world);
        }
        return emptySection;
    }

    final Holder<Biome> cell(int cellX, int cellY, int cellZ) {
        return frame.cell(cellX, cellY, cellZ);
    }

    private boolean canChange(BlockPos position) {
        return !isOutsideBuildHeight(position) && !world.isOutsideBuildHeight(inWorld(position))
                && (frame.owns(position.getX(), position.getZ()) || getBlockState(position) != WALL);
    }

    /** An entity is saved while it is added, so it stands at its height of the world only for that long. */
    final boolean addMoved(Entity entity, Predicate<Entity> add) {
        if (entity.isPassenger()) {
            return add.test(entity);
        }
        int moved = movedY(entity.getX(), entity.getY(), entity.getZ());
        move(entity, moved);
        try {
            return add.test(entity);
        } finally {
            move(entity, -moved);
        }
    }

    private static void move(Entity root, int blocks) {
        for (Entity entity : root.getSelfAndPassengers().toList()) {
            entity.setPos(entity.getX(), entity.getY() + blocks, entity.getZ());
            if (entity instanceof EndCrystal crystal && crystal.getBeamTarget() != null) {
                crystal.setBeamTarget(crystal.getBeamTarget().above(blocks));
            }
        }
    }

    @Override
    public int getMinY() {
        return frame.minimumY();
    }

    @Override
    public int getHeight() {
        return frame.height();
    }

    @Override
    public int getSeaLevel() {
        return frame.seaLevel();
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        int first = world.getHeight(type, x, z);
        if (first <= world.getMinY()) {
            return getMinY();
        }
        int top = rigid ? first - 1 - shift : frame.ownY(x, first - 1, z);
        return Math.clamp(top + 1, getMinY(), getMinY() + getHeight());
    }

    @Override
    public BlockPos getHeightmapPos(Heightmap.Types type, BlockPos position) {
        return new BlockPos(position.getX(), getHeight(type, position.getX(), position.getZ()), position.getZ());
    }

    // The region answers this one from its own heightmaps.
    public boolean anyHeightMatches(Heightmap.Types type, int minX, int minZ, int maxX, int maxZ, int minY, int maxY) {
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                int height = getHeight(type, x, z);
                if (height >= minY && height <= maxY) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public BlockState getBlockState(BlockPos position) {
        return block(position.getX(), position.getY(), position.getZ());
    }

    @Override
    public FluidState getFluidState(BlockPos position) {
        return getBlockState(position).getFluidState();
    }

    public BlockState getBlockStateIfLoaded(BlockPos position) {
        return hasChunk(position.getX() >> 4, position.getZ() >> 4) ? getBlockState(position) : null;
    }

    public FluidState getFluidIfLoaded(BlockPos position) {
        BlockState state = getBlockStateIfLoaded(position);
        return state == null ? null : state.getFluidState();
    }

    @Override
    public boolean isStateAtPosition(BlockPos position, Predicate<BlockState> predicate) {
        return predicate.test(getBlockState(position));
    }

    @Override
    public boolean isFluidAtPosition(BlockPos position, Predicate<FluidState> predicate) {
        return predicate.test(getFluidState(position));
    }

    @Override
    public BlockEntity getBlockEntity(BlockPos position) {
        return world.getBlockEntity(inWorld(position));
    }

    @Override
    public <T extends BlockEntity> Optional<T> getBlockEntity(BlockPos position, BlockEntityType<T> type) {
        return world.getBlockEntity(inWorld(position), type);
    }

    @Override
    public boolean ensureCanWrite(BlockPos position) {
        return world.ensureCanWrite(inWorld(position));
    }

    /** A region reports a block above or below the world as set, and features count on it. */
    @Override
    public boolean setBlock(BlockPos position, BlockState state, int flags, int limit) {
        return canChange(position) ? world.setBlock(inWorld(position), state, flags, limit)
                : frame.owns(position.getX(), position.getZ()) && ensureCanWrite(position);
    }

    @Override
    public boolean removeBlock(BlockPos position, boolean moved) {
        return canChange(position) && world.removeBlock(inWorld(position), moved);
    }

    @Override
    public boolean destroyBlock(BlockPos position, boolean drop, Entity source, int limit) {
        return canChange(position) && world.destroyBlock(inWorld(position), drop, source, limit);
    }

    @Override
    public boolean addFreshEntity(Entity entity) {
        return addMoved(entity, world::addFreshEntity);
    }

    @Override
    public ChunkAccess getChunk(int chunkX, int chunkZ) {
        return show(world.getChunk(chunkX, chunkZ));
    }

    @Override
    public ChunkAccess getChunk(int chunkX, int chunkZ, ChunkStatus status, boolean create) {
        return show(world.getChunk(chunkX, chunkZ, status, create));
    }

    public ChunkAccess getChunkIfLoadedImmediately(int chunkX, int chunkZ) {
        return hasChunk(chunkX, chunkZ) ? getChunk(chunkX, chunkZ) : null;
    }

    @Override
    public BlockGetter getChunkForCollisions(int chunkX, int chunkZ) {
        return getChunk(chunkX, chunkZ);
    }

    private ChunkAccess show(ChunkAccess chunk) {
        if (chunk == null) {
            return null;
        }
        long key = (long) chunk.getPos().getMinBlockX() << 32 | chunk.getPos().getMinBlockZ() & 0xFFFFFFFFL;
        NativeLandChunk shown = chunks.get(key);
        if (shown == null || shown.world() != chunk) {
            shown = new NativeLandChunk(this, chunk);
            chunks.put(key, shown);
        }
        return shown;
    }

    @Override
    public boolean hasChunk(int chunkX, int chunkZ) {
        return world.hasChunk(chunkX, chunkZ);
    }

    @Override
    public Holder<Biome> getBiome(BlockPos position) {
        return frame.biome(position);
    }

    // Newer games ask for the biome of a block, older ones for that of a cell.
    public Holder<Biome> getBiome(int x, int y, int z) {
        return frame.biome(new BlockPos(x, y, z));
    }

    public Holder<Biome> getUncachedBiome(int x, int y, int z) {
        return getBiome(x, y, z);
    }

    public Holder<Biome> getNoiseBiome(int cellX, int cellY, int cellZ) {
        return cell(cellX, cellY, cellZ);
    }

    public Holder<Biome> getUncachedNoiseBiome(int cellX, int cellY, int cellZ) {
        return cell(cellX, cellY, cellZ);
    }

    @Override
    public LevelTickAccess<Block> getBlockTicks() {
        return blockTicks;
    }

    @Override
    public LevelTickAccess<Fluid> getFluidTicks() {
        return fluidTicks;
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos position) {
        return world.getBrightness(layer, inWorld(position));
    }

    @Override
    public int getRawBrightness(BlockPos position, int darkening) {
        return world.getRawBrightness(inWorld(position), darkening);
    }

    @Override
    public boolean canSeeSky(BlockPos position) {
        return world.canSeeSky(inWorld(position));
    }

    @Override
    public DifficultyInstance getCurrentDifficultyAt(BlockPos position) {
        return world.getCurrentDifficultyAt(inWorld(position));
    }

    @Override
    public void updateNeighborsAt(BlockPos position, Block block) {
        world.updateNeighborsAt(inWorld(position), block);
    }

    @Override
    public void neighborShapeChanged(Direction direction, BlockPos position, BlockPos neighbour, BlockState state, int flags, int limit) {
        world.neighborShapeChanged(direction, inWorld(position), inWorld(neighbour), state, flags, limit);
    }

    @Override
    public void playSound(Entity source, BlockPos position, SoundEvent sound, SoundSource category, float volume, float pitch) {
        world.playSound(source, inWorld(position), sound, category, volume, pitch);
    }

    @Override
    public void addParticle(ParticleOptions particle, double x, double y, double z, double speedX, double speedY, double speedZ) {
        world.addParticle(particle, x, y + movedY(x, y, z), z, speedX, speedY, speedZ);
    }

    @Override
    public void levelEvent(Entity source, int type, BlockPos position, int data) {
        world.levelEvent(source, type, inWorld(position), data);
    }

    @Override
    public void gameEvent(Holder<GameEvent> event, Vec3 position, GameEvent.Context context) {
        world.gameEvent(event, position.add(0.0D, movedY(position.x(), position.y(), position.z()), 0.0D), context);
    }

    @Override
    public List<Entity> getEntities(Entity except, AABB area, Predicate<? super Entity> predicate) {
        return world.getEntities(except, inWorld(area), predicate);
    }

    @Override
    public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> type, AABB area, Predicate<? super T> predicate) {
        return world.getEntities(type, inWorld(area), predicate);
    }

    private AABB inWorld(AABB area) {
        return area.move(0.0D, movedY((area.minX + area.maxX) / 2.0D, area.minY, (area.minZ + area.maxZ) / 2.0D), 0.0D);
    }

    @Override
    public List<? extends Player> players() {
        return world.players();
    }

    @Override
    public long getSeed() {
        return world.getSeed();
    }

    @Override
    public void setCurrentlyGenerating(Supplier<String> description) {
        world.setCurrentlyGenerating(description);
    }

    @Override
    public ServerLevel getLevel() {
        return world.getLevel();
    }

    @Override
    public MinecraftServer getServer() {
        return world.getServer();
    }

    @Override
    public ChunkSource getChunkSource() {
        return world.getChunkSource();
    }

    @Override
    public LevelData getLevelData() {
        return world.getLevelData();
    }

    @Override
    public RandomSource getRandom() {
        return world.getRandom();
    }

    @Override
    public long nextSubTickCount() {
        return world.nextSubTickCount();
    }

    @Override
    public int getSkyDarken() {
        return world.getSkyDarken();
    }

    @Override
    public boolean isClientSide() {
        return world.isClientSide();
    }

    @Override
    public DimensionType dimensionType() {
        return world.dimensionType();
    }

    @Override
    public RegistryAccess registryAccess() {
        return world.registryAccess();
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return world.enabledFeatures();
    }

    @Override
    public EnvironmentAttributeReader environmentAttributes() {
        return world.environmentAttributes();
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return world.getLightEngine();
    }

    @Override
    public WorldBorder getWorldBorder() {
        return world.getWorldBorder();
    }
}
