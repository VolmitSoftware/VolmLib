package art.arcane.volmlib.nativelib.v26_3_R1.terrain;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.Optional;

public final class NativeStructurePoiUpdates {
    private static final NamespacedKey DIRTY_SECTIONS = new NamespacedKey("iris", "native_poi_sections");

    private final int skipPoiFlag;

    public NativeStructurePoiUpdates(int skipPoiFlag) {
        this.skipPoiFlag = skipPoiFlag;
    }

    public static NativeStructurePoiUpdates create() {
        try {
            return new NativeStructurePoiUpdates(Block.class.getField("UPDATE_SKIP_POI").getInt(null));
        } catch (NoSuchFieldException e) {
            return null;
        } catch (IllegalAccessException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    public boolean setBlock(WorldGenLevel world, BlockPos position, BlockState state, int flags, int limit) {
        if ((flags & skipPoiFlag) != 0) {
            return world.setBlock(position, state, flags, limit);
        }
        ChunkAccess chunk = world.getChunk(position);
        if (!(chunk instanceof ProtoChunk)) {
            return world.setBlock(position, state, flags, limit);
        }
        if (!(chunk instanceof ImposterProtoChunk)
                && !PoiTypes.forState(chunk.getBlockState(position)).equals(PoiTypes.forState(state))) {
            markSection(chunk, chunk.getSectionIndex(position.getY()));
        }
        return world.setBlock(position, state, flags | skipPoiFlag, limit);
    }

    /** Registers the POI blocks of marked sections, and of every section in a chunk that was just generated. */
    public static void reconcile(LevelChunk chunk, boolean generated) {
        long[] marked = chunk.persistentDataContainer.get(DIRTY_SECTIONS, PersistentDataType.LONG_ARRAY);
        if (marked == null && !generated) {
            return;
        }
        BitSet sections = new BitSet();
        if (marked != null) {
            validateSections(chunk, marked);
            sections.or(BitSet.valueOf(marked));
        }
        if (generated) {
            for (int index = 0; index < chunk.getSectionsCount(); index++) {
                if (chunk.getSection(index).maybeHas(PoiTypes::hasPoi)) {
                    sections.set(index);
                }
            }
        }
        if (!sections.isEmpty()) {
            reconcileSections(chunk, sections);
        }
        if (marked != null) {
            chunk.persistentDataContainer.remove(DIRTY_SECTIONS);
            chunk.markUnsaved();
        }
    }

    /** Matches the POI records to blocks that were written past the game. */
    public static void reconcileRewritten(LevelChunk chunk) {
        BitSet sections = new BitSet();
        sections.set(0, chunk.getSectionsCount());
        reconcileSections(chunk, sections);
    }

    private static void reconcileSections(LevelChunk chunk, BitSet sections) {
        PoiManager manager = ((ServerLevel) chunk.getLevel()).getPoiManager();
        removeStaleRecords(chunk, manager, sections);
        sections.stream().forEach(index -> registerSection(chunk, manager, index));
    }

    private static void markSection(ChunkAccess chunk, int index) {
        long[] sections = chunk.persistentDataContainer.get(DIRTY_SECTIONS, PersistentDataType.LONG_ARRAY);
        int word = index >>> 6;
        long bit = 1L << (index & 63);
        if (sections == null) {
            sections = new long[word + 1];
        } else {
            validateSections(chunk, sections);
            if (word < sections.length && (sections[word] & bit) != 0) {
                return;
            }
            if (word >= sections.length) {
                sections = Arrays.copyOf(sections, word + 1);
            }
        }
        sections[word] |= bit;
        chunk.persistentDataContainer.set(DIRTY_SECTIONS, PersistentDataType.LONG_ARRAY, sections);
    }

    private static void validateSections(ChunkAccess chunk, long[] sections) {
        int count = chunk.getSectionsCount();
        int words = (count + 63) >>> 6;
        if (sections.length > words
                || sections.length == words && (count & 63) != 0
                && (sections[words - 1] >>> (count & 63)) != 0) {
            throw new IllegalArgumentException("Native POI repair sections exceed chunk height at " + chunk.getPos());
        }
    }

    private static void removeStaleRecords(LevelChunk chunk, PoiManager manager, BitSet sections) {
        List<BlockPos> stale = manager.getInChunk(type -> true, chunk.getPos(), PoiManager.Occupancy.ANY)
                .filter(record -> sections.get(chunk.getSectionIndex(record.getPos().getY())))
                .filter(record -> !PoiTypes.forState(chunk.getBlockState(record.getPos())).equals(Optional.of(record.getPoiType())))
                .map(PoiRecord::getPos)
                .toList();
        stale.forEach(manager::remove);
    }

    private static void registerSection(LevelChunk chunk, PoiManager manager, int index) {
        LevelChunkSection section = chunk.getSection(index);
        if (!section.maybeHas(PoiTypes::hasPoi)) {
            return;
        }
        SectionPos sectionPosition = SectionPos.of(chunk.getPos(), chunk.getSectionYFromSectionIndex(index));
        BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    Optional<Holder<PoiType>> type = PoiTypes.forState(section.getBlockState(x, y, z));
                    if (type.isEmpty()) {
                        continue;
                    }
                    position.set(sectionPosition.minBlockX() + x, sectionPosition.minBlockY() + y,
                            sectionPosition.minBlockZ() + z);
                    if (!manager.getType(position).equals(type)) {
                        manager.add(position.immutable(), type.get());
                    }
                }
            }
        }
    }
}
