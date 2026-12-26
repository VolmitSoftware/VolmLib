package art.arcane.volmlib.nativelib.minecraft26_2.land;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.material.FluidState;

import java.util.function.Predicate;

/** Sixteen heights of a view's chunk. Ores and block searches use sections and not the world. */
final class NativeLandSection extends LevelChunkSection {
    private NativeLandView view;
    private int minimumX;
    private int minimumY;
    private int minimumZ;

    /** @param empty a section of air, which the game wants to see while it makes this one */
    @SuppressWarnings("unchecked")
    NativeLandSection(LevelChunkSection empty) {
        super(empty.getStates(), (PalettedContainer<Holder<Biome>>) empty.getBiomes());
    }

    void show(NativeLandView view, int minimumX, int minimumY, int minimumZ) {
        this.view = view;
        this.minimumX = minimumX;
        this.minimumY = minimumY;
        this.minimumZ = minimumZ;
    }

    @Override
    public BlockState getBlockState(int x, int y, int z) {
        return view.block(minimumX + x, minimumY + y, minimumZ + z);
    }

    @Override
    public FluidState getFluidState(int x, int y, int z) {
        return getBlockState(x, y, z).getFluidState();
    }

    @Override
    public BlockState setBlockState(int x, int y, int z, BlockState state) {
        return setBlockState(x, y, z, state, true);
    }

    @Override
    public BlockState setBlockState(int x, int y, int z, BlockState state, boolean checkThreading) {
        return view.setInSection(minimumX + x, minimumY + y, minimumZ + z, state, checkThreading);
    }

    // The view belongs to one thread, and so do the real sections while their chunk is decorated.
    @Override
    public void acquire() {
    }

    @Override
    public void release() {
    }

    /** The game counts the blocks of a section while it makes one, before there is a view. */
    @Override
    public boolean maybeHas(Predicate<BlockState> predicate) {
        return view != null;
    }

    @Override
    public boolean hasOnlyAir() {
        for (int block = 0; block < 4096; block++) {
            if (!getBlockState(block & 15, block >> 8, block >> 4 & 15).isAir()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public PalettedContainer<BlockState> getStates() {
        throw unavailable();
    }

    @Override
    public PalettedContainerRO<Holder<Biome>> getBiomes() {
        throw unavailable();
    }

    public Holder<Biome> getBiome(int x, int y, int z) {
        return view.getBiome(new BlockPos(minimumX + x, minimumY + y, minimumZ + z));
    }

    public Holder<Biome> getNoiseBiome(int cellX, int cellY, int cellZ) {
        return view.cell((minimumX >> 2) + cellX, (minimumY >> 2) + cellY, (minimumZ >> 2) + cellZ);
    }

    private static UnsupportedOperationException unavailable() {
        return new UnsupportedOperationException("A section of moved land has no storage of its own");
    }
}
