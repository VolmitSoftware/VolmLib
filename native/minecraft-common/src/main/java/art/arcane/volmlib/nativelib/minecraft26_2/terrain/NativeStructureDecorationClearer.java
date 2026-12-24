package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.material.FluidState;

import java.util.ArrayDeque;
import java.util.List;

/** Removes crystals, spikes and plants whose support went when a structure dug through a finished cave. */
public final class NativeStructureDecorationClearer {
    private NativeStructureDecorationClearer() {
    }

    public static void clearLooseDecorations(WorldGenLevel world, BoundingBox area, List<StructurePiece> pieces) {
        for (StructurePiece piece : pieces) {
            BoundingBox dug = piece.getBoundingBox();
            int minX = Math.max(area.minX(), dug.minX() - 1);
            int minY = Math.max(area.minY(), dug.minY() - 1);
            int minZ = Math.max(area.minZ(), dug.minZ() - 1);
            int maxX = Math.min(area.maxX(), dug.maxX() + 1);
            int maxY = Math.min(area.maxY(), dug.maxY() + 1);
            int maxZ = Math.min(area.maxZ(), dug.maxZ() + 1);
            if (minX > maxX || minY > maxY || minZ > maxZ) {
                continue;
            }
            BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
            for (int y = maxY; y >= minY; y--) {
                for (int z = minZ; z <= maxZ; z++) {
                    for (int x = minX; x <= maxX; x++) {
                        clearFrom(world, area, position.set(x, y, z));
                    }
                }
            }
        }
    }

    /** Follows spikes and vines block by block, because they can reach far out of the dug space. */
    private static void clearFrom(WorldGenLevel world, BoundingBox area, BlockPos start) {
        if (!clear(world, area, start)) {
            return;
        }
        ArrayDeque<BlockPos> cleared = new ArrayDeque<>();
        cleared.add(start.immutable());
        while (!cleared.isEmpty()) {
            BlockPos origin = cleared.remove();
            for (Direction side : Direction.values()) {
                BlockPos neighbour = origin.relative(side);
                if (area.isInside(neighbour) && clear(world, area, neighbour)) {
                    cleared.add(neighbour);
                }
            }
        }
    }

    private static boolean clear(WorldGenLevel world, BoundingBox area, BlockPos position) {
        BlockState state = world.getBlockState(position);
        if (state.isAir() || state.canSurvive(world, position) || !lostSupport(world, area, position, state)) {
            return false;
        }
        FluidState fluid = state.getFluidState();
        return world.setBlock(position, fluid.isEmpty() ? Blocks.CAVE_AIR.defaultBlockState() : fluid.createLegacyBlock(), 2);
    }

    /** A support in the next chunk counts as standing, because that chunk may not have its part of the structure yet. */
    private static boolean lostSupport(WorldGenLevel world, BoundingBox area, BlockPos position, BlockState state) {
        Direction outward = state.getOptionalValue(BlockStateProperties.FACING)
                .or(() -> state.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING))
                .or(() -> state.getOptionalValue(BlockStateProperties.VERTICAL_DIRECTION))
                .orElse(null);
        if (outward == null) {
            return isOpen(world, position.above()) && isOpen(world, position.below());
        }
        BlockPos support = position.relative(outward.getOpposite());
        return area.isInside(support) && isOpen(world, support);
    }

    private static boolean isOpen(WorldGenLevel world, BlockPos position) {
        return world.getBlockState(position).getCollisionShape(world, position).isEmpty();
    }
}
