/*
 * Iris is a World Generator for Minecraft Bukkit Servers
 * Copyright (c) 2022 Arcane Arts (Volmit Software)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package art.arcane.volmlib.util.noise;

import art.arcane.volmlib.util.math.RNG;
import art.arcane.volmlib.util.noise.FastNoiseDouble.FractalType;

public class FractalBillowSimplexNoise implements NoiseGenerator, OctaveNoise {
    private static final int MAX_OCTAVES = 16;
    private final FastNoiseDouble n;
    private final long nativeSeed;
    private int octaves = 1;
    private double nativeBounding = 1D;

    public FractalBillowSimplexNoise(long seed) {
        this(new FastNoiseDouble(new RNG(seed).lmax()));
    }

    FractalBillowSimplexNoise(FastNoiseDouble noise) {
        nativeSeed = noise.getSeed();
        this.n = noise;
        n.setFractalOctaves(1);
        n.setFractalType(FractalType.Billow);
    }

    public double f(double v) {
        return (v / 2D) + 0.5D;
    }

    @Override
    public double noise(double x) {
        return f(n.GetSimplexFractal(x, 0d));
    }

    @Override
    public double noise(double x, double z) {
        if (NativeBillow.covers(x, z, octaves)) {
            return NativeBillow.sample(nativeSeed, x, z, octaves, nativeBounding);
        }
        return f(n.GetSimplexFractal(x, z));
    }

    @Override
    public double noise(double x, double y, double z) {
        return f(n.GetSimplexFractal(x, y, z));
    }

    @Override
    public void setOctaves(int o) {
        n.setFractalOctaves(o);
        octaves = Math.max(1, Math.min(MAX_OCTAVES, o));
        double amplitude = 0.5D;
        double amplitudeSum = 1D;
        for (int octave = 1; octave < octaves; octave++) {
            amplitudeSum += amplitude;
            amplitude *= 0.5D;
        }
        nativeBounding = 1D / amplitudeSum;
    }

    public FastNoiseDouble getFastNoise() {
        return n;
    }
}
