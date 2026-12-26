package art.arcane.volmlib.nativelib.minecraft26_2.land;

import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.shorts.ShortArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.ticks.ProtoChunkTicks;
import net.minecraft.world.ticks.TickContainerAccess;

import java.util.Map;

/** One chunk of the world at the heights of a view. It keeps nothing itself. */
final class NativeLandChunk extends ProtoChunk {
    private final NativeLandView view;
    private final ChunkAccess world;

    NativeLandChunk(NativeLandView view, ChunkAccess world) {
        super(world.getPos(), UpgradeData.EMPTY, sections(view), new ProtoChunkTicks<>(), new ProtoChunkTicks<>(), view, null, null);
        this.view = view;
        this.world = world;
        for (int index = 0; index < sections.length; index++) {
            ((NativeLandSection) sections[index]).show(view, world.getPos().getMinBlockX(), view.getMinY() + (index << 4), world.getPos().getMinBlockZ());
        }
    }

    private static LevelChunkSection[] sections(NativeLandView view) {
        LevelChunkSection[] sections = new LevelChunkSection[view.getSectionsCount()];
        for (int index = 0; index < sections.length; index++) {
            sections[index] = new NativeLandSection(view.emptySection());
        }
        return sections;
    }

    ChunkAccess world() {
        return world;
    }

    private BlockPos here(BlockPos position) {
        return new BlockPos((getPos().getMinBlockX()) + (position.getX() & 15), position.getY(), getPos().getMinBlockZ() + (position.getZ() & 15));
    }

    @Override
    public BlockState getBlockState(BlockPos position) {
        return getBlockState(position.getX(), position.getY(), position.getZ());
    }

    // Servers on Paper read blocks through this one and the next two.
    public BlockState getBlockState(int x, int y, int z) {
        return view.block(getPos().getMinBlockX() + (x & 15), y, getPos().getMinBlockZ() + (z & 15));
    }

    public BlockState moonrise$getBlock(int x, int y, int z) {
        return getBlockState(x, y, z);
    }

    public FluidState moonrise$getFluid(int x, int y, int z) {
        return getBlockState(x, y, z).getFluidState();
    }

    @Override
    public FluidState getFluidState(BlockPos position) {
        return getBlockState(position).getFluidState();
    }

    @Override
    public BlockState setBlockState(BlockPos position, BlockState state, int flags) {
        return isOutsideBuildHeight(position) ? Blocks.VOID_AIR.defaultBlockState()
                : world.setBlockState(view.inWorld(here(position)), state, flags);
    }

    @Override
    public BlockEntity getBlockEntity(BlockPos position) {
        return world.getBlockEntity(view.inWorld(position));
    }

    /** A block entity knows its own place, which is one of the world. */
    @Override
    public void setBlockEntity(BlockEntity blockEntity) {
        world.setBlockEntity(blockEntity);
    }

    @Override
    public void removeBlockEntity(BlockPos position) {
        world.removeBlockEntity(view.inWorld(position));
    }

    @Override
    public void setBlockEntityNbt(CompoundTag tag) {
        BlockPos position = view.inWorld(BlockEntity.getPosFromTag(getPos(), tag));
        CompoundTag moved = tag.copy();
        moved.putInt("y", position.getY());
        world.setBlockEntityNbt(moved);
    }

    @Override
    public CompoundTag getBlockEntityNbt(BlockPos position) {
        return world.getBlockEntityNbt(view.inWorld(position));
    }

    @Override
    public CompoundTag getBlockEntityNbtForSaving(BlockPos position, HolderLookup.Provider registries) {
        return world.getBlockEntityNbtForSaving(view.inWorld(position), registries);
    }

    @Override
    public void addEntity(Entity entity) {
        view.addMoved(entity, moved -> {
            world.addEntity(moved);
            return true;
        });
    }

    public void markPosForPostProcessing(BlockPos position) {
        BlockPos place = view.inWorld(here(position));
        if (!world.isOutsideBuildHeight(place)) {
            world.addPackedPostProcess(ShortArrayList.of(packOffsetCoordinates(place)), world.getSectionIndex(place.getY()));
        }
    }

    // The name in older games.
    public void markPosForPostprocessing(BlockPos position) {
        markPosForPostProcessing(position);
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        return view.getHeight(type, getPos().getMinBlockX() + (x & 15), getPos().getMinBlockZ() + (z & 15)) - 1;
    }

    public Heightmap getHeightmap(Heightmap.Types type) {
        return new Heights(type);
    }

    @Override
    public Heightmap getOrCreateHeightmapUnprimed(Heightmap.Types type) {
        return new Heights(type);
    }

    @Override
    public boolean hasPrimedHeightmap(Heightmap.Types type) {
        return world.hasPrimedHeightmap(type);
    }

    @Override
    public TickContainerAccess<Block> getBlockTicks() {
        return new NativeLandTicks<>(view, world.getBlockTicks());
    }

    @Override
    public TickContainerAccess<Fluid> getFluidTicks() {
        return new NativeLandTicks<>(view, world.getFluidTicks());
    }

    @Override
    public ChunkStatus getPersistedStatus() {
        return world.getPersistedStatus();
    }

    @Override
    public boolean isLightCorrect() {
        return world.isLightCorrect();
    }

    @Override
    public Map<Structure, StructureStart> getAllStarts() {
        return world.getAllStarts();
    }

    @Override
    public StructureStart getStartForStructure(Structure structure) {
        return world.getStartForStructure(structure);
    }

    @Override
    public Map<Structure, LongSet> getAllReferences() {
        return world.getAllReferences();
    }

    @Override
    public LongSet getReferencesForStructure(Structure structure) {
        return world.getReferencesForStructure(structure);
    }

    // Newer games ask for the biome of a block, older ones for that of a cell.
    public Holder<Biome> getBiome(int x, int y, int z) {
        return view.getBiome(new BlockPos(getPos().getMinBlockX() + (x & 15), y, getPos().getMinBlockZ() + (z & 15)));
    }

    public Holder<Biome> getNoiseBiome(int cellX, int cellY, int cellZ) {
        return view.cell(cellX, cellY, cellZ);
    }

    private final class Heights extends Heightmap {
        private final Heightmap.Types type;

        private Heights(Heightmap.Types type) {
            super(NativeLandChunk.this, type);
            this.type = type;
        }

        @Override
        public int getFirstAvailable(int x, int z) {
            return NativeLandChunk.this.getHeight(type, x, z) + 1;
        }

        @Override
        public int getHighestTaken(int x, int z) {
            return getFirstAvailable(x, z) - 1;
        }

        /** The world's own heights follow every block that is set. */
        @Override
        public boolean update(int x, int y, int z, BlockState state) {
            return false;
        }
    }
}
