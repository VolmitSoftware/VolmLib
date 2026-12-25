package art.arcane.volmlib.nativelib.v26_3_R1.terrain;

import net.minecraft.world.level.levelgen.structure.placement.AbstractSpreadingStructurePlacement;
import art.arcane.volmlib.nativelib.terrain.NativeStructureFrequencyScale;
import art.arcane.volmlib.nativelib.terrain.StructureFrequencyControl;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class NativeStructureFrequencyFilter {
    private NativeStructureFrequencyFilter() {
    }

    public static StructureSetKeyIndex keyIndex(
            Iterable<? extends Holder<StructureSet>> registeredStructureSets
    ) {
        return StructureSetKeyIndex.create(registeredStructureSets);
    }

    private static String structureSetKey(
            Holder<StructureSet> holder,
            StructureSetKeyIndex keyIndex
    ) {
        return keyIndex.resolve(holder)
                .map(key -> key.identifier().toString())
                .orElse(null);
    }

    public static Optional<AbstractSpreadingStructurePlacement.ExclusionZone> exclusionZone(StructurePlacement placement) {
        if (!(placement instanceof AbstractSpreadingStructurePlacement)) {
            return Optional.empty();
        }
        Object value = declaredFieldValue(AbstractSpreadingStructurePlacement.class, placement, Optional.class);
        if (value instanceof Optional<?> optional && (optional.isEmpty()
                || optional.get() instanceof AbstractSpreadingStructurePlacement.ExclusionZone)) {
            @SuppressWarnings("unchecked")
            Optional<AbstractSpreadingStructurePlacement.ExclusionZone> resolved =
                    (Optional<AbstractSpreadingStructurePlacement.ExclusionZone>) optional;
            return resolved;
        }
        throw new IllegalStateException("Could not read structure placement exclusion zone from "
                + placement.getClass().getName());
    }

    public static List<Holder<StructureSet>> scale(
            List<Holder<StructureSet>> structureSets,
            StructureFrequencyControl importedStructures,
            StructureSetKeyIndex keyIndex
    ) {
        if (!importedStructures.hasFrequencyOverrides()) {
            return structureSets;
        }
        Map<String, Holder<StructureSet>> holdersByKey = new HashMap<>();
        for (Holder<StructureSet> holder : structureSets) {
            String key = structureSetKey(holder, keyIndex);
            if (key != null) {
                holdersByKey.putIfAbsent(key, holder);
            }
        }
        Map<Holder<StructureSet>, Holder<StructureSet>> scaledByIdentity = new IdentityHashMap<>();
        List<Holder<StructureSet>> scaledSets = new ArrayList<>(structureSets.size());
        boolean changed = false;
        for (Holder<StructureSet> holder : structureSets) {
            Holder<StructureSet> scaled = scaleFrequencyHolder(
                    holder,
                    importedStructures,
                    holdersByKey,
                    scaledByIdentity,
                    keyIndex);
            scaledSets.add(scaled);
            changed |= scaled != holder;
        }
        return changed ? List.copyOf(scaledSets) : structureSets;
    }

    private static Holder<StructureSet> scaleFrequencyHolder(
            Holder<StructureSet> holder,
            StructureFrequencyControl importedStructures,
            Map<String, Holder<StructureSet>> holdersByKey,
            Map<Holder<StructureSet>, Holder<StructureSet>> scaledByIdentity,
            StructureSetKeyIndex keyIndex
    ) {
        if (scaledByIdentity.containsKey(holder)) {
            return scaledByIdentity.get(holder);
        }
        if (!dependsOnFrequencyOverride(
                holder, importedStructures, holdersByKey, keyIndex)) {
            scaledByIdentity.put(holder, holder);
            return holder;
        }

        ResourceKey<StructureSet> holderKey = keyIndex.resolve(holder).orElseThrow(() ->
                new IllegalStateException(
                        "An affected native structure-set exclusion graph has an unkeyed holder"));
        ReboundStructureSetHolder scaledHolder = new ReboundStructureSetHolder(holderKey);
        scaledByIdentity.put(holder, scaledHolder);

        StructureSet originalSet = holder.value();
        StructurePlacement originalPlacement = originalSet.placement();
        Optional<AbstractSpreadingStructurePlacement.ExclusionZone> originalZone = exclusionZone(originalPlacement);
        Optional<AbstractSpreadingStructurePlacement.ExclusionZone> scaledZone = originalZone;
        if (originalZone.isPresent()) {
            Holder<StructureSet> target = canonicalHolder(
                    originalZone.get().otherSet(), holdersByKey, keyIndex);
            Holder<StructureSet> scaledTarget = scaleFrequencyHolder(
                    target,
                    importedStructures,
                    holdersByKey,
                    scaledByIdentity,
                    keyIndex);
            if (scaledTarget != originalZone.get().otherSet()) {
                scaledZone = Optional.of(new AbstractSpreadingStructurePlacement.ExclusionZone(
                        scaledTarget, originalZone.get().chunkCount()));
            }
        }

        double multiplier = importedStructures.frequencyMultiplier(
                structureSetKey(holder, keyIndex));
        StructurePlacement scaledPlacement = multiplier == 1D && scaledZone.equals(originalZone)
                ? originalPlacement
                : copyPlacement(originalPlacement, scaledZone, multiplier);
        scaledHolder.bind(new StructureSet(originalSet.structures(), scaledPlacement));
        return scaledHolder;
    }

    private static boolean dependsOnFrequencyOverride(
            Holder<StructureSet> holder,
            StructureFrequencyControl importedStructures,
            Map<String, Holder<StructureSet>> holdersByKey,
            StructureSetKeyIndex keyIndex
    ) {
        Set<Holder<StructureSet>> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Holder<StructureSet> current = holder;
        while (visited.add(current)) {
            if (importedStructures.frequencyMultiplier(
                    structureSetKey(current, keyIndex)) != 1D) {
                return true;
            }
            Optional<AbstractSpreadingStructurePlacement.ExclusionZone> zone =
                    exclusionZone(current.value().placement());
            if (zone.isEmpty()) {
                return false;
            }
            current = canonicalHolder(zone.get().otherSet(), holdersByKey, keyIndex);
        }
        return false;
    }

    private static Holder<StructureSet> canonicalHolder(
            Holder<StructureSet> holder,
            Map<String, Holder<StructureSet>> holdersByKey,
            StructureSetKeyIndex keyIndex
    ) {
        String key = structureSetKey(holder, keyIndex);
        return key == null ? holder : holdersByKey.getOrDefault(key, holder);
    }

    private static StructurePlacement copyPlacement(
            StructurePlacement placement,
            Optional<AbstractSpreadingStructurePlacement.ExclusionZone> exclusionZone,
            double frequencyMultiplier
    ) {
        Vec3i locateOffset = (Vec3i) declaredFieldValue(
                AbstractSpreadingStructurePlacement.class, placement, Vec3i.class);
        AbstractSpreadingStructurePlacement.FrequencyReductionMethod frequencyReductionMethod =
                (AbstractSpreadingStructurePlacement.FrequencyReductionMethod) declaredFieldValue(
                        AbstractSpreadingStructurePlacement.class,
                        placement,
                        AbstractSpreadingStructurePlacement.FrequencyReductionMethod.class);
        float frequency = (float) declaredFieldValue(
                AbstractSpreadingStructurePlacement.class, placement, float.class);
        int salt = (int) declaredFieldValue(
                AbstractSpreadingStructurePlacement.class, placement, int.class);

        if (placement instanceof RandomSpreadStructurePlacement randomSpread) {
            NativeStructureFrequencyScale scale = NativeStructureFrequencyScale.randomSpread(
                    frequency, randomSpread.spacing(), randomSpread.separation(), frequencyMultiplier);
            return new RandomSpreadStructurePlacement(
                    locateOffset,
                    frequencyReductionMethod,
                    scale.frequency(),
                    salt,
                    exclusionZone,
                    scale.spacing(),
                    randomSpread.separation(),
                    randomSpread.spreadType());
        }
        if (placement.getClass() == ConcentricRingsStructurePlacement.class) {
            ConcentricRingsStructurePlacement rings =
                    (ConcentricRingsStructurePlacement) placement;
            float scaledFrequency = NativeStructureFrequencyScale.probability(
                    frequency, frequencyMultiplier);
            return new ConcentricRingsStructurePlacement(
                    locateOffset,
                    frequencyReductionMethod,
                    scaledFrequency,
                    salt,
                    exclusionZone,
                    rings.distance(),
                    rings.spread(),
                    rings.count(),
                    rings.preferredBiomes());
        }
        throw new IllegalStateException("Unsupported native structure placement in an affected "
                + "frequency-override graph: "
                + placement.getClass().getName());
    }

    private static Object declaredFieldValue(
            Class<?> declaringType,
            Object target,
            Class<?> fieldType
    ) {
        Field match = null;
        for (Field field : declaringType.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.getType() != fieldType) {
                continue;
            }
            if (match != null) {
                throw new IllegalStateException("Ambiguous " + fieldType.getName() + " field on "
                        + declaringType.getName());
            }
            match = field;
        }
        if (match == null) {
            throw new IllegalStateException("Missing " + fieldType.getName() + " field on "
                    + declaringType.getName());
        }
        try {
            match.setAccessible(true);
            return match.get(target);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Could not read " + fieldType.getName() + " field on "
                    + declaringType.getName(), e);
        }
    }

    public static final class StructureSetKeyIndex {
        private final Map<List<StructureSet.StructureSelectionEntry>, ResourceKey<StructureSet>>
                keysByEntries;

        private StructureSetKeyIndex(
                Map<List<StructureSet.StructureSelectionEntry>, ResourceKey<StructureSet>>
                        keysByEntries
        ) {
            this.keysByEntries = keysByEntries;
        }

        private static StructureSetKeyIndex create(
                Iterable<? extends Holder<StructureSet>> registeredStructureSets
        ) {
            Map<List<StructureSet.StructureSelectionEntry>, ResourceKey<StructureSet>> keys =
                    new IdentityHashMap<>();
            for (Holder<StructureSet> holder : registeredStructureSets) {
                Optional<ResourceKey<StructureSet>> key = holder.unwrapKey();
                if (key.isEmpty()) {
                    continue;
                }
                List<StructureSet.StructureSelectionEntry> entries = holder.value().structures();
                ResourceKey<StructureSet> previous = keys.put(entries, key.get());
                if (previous != null && !previous.equals(key.get())) {
                    throw new IllegalStateException(
                            "Multiple registered structure sets share the same entry list");
                }
            }
            return new StructureSetKeyIndex(keys);
        }

        private Optional<ResourceKey<StructureSet>> resolve(Holder<StructureSet> holder) {
            Optional<ResourceKey<StructureSet>> key = holder.unwrapKey();
            if (key.isPresent()) {
                return key;
            }
            return Optional.ofNullable(keysByEntries.get(holder.value().structures()));
        }
    }

    private static final class ReboundStructureSetHolder extends Holder.Reference<StructureSet> {
        private ReboundStructureSetHolder(ResourceKey<StructureSet> key) {
            super(Type.STAND_ALONE, new HolderOwner<>() {
            }, key, null);
        }

        private void bind(StructureSet structureSet) {
            bindValue(structureSet);
        }
    }
}
