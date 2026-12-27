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

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Copies the pieces in a chunk and makes the copies forget the chests, spawners and mobs they place only once. */
final class NativeStructureReplay {
    private static final Map<StructurePieceType, List<String>> PLACED = Map.of(
            StructurePieceType.DESERT_PYRAMID_PIECE,
            List.of("hasPlacedChest0", "hasPlacedChest1", "hasPlacedChest2", "hasPlacedChest3"),
            StructurePieceType.JUNGLE_PYRAMID_PIECE,
            List.of("placedMainChest", "placedHiddenChest", "placedTrap1", "placedTrap2"),
            StructurePieceType.SWAMPLAND_HUT, List.of("Witch", "Cat"),
            StructurePieceType.MINE_SHAFT_CORRIDOR, List.of("hps"),
            StructurePieceType.STRONGHOLD_CHEST_CORRIDOR, List.of("Chest"),
            StructurePieceType.STRONGHOLD_PORTAL_ROOM, List.of("Mob"),
            StructurePieceType.NETHER_FORTRESS_MONSTER_THRONE, List.of("Mob"));
    private static final Set<StructurePieceType> CHEST_TURNS = Set.of(
            StructurePieceType.NETHER_FORTRESS_CASTLE_SMALL_CORRIDOR_LEFT_TURN,
            StructurePieceType.NETHER_FORTRESS_CASTLE_SMALL_CORRIDOR_RIGHT_TURN);

    private final StructurePieceSerializationContext context;
    private final ChunkPos chunk;
    private final Function<BlockPos, BlockState> previous;

    /** The function gives the block a position had before the regeneration, or null where nothing is loaded. */
    NativeStructureReplay(StructurePieceSerializationContext context, ChunkPos chunk,
                          Function<BlockPos, BlockState> previous) {
        this.context = context;
        this.chunk = chunk;
        this.previous = previous;
    }

    StructureStart unplaced(StructureStart start) {
        List<StructurePiece> pieces = new ArrayList<>(start.getPieces());
        boolean changed = false;
        for (int index = 0; index < pieces.size(); index++) {
            StructurePiece piece = pieces.get(index);
            // A piece changes while it is placed, and another thread may be placing it in the next chunk. Jigsaw pieces do not.
            if (piece instanceof PoolElementStructurePiece || !piece.getBoundingBox().intersects(
                    chunk.getMinBlockX(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), chunk.getMaxBlockZ())) {
                continue;
            }
            pieces.set(index, unplaced(piece));
            changed = true;
        }
        return changed ? new StructureStart(start.getStructure(), start.getChunkPos(), start.getReferences(),
                new PiecesContainer(pieces)) : start;
    }

    private StructurePiece unplaced(StructurePiece piece) {
        StructurePieceType type = piece.getType();
        BoundingBox box = piece.getBoundingBox();
        CompoundTag tag = piece.createTag(context);
        if (CHEST_TURNS.contains(type)) {
            // A turn only stores whether its chest is still missing, so the old chest is what tells it had one.
            if (held(box, Blocks.CHEST, true)) {
                tag.putBoolean("Chest", true);
            }
        } else if (type != StructurePieceType.MINE_SHAFT_CORRIDOR
                // A corridor has one spawner, in whichever of its chunks came first.
                || held(box, Blocks.SPAWNER, true) || !held(box, Blocks.SPAWNER, false)) {
            PLACED.getOrDefault(type, List.of()).forEach(tag::remove);
        }
        return type.load(context, tag);
    }

    private boolean held(BoundingBox box, Block block, boolean inChunk) {
        for (BlockPos position : BlockPos.betweenClosed(
                box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            boolean inside = position.getX() >= chunk.getMinBlockX() && position.getX() <= chunk.getMaxBlockX()
                    && position.getZ() >= chunk.getMinBlockZ() && position.getZ() <= chunk.getMaxBlockZ();
            if (inside != inChunk) {
                continue;
            }
            BlockState state = previous.apply(position);
            if (state != null && state.is(block)) {
                return true;
            }
        }
        return false;
    }
}
