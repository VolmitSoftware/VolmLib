package art.arcane.volmlib.nativelib.v26_2_R1.terrain;

import art.arcane.volmlib.nativelib.minecraft26_2.land.NativeLandPlacement;
import art.arcane.volmlib.nativelib.minecraft26_2.land.NativeLandStarts;
import art.arcane.volmlib.nativelib.minecraft26_2.land.NativeLandStructures;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeStructureReferenceEnvelope;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeStructureVanillaLocator;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeStructureVerticalPlacer;
import art.arcane.volmlib.nativelib.terrain.land.NativeLandPolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.generator.structure.CraftStructure;
import org.bukkit.event.world.AsyncStructureSpawnEvent;

import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** The structures of other dimensions in a world of Paper. */
public final class NativeLandStage<D> implements NativeLandStarts {
    private final ServerLevel level;
    private final BooleanSupplier generates;
    private final NativeLandStructures<D> structures;

    /** @param generates whether the world wants structures at all */
    public NativeLandStage(ServerLevel level, NativeLandPolicy<D> policy, BooleanSupplier generates) {
        this.level = level;
        this.generates = Objects.requireNonNull(generates);
        this.structures = new NativeLandStructures<>(policy, this);
    }

    public NativeLandStructures<D> structures() {
        return structures;
    }

    public boolean owns(StructureStart start) {
        return structures.place(start) != null;
    }

    @Override
    public RegistryAccess registryAccess() {
        return level.registryAccess();
    }

    @Override
    public ChunkGeneratorStructureState places(ChunkGenerator generator) {
        return NativeWorldGenerationImpl.createStructureState(level, generator, level.getChunkSource().getGeneratorState());
    }

    @Override
    public List<StructureStart> starts(ChunkGenerator generator, ChunkGeneratorStructureState places, NativeLandPolicy.Land land, ChunkPos chunk) {
        if (!generates.getAsBoolean() || !level.structureManager().shouldGenerateStructures()) {
            return List.of();
        }
        return NativeLandPlacement.starts(level, generator, places, land, chunk);
    }

    @Override
    public boolean canStart(ChunkGenerator generator, ChunkGeneratorStructureState places, NativeLandPolicy.Land land, ChunkPos chunk, Structure structure) {
        return NativeLandPlacement.canStart(level, generator, places, land, chunk, structure);
    }

    @Override
    public boolean fits(StructureStart start) {
        Registry<Structure> registry = registryAccess().lookupOrThrow(Registries.STRUCTURE);
        return NativeStructureReferenceEnvelope.canPublish(start, String.valueOf(registry.getKey(start.getStructure())));
    }

    @Override
    public void move(StructurePiece piece, int blocks) {
        NativeStructureVerticalPlacer.moveStructurePiece(piece, blocks);
    }

    /** Gives a chunk the starts of its land. Comes before Iris' own, which then leave them alone. */
    void publish(ChunkAccess chunk, StructureManager manager) {
        for (StructureStart start : structures.starts(chunk.getPos())) {
            if (manager.getStartForStructure(SectionPos.bottomOf(chunk), start.getStructure(), chunk) == null && !isCancelled(start)) {
                manager.setStartForStructure(SectionPos.bottomOf(chunk), start.getStructure(), start, chunk);
            }
        }
    }

    private boolean isCancelled(StructureStart start) {
        BoundingBox box = start.getBoundingBox();
        AsyncStructureSpawnEvent event = new AsyncStructureSpawnEvent(level.getWorld(), CraftStructure.minecraftToBukkit(start.getStructure()),
                new org.bukkit.util.BoundingBox(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()),
                start.getChunkPos().x(), start.getChunkPos().z());
        Bukkit.getPluginManager().callEvent(event);
        return event.isCancelled();
    }

    /**
     * The nearest structure of the lands and of Iris' own ground, or null.
     *
     * @param own those that can stand on Iris' own ground, or null for none
     */
    public NativeStructureVanillaLocator.Candidate locate(HolderSet<Structure> wanted, HolderSet<Structure> own, BlockPos origin, int radius, boolean findUnexplored) {
        NativeStructureVanillaLocator.Candidate nearest = null;
        for (NativeLandStructures<D>.Place place : structures.places()) {
            nearest = NativeStructureVanillaLocator.nearer(origin, nearest, NativeStructureVanillaLocator.predict(
                    new NativeStructureVanillaLocator.Search(level, place.state(), place::reaches, place::starts, nearest), wanted, origin, radius, findUnexplored));
        }
        if (own == null || own.size() == 0) {
            return nearest;
        }
        NativeStructureVanillaLocator.Search ground = new NativeStructureVanillaLocator.Search(level, level.getChunkSource().getGeneratorState(),
                structures.places().isEmpty() ? null : structures::hasOwnGround, null, nearest);
        return NativeStructureVanillaLocator.nearer(origin, NativeStructureVanillaLocator.predict(ground, own, origin, radius, findUnexplored), nearest);
    }
}
