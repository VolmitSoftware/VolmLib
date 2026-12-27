/*
 * Iris is a World Generator for Minecraft Servers
 * Copyright (c) 2026 Arcane Arts (Volmit Software)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeStandIns;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeSavedChunk;
import art.arcane.volmlib.nativelib.terrain.NativeWorld;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

public final class NativeChunkRegeneration {
    private final ServerLevel level;

    public NativeChunkRegeneration(NativeWorld world) {
        level = (ServerLevel) world.nativeHandle();
    }

    /** Loads a finished chunk and keeps it until it is closed. Works on any thread. */
    public NativeSavedChunk hold(int chunkX, int chunkZ) {
        return new NativeSavedChunk(level, chunkX, chunkZ);
    }

    /** Reads what stands in a chunk that is held. Works on any thread and never lets the one of the server wait. */
    public CompletableFuture<NativeRegenerationRegion> open(int chunkX, int chunkZ) {
        return CompletableFuture.supplyAsync(() -> NativeRegenerationRegion.origins(level.getChunk(chunkX, chunkZ)), level.getServer())
                // On the thread of the server the game would wait for the chunks here.
                .thenComposeAsync(this::loadStarts)
                .thenApplyAsync(origins -> NativeRegenerationRegion.open(level, level.getChunk(chunkX, chunkZ), origins), level.getServer());
    }

    private CompletableFuture<List<ChunkAccess>> loadStarts(Set<ChunkPos> origins) {
        List<CompletableFuture<ChunkAccess>> starts = origins.stream().map(origin -> level.getChunkSource()
                .getChunkFuture(origin.x(), origin.z(), ChunkStatus.STRUCTURE_STARTS, true)
                .thenApply(loaded -> loaded.orElseThrow(() -> new IllegalStateException("Missing structures of chunk " + origin)))).toList();
        return CompletableFuture.allOf(starts.toArray(CompletableFuture[]::new))
                .thenApply(ignored -> starts.stream().map(CompletableFuture::join).toList());
    }

    /** Puts the filled region in the place of the finished chunk. The mantle is installed before anything reads it. */
    public void apply(NativeRegenerationRegion region, Runnable install, Runnable update) {
        ChunkPos pos = region.chunk().getPos();
        LevelChunk chunk = level.getChunk(pos.x(), pos.z());
        List<Entity> previousEntities = entities(pos);
        for (BlockPos blockEntityPos : new ArrayList<>(chunk.getBlockEntities().keySet())) {
            chunk.removeBlockEntity(blockEntityPos);
        }

        List<BlockPos> lightChecks = replaceSections(chunk, region.chunk());
        NativeStandIns.copy(region.chunk(), chunk);
        install.run();
        region.commitBlockEntities(chunk);
        update.run();

        Heightmap.primeHeightmaps(chunk, ChunkStatus.FINAL_HEIGHTMAPS);
        updateLight(chunk, lightChecks);
        previousEntities.forEach(Entity::discard);
        region.commitEntities();
        region.commitUpdates(chunk);
        chunk.markUnsaved();

        for (ServerPlayer tracking : level.getChunkSource().chunkMap.getPlayers(pos, false)) {
            tracking.connection.chunkSender.dropChunk(tracking, pos);
            tracking.connection.chunkSender.markChunkPendingToSend(chunk);
        }
    }

    /** Writes into the sections the chunk has, which other mods may watch, and returns where the light has to be checked. */
    private List<BlockPos> replaceSections(LevelChunk chunk, ChunkAccess replacement) {
        List<BlockPos> lightChecks = new ArrayList<>();
        copyBiomes(replacement, chunk);
        for (int i = 0; i < chunk.getSectionsCount(); i++) {
            LevelChunkSection section = chunk.getSection(i);
            LevelChunkSection source = replacement.getSection(i);
            if (section.hasOnlyAir() && source.hasOnlyAir()) {
                continue;
            }
            section.acquire();
            try {
                visit(chunk, i, (position, x, y, z) -> {
                    BlockState current = source.getBlockState(x, y, z);
                    BlockState previous = section.setBlockState(x, y, z, current, false);
                    if (previous == current) {
                        return;
                    }
                    updatePoi(level, position, previous, current);
                    if (LightEngine.hasDifferentLightProperties(previous, current)) {
                        lightChecks.add(position.immutable());
                    }
                });
            } finally {
                section.release();
            }
        }
        return lightChecks;
    }

    static void copyBiomes(ChunkAccess from, ChunkAccess to) {
        FriendlyByteBuf biomes = new FriendlyByteBuf(Unpooled.buffer());
        for (int i = 0; i < to.getSectionsCount(); i++) {
            from.getSection(i).getBiomes().write(biomes.clear());
            to.getSection(i).readBiomes(biomes);
        }
    }

    /** Tells the level which workstations, beds and other points of interest came and went with the blocks. */
    public static void updatePois(ServerLevel level, LevelChunk chunk, LevelChunkSection[] previousSections) {
        for (int i = 0; i < previousSections.length; i++) {
            LevelChunkSection previous = previousSections[i];
            LevelChunkSection current = chunk.getSection(i);
            visit(chunk, i, (position, x, y, z) ->
                    updatePoi(level, position, previous.getBlockState(x, y, z), current.getBlockState(x, y, z)));
        }
    }

    private static void updatePoi(ServerLevel level, BlockPos position, BlockState previous, BlockState current) {
        if (previous != current && (PoiTypes.hasPoi(previous) || PoiTypes.hasPoi(current))) {
            level.updatePOIOnBlockStateChange(position.immutable(), previous, current);
        }
    }

    private void updateLight(LevelChunk chunk, List<BlockPos> checks) {
        ThreadedLevelLightEngine lightEngine = (ThreadedLevelLightEngine) level.getChunkSource().getLightEngine();
        chunk.initializeLightSources();
        for (int i = 0; i < chunk.getSectionsCount(); i++) {
            lightEngine.updateSectionStatus(SectionPos.of(chunk.getPos(), chunk.getSectionYFromSectionIndex(i)),
                    chunk.getSection(i).hasOnlyAir());
        }
        checks.forEach(lightEngine::checkBlock);
    }

    private static void visit(LevelChunk chunk, int sectionIndex, BlockVisitor visitor) {
        ChunkPos pos = chunk.getPos();
        int baseY = chunk.getSectionYFromSectionIndex(sectionIndex) << 4;
        BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    visitor.visit(position.set(pos.getMinBlockX() + x, baseY + y, pos.getMinBlockZ() + z), x, y, z);
                }
            }
        }
    }

    private List<Entity> entities(ChunkPos pos) {
        AABB box = new AABB(pos.getMinBlockX(), level.getMinY(), pos.getMinBlockZ(),
                pos.getMaxBlockX() + 1, level.getMaxY() + 1, pos.getMaxBlockZ() + 1);
        // The level also gives what stands in the next chunk and only reaches into this one.
        return level.getEntities((Entity) null, box, (Entity e) -> !(e instanceof ServerPlayer) && e.chunkPosition().equals(pos));
    }

    @FunctionalInterface
    private interface BlockVisitor {
        void visit(BlockPos position, int x, int y, int z);
    }
}
