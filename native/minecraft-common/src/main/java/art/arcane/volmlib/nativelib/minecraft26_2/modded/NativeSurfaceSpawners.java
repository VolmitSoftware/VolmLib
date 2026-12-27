package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.VillageSiege;
import net.minecraft.world.entity.npc.CatSpawner;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTraderSpawner;
import net.minecraft.world.level.CustomSpawner;
import net.minecraft.world.level.levelgen.PatrolSpawner;
import net.minecraft.world.level.levelgen.PhantomSpawner;

import java.util.List;

/** The spawners the game gives its overworld: phantoms, patrols, village cats, sieges and the wandering trader. */
final class NativeSurfaceSpawners {
    private NativeSurfaceSpawners() {
    }

    static List<CustomSpawner> create() {
        return List.of(new PhantomSpawner(), new PatrolSpawner(), new CatSpawner(), new VillageSiege(), new Trader());
    }

    // The trader keeps its delay in the level's own data, which exists only once the level does.
    private static final class Trader implements CustomSpawner {
        private WanderingTraderSpawner spawner;

        @Override
        public void tick(ServerLevel level, boolean spawnEnemies) {
            if (spawner == null) {
                spawner = new WanderingTraderSpawner(level.getDataStorage());
            }
            spawner.tick(level, spawnEnemies);
        }
    }
}
