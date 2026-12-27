package art.arcane.volmlib.nativelib.common.terrain;

import org.bukkit.World;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

public class RuntimeWorldClockTest {
    @Test
    public void rejectsFixedDimensionTimeAndAcceptsMutableDimensionTime() throws Exception {
        RuntimeWorldClock clock = new RuntimeWorldClock();
        assertFalse(clock.hasMutableClock(worldWithHandle(new DimensionHandle(true))));
        assertTrue(clock.hasMutableClock(worldWithHandle(new DimensionHandle(false))));
    }

    public record DimensionHandle(boolean fixed) {
        public DimensionHolder dimensionTypeRegistration() {
            return new DimensionHolder(new DimensionType(fixed));
        }
    }

    public record DimensionHolder(DimensionType value) {
    }

    public record DimensionType(boolean hasFixedTime) {
    }

    private World worldWithHandle(Object handle) {
        World world = mock(World.class, withSettings().extraInterfaces(HandleWorld.class));
        when(((HandleWorld) world).getHandle()).thenReturn(handle);
        return world;
    }

    public interface HandleWorld {
        Object getHandle();
    }
}
