package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.level.saveddata.SavedData;

/** The dragon fight of a generated End, kept with its world: the game keeps one fight only, that of its own End. */
public final class NativeDragonFight extends SavedData {
    private static final String NAME = "ender_dragon_fight";
    private static final String FIGHT = "fight";
    // The game has no upgrade for this file, and this kind changes nothing in it.
    private static final Factory<NativeDragonFight> FACTORY = new Factory<>(
            NativeDragonFight::new, NativeDragonFight::load, DataFixTypes.SAVED_DATA_RANDOM_SEQUENCES);

    private EndDragonFight.Data fight = EndDragonFight.Data.DEFAULT;

    public static NativeDragonFight of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    static NativeDragonFight load(CompoundTag tag, HolderLookup.Provider registries) {
        NativeDragonFight loaded = new NativeDragonFight();
        loaded.fight = EndDragonFight.Data.CODEC.parse(NbtOps.INSTANCE, tag.get(FIGHT)).getOrThrow();
        return loaded;
    }

    public EndDragonFight.Data fight() {
        return fight;
    }

    public void keep(EndDragonFight.Data now) {
        fight = now;
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put(FIGHT, EndDragonFight.Data.CODEC.encodeStart(NbtOps.INSTANCE, fight).getOrThrow());
        return tag;
    }
}
