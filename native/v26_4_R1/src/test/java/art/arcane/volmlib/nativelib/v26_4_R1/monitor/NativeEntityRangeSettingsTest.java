package art.arcane.volmlib.nativelib.v26_4_R1.monitor;

import art.arcane.volmlib.nativelib.monitor.EntityRangeSettings.Range;
import org.junit.Test;
import io.papermc.paper.configuration.WorldConfiguration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.mock;

public class NativeEntityRangeSettingsTest {
    @Test
    public void settingsMutateTheWorldConfigurationWithoutChangingOtherRanges() {
        WorldConfiguration.Entities.TrackingRange tracking = mock(WorldConfiguration.Entities.TrackingRange.class);
        WorldConfiguration.Entities.ActivationRange activation = mock(WorldConfiguration.Entities.ActivationRange.class);
        activation.animals = 64;
        tracking.animal = 96;
        tracking.misc = 80;
        activation.tickInactiveVillagers = true;
        NativeEntityRangeSettings settings = new NativeEntityRangeSettings(tracking, activation);

        settings.range(Range.ACTIVATION_ANIMAL, 32);
        settings.range(Range.TRACKING_MISC, 40);
        settings.tickInactiveVillagers(false);

        assertEquals(32, activation.animals);
        assertEquals(96, tracking.animal);
        assertEquals(40, tracking.misc);
        assertFalse(activation.tickInactiveVillagers);
        activation.animals = 48;
        assertEquals(48, settings.range(Range.ACTIVATION_ANIMAL));
        settings.tickInactiveVillagers(true);
        assertTrue(settings.tickInactiveVillagers());
        assertFalse(settings.supportedRanges().contains(Range.TRACKING_ITEM));
        assertThrows(UnsupportedOperationException.class, () -> settings.range(Range.TRACKING_ITEM));
    }
}
