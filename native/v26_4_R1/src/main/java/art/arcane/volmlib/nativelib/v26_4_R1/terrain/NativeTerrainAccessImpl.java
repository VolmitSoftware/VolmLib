package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import art.arcane.volmlib.nativelib.terrain.BukkitTerrainBuffer;
import art.arcane.volmlib.nativelib.terrain.NativeSectionVolume;
import art.arcane.volmlib.nativelib.terrain.NativeTerrainAccess;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.bukkit.Chunk;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.generator.CraftChunkData;
import org.bukkit.generator.ChunkGenerator.ChunkData;

public class NativeTerrainAccessImpl extends NativeBiomeAccessImpl implements NativeTerrainAccess {
    private static final Logger LOG = Logger.getLogger("VolmLib-Native");

    @Override
    public boolean applyChunkBlocks(Chunk bukkitChunk, BukkitTerrainBuffer data) {
        if (!(data.getChunkData() instanceof CraftChunkData chunkData)) {
            return false;
        }

        try {
            ServerLevel level = ((CraftWorld) bukkitChunk.getWorld()).getHandle();
            LevelChunk chunk = level.getChunk(bukkitChunk.getX(), bukkitChunk.getZ());
            ChunkAccess source = chunkData.getHandle();
            removeBlockEntities(chunk);

            int minY = level.getMinY();
            int baseX = chunk.getPos().getMinBlockX();
            int baseZ = chunk.getPos().getMinBlockZ();
            for (int i = 0; i < chunk.getSectionsCount(); i++) {
                LevelChunkSection target = chunk.getSection(i);
                LevelChunkSection from = source.getSection(i);
                if (from.hasOnlyAir() && target.hasOnlyAir()) {
                    continue;
                }

                int sectionBaseY = minY + (i << 4);
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            BlockState state = from.getBlockState(x, y, z);
                            target.setBlockState(x, y, z, state, false);
                            if (state.hasBlockEntity() && state.getBlock() instanceof EntityBlock entityBlock) {
                                BlockPos pos = new BlockPos(baseX + x, sectionBaseY + y, baseZ + z);
                                BlockEntity entity = entityBlock.newBlockEntity(pos, state);
                                if (entity != null) {
                                    chunk.setBlockEntity(entity);
                                }
                            }
                        }
                    }
                }
            }

            finishChunkRewrite(level, chunk);
            return true;
        } catch (Throwable e) {
            LOG.log(Level.SEVERE, "Native terrain write failed", e);
            return false;
        }
    }

    @Override
    public boolean applyChunkDataBlocks(ChunkData chunkData, NativeSectionVolume data) {
        if (!(chunkData instanceof CraftChunkData craftChunkData)) {
            return false;
        }

        try {
            ChunkAccess access = craftChunkData.getHandle();
            int minY = craftChunkData.getMinHeight();
            int height = craftChunkData.getMaxHeight() - minY;
            int accessMinY = access.getMinY();
            int accessMaxY = accessMinY + access.getHeight();
            int yStart = Math.max(0, accessMinY - minY);
            int yEnd = Math.min(height, accessMaxY - minY);
            return new ChunkDataSectionWriter(access, data, minY).write(yStart, yEnd);
        } catch (Throwable e) {
            LOG.log(Level.SEVERE, "Native terrain write failed", e);
            return false;
        }
    }

}
