package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.math.RNG;

public final class HexagonNoise extends HexagonalNoise {
    public HexagonNoise(long seed) {
        super(new RNG(seed));
    }

    @Override
    protected double sample(double x, double y, double z) {
        double column = x / SQRT_3;
        double row = z / 3D;
        double evenX = Math.floor(column + 0.5D);
        double evenZ = Math.floor(row + 0.5D);
        double oddX = Math.floor(column) + 0.5D;
        double oddZ = Math.floor(row) + 0.5D;
        double evenDistance = (column - evenX) * (column - evenX) + 3D * (row - evenZ) * (row - evenZ);
        double oddDistance = (column - oddX) * (column - oddX) + 3D * (row - oddZ) * (row - oddZ);
        boolean even = evenDistance < oddDistance;
        return heat((even ? evenX : oddX) * SQRT_3, y, (even ? evenZ : oddZ) * 3D);
    }
}
