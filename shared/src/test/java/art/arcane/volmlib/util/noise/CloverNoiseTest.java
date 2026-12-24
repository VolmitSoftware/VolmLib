package art.arcane.volmlib.util.noise;

import org.junit.Test;

import java.util.SplittableRandom;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class CloverNoiseTest {
    private static final int SAMPLES = 20_000;
    private static final double STEP = 1E-5D;

    @Test
    public void valuesStayInsideTheUnitRangeAndUseMostOfIt() {
        CloverNoise noise = new CloverNoise(1337L);
        SplittableRandom random = new SplittableRandom(4L);
        double low = 1D;
        double high = 0D;
        for (int sample = 0; sample < SAMPLES; sample++) {
            double x = random.nextDouble(-30_000_000D, 30_000_000D);
            double z = random.nextDouble(-30_000_000D, 30_000_000D);
            for (double value : new double[]{noise.noise(x, z), noise.noise(x, random.nextDouble(-512D, 512D), z)}) {
                assertTrue(value >= 0D && value <= 1D);
                low = Math.min(low, value);
                high = Math.max(high, value);
            }
        }
        assertTrue(low < 0.1D && high > 0.9D);
    }

    @Test
    public void valuesNeverJump() {
        CloverNoise noise = new CloverNoise(-7L);
        SplittableRandom random = new SplittableRandom(5L);
        for (int sample = 0; sample < SAMPLES; sample++) {
            double x = random.nextDouble(-4D, 4D);
            double y = random.nextDouble(-4D, 4D);
            double z = random.nextDouble(-4D, 4D);
            assertEquals(noise.noise(x, z), noise.noise(x + STEP, z - STEP), 1E-3D);
            assertEquals(noise.noise(x, y, z), noise.noise(x - STEP, y + STEP, z + STEP), 1E-3D);
        }
    }

    @Test
    public void cellBordersCarryNoStep() {
        CloverNoise noise = new CloverNoise(99L);
        for (int cell = -20; cell <= 20; cell++) {
            for (double along = -3.13D; along < 3D; along += 0.21D) {
                double x = cell * 0.8D + along * 0.6D;
                double z = along * 0.8D - cell * 0.6D;
                assertEquals(noise.noise(x - 0.8D * STEP, z + 0.6D * STEP), noise.noise(x + 0.8D * STEP, z - 0.6D * STEP), 1E-3D);
                assertEquals(noise.noise(along, cell - STEP, x), noise.noise(along, cell + STEP, x), 1E-3D);
            }
        }
    }
}
