package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;

/** The two views of one chunk's features: a search for places sees each column at its own height, a feature moves in one piece. */
final class NativeLandViews {
    private final NativeLandFrame frame;
    private final NativeLandView columns;
    private final NativeLandView rigid;

    NativeLandViews(NativeLandFrame frame) {
        this.frame = frame;
        this.columns = new NativeLandWorld(frame, false);
        this.rigid = new NativeLandWorld(frame, true);
    }

    /** The views of Iris' own ground around a chunk, or null while no land is near. */
    static NativeLandViews besideLand(NativeLandPolicy<?> land, WorldGenLevel level, ChunkPos center) {
        return land == null || !isNear(land, center) ? null
                : new NativeLandViews(NativeLandFrame.ofIris(level, land, NativeLandBiomes.none(level.registryAccess().lookupOrThrow(Registries.BIOME)),
                center.x(), center.z()));
    }

    private static boolean isNear(NativeLandPolicy<?> land, ChunkPos center) {
        for (int chunkX = center.x() - 1; chunkX <= center.x() + 1; chunkX++) {
            for (int chunkZ = center.z() - 1; chunkZ <= center.z() + 1; chunkZ++) {
                if (land.lands(chunkX, chunkZ).length > 0) {
                    return true;
                }
            }
        }
        return false;
    }

    NativeLandView columns() {
        return columns;
    }

    /** Where the search for every place starts. */
    BlockPos corner() {
        return frame.corner();
    }

    /** Null in a column of another owner. */
    NativeLandView at(BlockPos place) {
        if (!frame.owns(place.getX(), place.getZ()) && !frame.isCorner(place)) {
            return null;
        }
        // What starts at the bottom looks for its ground itself, in every column, as snow and ice do.
        if (place.getY() == frame.minimumY()) {
            return columns;
        }
        rigid.follow(place);
        return rigid;
    }
}
