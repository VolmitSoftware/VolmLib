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

public enum NoiseType {
    WHITE(WhiteNoise::new, 1D),
    SIMPLEX(SimplexNoise::new),
    PERLIN(PerlinNoise::new),
    FRACTAL_BILLOW_SIMPLEX(FractalBillowSimplexNoise::new),
    FRACTAL_FBM_SIMPLEX(FractalFBMSimplexNoise::new),
    FRACTAL_RIGID_MULTI_SIMPLEX(FractalRigidMultiSimplexNoise::new),
    FLAT(FlatNoise::new, 1D),
    CELLULAR(CellularNoise::new),
    GLOB(GlobNoise::new),
    CELLULAR_HEIGHT(CellHeightNoise::new),
    CLOVER(CloverNoise::new, 1D / 64D),
    HEXAGON(HexagonNoise::new, 2D / 64D),
    HEX_JAMES(HexJamesNoise::new, 2D / 64D),
    HEX_RANDOM_SIZE(HexRandomSizeNoise::new, 2D / 64D),
    SIERPINSKI_TRIANGLE(SierpinskiTriangleNoise::new, 8D / 64D),
    VASCULAR(VascularNoise::new),
    GYROID(GyroidNoise::new, 1D / 64D),
    QUASICRYSTAL(QuasicrystalNoise::new, 1D / 64D),
    TRUCHET(TruchetNoise::new, 1D / 64D),
    CRATER(CraterNoise::new, 1D / 64D),
    VORTEX(VortexNoise::new, 1D / 64D),
    DUNE(DuneNoise::new, 1D / 64D),
    STRATA(StrataNoise::new, 1D / 64D),
    WOOD(WoodNoise::new, 1D / 64D),
    GABOR(GaborNoise::new, 1D / 64D),
    MARBLE(MarbleNoise::new, 1D / 64D),
    SCALES(ScalesNoise::new, 1D / 64D),
    CHLADNI(ChladniNoise::new, 1D / 64D),
    KALEIDOSCOPE(KaleidoscopeNoise::new, 1D / 64D),
    MENGER_SPONGE(MengerSpongeNoise::new, 1D / 64D),
    CIRCUIT(CircuitNoise::new, 1D / 64D),
    SHARDS(ShardsNoise::new, 1D / 64D),
    PLATEAU(PlateauNoise::new, 1D / 64D),
    TERRACE(TerraceNoise::new, 1D / 64D),
    ALPINE(AlpineNoise::new, 1D / 64D),
    ERODED(ErodedNoise::new, 1D / 64D),
    KARST(KarstNoise::new, 1D / 64D),
    MOUNDS(MoundsNoise::new, 1D / 64D),
    PLATES(PlatesNoise::new, 1D / 64D),
    RAVINE(RavineNoise::new, 1D / 64D),
    CUESTA(CuestaNoise::new, 1D / 64D),
    DRUMLINS(DrumlinsNoise::new, 1D / 64D),
    BASIN(BasinNoise::new, 1D / 64D),
    SINKHOLES(SinkholesNoise::new, 1D / 64D),
    BRAIDED(BraidedNoise::new, 1D / 64D),
    RANGES(RangesNoise::new, 1D / 64D),
    POLYGONS(PolygonsNoise::new, 1D / 64D),
    COLUMNS(ColumnsNoise::new, 1D / 64D),
    SASTRUGI(SastrugiNoise::new, 1D / 64D),
    FAULTS(FaultsNoise::new, 1D / 64D),
    ATOLLS(AtollsNoise::new, 1D / 64D),
    PATCHES(PatchesNoise::new, 1D / 64D),
    VEINS(VeinsNoise::new, 1D / 64D),
    LEDGES(LedgesNoise::new, 1D / 64D);

    private final NoiseFactory f;
    private final double coordinateScale;

    NoiseType(NoiseFactory f) {
        this(f, 100D / 64D);
    }

    NoiseType(NoiseFactory f, double coordinateScale) {
        this.f = f;
        this.coordinateScale = coordinateScale;
    }

    public double getCoordinateScale() {
        return coordinateScale;
    }

    public NoiseGenerator create(long seed) {
        return f.create(seed).offset(seed);
    }
}
