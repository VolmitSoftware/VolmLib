package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import art.arcane.volmlib.nativelib.minecraft26_2.land.NativeLandPlacement;
import art.arcane.volmlib.nativelib.minecraft26_2.land.NativeLandStarts;
import art.arcane.volmlib.nativelib.minecraft26_2.land.NativeLandStructures;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeStructureReferenceEnvelope;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeStructureVanillaLocator;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeStructureVerticalPlacer;
import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Objects;

/** The structures of other dimensions in a world of a mod loader. */
final class NativeModdedLandStage<D> implements NativeLandStarts {
    private final NativeLandStructures<D> structures;
    private volatile WeakReference<ServerLevel> world;

    NativeModdedLandStage(NativeLandPolicy<D> policy) {
        this.structures = new NativeLandStructures<>(policy, this);
    }

    /** @param runtime what makes the ground of the world from now on */
    void install(ServerLevel level, NativeLandPolicy<?> runtime) {
        world = new WeakReference<>(level);
        structures.install(runtime);
    }

    NativeLandStructures<D> structures() {
        return structures;
    }

    private ServerLevel level() {
        return Objects.requireNonNull(world.get(), "The world of the land is closed");
    }

    boolean owns(StructureStart start) {
        return structures.place(start) != null;
    }

    @Override
    public RegistryAccess registryAccess() {
        return level().registryAccess();
    }

    @Override
    public ChunkGeneratorStructureState places(ChunkGenerator generator) {
        ChunkGeneratorStructureState own = level().getChunkSource().getGeneratorState();
        return generator.createState(registryAccess().lookupOrThrow(Registries.STRUCTURE_SET), own.randomState(), own.getLevelSeed());
    }

    @Override
    public List<StructureStart> starts(ChunkGenerator generator, ChunkGeneratorStructureState places, NativeLandPolicy.Land land, ChunkPos chunk) {
        ServerLevel level = level();
        return level.structureManager().shouldGenerateStructures() ? NativeLandPlacement.starts(level, generator, places, land, chunk) : List.of();
    }

    @Override
    public boolean canStart(ChunkGenerator generator, ChunkGeneratorStructureState places, NativeLandPolicy.Land land, ChunkPos chunk, Structure structure) {
        return NativeLandPlacement.canStart(level(), generator, places, land, chunk, structure);
    }

    @Override
    public boolean fits(StructureStart start) {
        String key = registryAccess().lookupOrThrow(Registries.STRUCTURE).listElements().filter(structure -> structure.value() == start.getStructure())
                .findFirst().orElseThrow().getRegisteredName();
        return NativeStructureReferenceEnvelope.canPublish(start, key);
    }

    @Override
    public void move(StructurePiece piece, int blocks) {
        NativeStructureVerticalPlacer.moveStructurePiece(piece, blocks);
    }

    /** Gives a chunk the starts of its land. Comes before Iris' own, which then leave them alone. */
    void publish(ChunkAccess chunk) {
        for (StructureStart start : structures.starts(chunk.getPos())) {
            if (!chunk.getAllStarts().containsKey(start.getStructure())) {
                chunk.setStartForStructure(start.getStructure(), start);
            }
        }
    }

    /**
     * The nearest structure of the lands and of Iris' own ground, or null.
     *
     * @param own those that can stand on Iris' own ground, empty for none
     */
    NativeStructureVanillaLocator.Candidate locate(HolderSet<Structure> wanted, HolderSet<Structure> own, BlockPos origin, int radius, boolean findUnexplored) {
        ServerLevel level = level();
        NativeStructureVanillaLocator.Candidate nearest = null;
        for (NativeLandStructures<D>.Place place : structures.places()) {
            nearest = NativeStructureVanillaLocator.nearer(origin, nearest, NativeStructureVanillaLocator.predict(
                    new NativeStructureVanillaLocator.Search(level, place.state(), place::reaches, place::starts, nearest), wanted, origin, radius, findUnexplored));
        }
        if (own.size() == 0) {
            return nearest;
        }
        NativeStructureVanillaLocator.Search ground = new NativeStructureVanillaLocator.Search(level, level.getChunkSource().getGeneratorState(),
                structures.places().isEmpty() ? null : structures::hasOwnGround, null, nearest);
        return NativeStructureVanillaLocator.nearer(origin, NativeStructureVanillaLocator.predict(ground, own, origin, radius, findUnexplored), nearest);
    }
}
