package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.ticks.ProtoChunkTicks;

import java.util.Map;

/** A chunk of finished terrain that the level does not know. */
public final class NativePrivateChunk extends ProtoChunk {
    private final ProtoChunkTicks<Block> pendingBlockTicks;
    private final ProtoChunkTicks<Fluid> pendingFluidTicks;

    /** @param sections the blocks and biomes, or null for an empty chunk */
    public NativePrivateChunk(ServerLevel level, ChunkPos position, LevelChunkSection[] sections) {
        this(level, position, sections, new ProtoChunkTicks<>(), new ProtoChunkTicks<>());
    }

    private NativePrivateChunk(ServerLevel level, ChunkPos position, LevelChunkSection[] sections,
                               ProtoChunkTicks<Block> blockTicks, ProtoChunkTicks<Fluid> fluidTicks) {
        super(position, UpgradeData.EMPTY, sections, blockTicks, fluidTicks, level, level.palettedContainerFactory(), null);
        this.pendingBlockTicks = blockTicks;
        this.pendingFluidTicks = fluidTicks;
        setPersistedStatus(ChunkStatus.FEATURES.getParent());
    }

    /** Copies blocks, biomes and heights. */
    public static NativePrivateChunk copyOf(ServerLevel level, ChunkAccess source) {
        LevelChunkSection[] sections = source.getSections().clone();
        for (int index = 0; index < sections.length; index++) {
            LevelChunkSection section = sections[index];
            sections[index] = section.copy();
        }
        NativePrivateChunk copy = new NativePrivateChunk(level, source.getPos(), sections);
        for (Map.Entry<Heightmap.Types, Heightmap> heights : source.getHeightmaps()) {
            copy.setHeightmap(heights.getKey(), heights.getValue().getRawData());
        }
        return copy;
    }

    public ProtoChunkTicks<Block> pendingBlockTicks() {
        return pendingBlockTicks;
    }

    public ProtoChunkTicks<Fluid> pendingFluidTicks() {
        return pendingFluidTicks;
    }

    /** Never names the replaced block: the region would register workstations in the world that still has the old chunk. */
    @Override
    public BlockState setBlockState(BlockPos position, BlockState state, int flags) {
        BlockState replaced = super.setBlockState(position, state, flags);
        if (replaced != null && replaced.hasBlockEntity() && replaced.getBlock() != state.getBlock()) {
            removeBlockEntity(position);
        }
        return null;
    }
}
