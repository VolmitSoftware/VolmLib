package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;

import java.util.Optional;
import java.util.stream.Stream;

/** Looks for the places of a feature in the order of the game's {@code PlacedFeature}, because all of them draw from one random. */
public final class NativeLandPlacer {
    private final NativeLandViews views;
    private final ChunkGenerator generator;

    NativeLandPlacer(NativeLandViews views, ChunkGenerator generator) {
        this.views = views;
        this.generator = generator;
    }

    /** Places Iris' own features and keeps them out of land. Null while no land is near. */
    public static NativeLandPlacer besideLand(NativeLandPolicy<?> land, WorldGenLevel level, ChunkPos center, ChunkGenerator generator) {
        NativeLandViews views = NativeLandViews.besideLand(land, level, center);
        return views == null ? null : new NativeLandPlacer(views, generator);
    }

    public void place(PlacedFeature feature, RandomSource random, BlockPos origin) {
        PlacementContext context = new PlacementContext(views.columns(), generator, Optional.of(feature));
        Stream<BlockPos> places = Stream.of(origin);
        for (PlacementModifier modifier : feature.placement()) {
            places = places.flatMap(place -> modifier.getPositions(context, random, place));
        }
        places.forEach(place -> placeAt(feature, random, place));
    }

    private void placeAt(PlacedFeature feature, RandomSource random, BlockPos position) {
        NativeLandView view = views.at(position);
        if (view != null) {
            feature.feature().value().place(view, generator, random, position);
        }
    }
}
