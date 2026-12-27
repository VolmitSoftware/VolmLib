package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import art.arcane.volmlib.nativelib.terrain.NativeDragonCrystal;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.List;

/** The game knows the End by the name of its world, so a generated End under another name has to answer to it. */
public final class NativeEndWorlds {
    /** Where a world keeps its dragon fight, below its own folder. */
    public static final String FIGHT_FILE = "data/minecraft/ender_dragon_fight.dat";

    private NativeEndWorlds() {
    }

    public static boolean isGeneratedEnd(ServerLevel level) {
        return level.getChunkSource().getGenerator() instanceof NativeModdedChunkGenerator<?, ?, ?>
                && level.dimensionType().hasEnderDragonFight();
    }

    /** Empty in every world where the fight goes on as the game plans it. */
    public static List<NativeDragonCrystal> dragonCrystals(ServerLevel level) {
        return isGeneratedEnd(level) && level.getChunkSource().getGenerator() instanceof NativeModdedChunkGenerator<?, ?, ?> generator
                ? generator.dragonCrystals(level) : List.of();
    }

    public static ResourceKey<Level> dimension(ServerLevel level) {
        return isGeneratedEnd(level) ? Level.END : level.dimension();
    }
}
