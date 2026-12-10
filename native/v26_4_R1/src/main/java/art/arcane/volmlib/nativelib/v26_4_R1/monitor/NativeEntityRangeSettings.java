package art.arcane.volmlib.nativelib.v26_4_R1.monitor;

import art.arcane.volmlib.nativelib.monitor.EntityRangeSettings;
import io.papermc.paper.configuration.WorldConfiguration;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

final class NativeEntityRangeSettings implements EntityRangeSettings {
    private static final Set<Range> SUPPORTED = Collections.unmodifiableSet(EnumSet.complementOf(EnumSet.of(Range.TRACKING_ITEM)));
    private final WorldConfiguration.Entities.TrackingRange tracking;
    private final WorldConfiguration.Entities.ActivationRange activation;

    NativeEntityRangeSettings(WorldConfiguration.Entities.TrackingRange tracking,
            WorldConfiguration.Entities.ActivationRange activation) {
        this.tracking = tracking;
        this.activation = activation;
    }

    @Override
    public Set<Range> supportedRanges() {
        return SUPPORTED;
    }

    @Override
    public int range(Range type) {
        return switch (type) {
            case TRACKING_PLAYER -> tracking.player;
            case TRACKING_MISC -> tracking.misc;
            case TRACKING_DISPLAY -> tracking.display;
            case TRACKING_ANIMAL -> tracking.animal;
            case TRACKING_MONSTER -> tracking.monster;
            case TRACKING_OTHER -> tracking.other;
            case ACTIVATION_ANIMAL -> activation.animals;
            case ACTIVATION_MONSTER -> activation.monsters;
            case ACTIVATION_RAIDER -> activation.raiders;
            case ACTIVATION_MISC -> activation.misc;
            case ACTIVATION_WATER -> activation.water;
            case ACTIVATION_VILLAGER -> activation.villagers;
            case ACTIVATION_FLYING_MONSTER -> activation.flyingMonsters;
            case TRACKING_ITEM -> throw new UnsupportedOperationException("Separate item tracking ranges are unavailable");
        };
    }

    @Override
    public void range(Range type, int blocks) {
        switch (type) {
            case TRACKING_PLAYER -> tracking.player = blocks;
            case TRACKING_MISC -> tracking.misc = blocks;
            case TRACKING_DISPLAY -> tracking.display = blocks;
            case TRACKING_ANIMAL -> tracking.animal = blocks;
            case TRACKING_MONSTER -> tracking.monster = blocks;
            case TRACKING_OTHER -> tracking.other = blocks;
            case ACTIVATION_ANIMAL -> activation.animals = blocks;
            case ACTIVATION_MONSTER -> activation.monsters = blocks;
            case ACTIVATION_RAIDER -> activation.raiders = blocks;
            case ACTIVATION_MISC -> activation.misc = blocks;
            case ACTIVATION_WATER -> activation.water = blocks;
            case ACTIVATION_VILLAGER -> activation.villagers = blocks;
            case ACTIVATION_FLYING_MONSTER -> activation.flyingMonsters = blocks;
            case TRACKING_ITEM -> throw new UnsupportedOperationException("Separate item tracking ranges are unavailable");
        }
    }

    @Override
    public boolean tickInactiveVillagers() {
        return activation.tickInactiveVillagers;
    }

    @Override
    public void tickInactiveVillagers(boolean enabled) {
        activation.tickInactiveVillagers = enabled;
    }
}
