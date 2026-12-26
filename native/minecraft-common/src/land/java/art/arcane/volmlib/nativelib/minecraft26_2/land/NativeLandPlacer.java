package art.arcane.volmlib.nativelib.minecraft26_2.land;

import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Looks for the places of a feature in the order of the game's {@code FeaturePlacer}, because all of them draw from one random. */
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
        List<PlacementModifier> modifiers = feature.placement();
        if (modifiers.isEmpty()) {
            placeAt(feature, random, origin);
            return;
        }
        List<BlockPos> open = new ArrayList<>(List.of(origin));
        IntList steps = new IntArrayList(new int[]{0});
        List<BlockPos> found = new ArrayList<>();
        while (!open.isEmpty()) {
            BlockPos position = open.removeLast();
            int step = steps.removeInt(steps.size() - 1);
            found.clear();
            modifiers.get(step).modify(context, random, position, found::add);
            if (step + 1 == modifiers.size()) {
                for (BlockPos place : found) {
                    placeAt(feature, random, place);
                }
                continue;
            }
            for (int index = found.size() - 1; index >= 0; index--) {
                open.add(found.get(index));
                steps.add(step + 1);
            }
        }
    }

    private void placeAt(PlacedFeature feature, RandomSource random, BlockPos position) {
        NativeLandView view = views.at(position);
        if (view != null) {
            feature.feature().value().place(view, generator, random, position);
        }
    }
}
