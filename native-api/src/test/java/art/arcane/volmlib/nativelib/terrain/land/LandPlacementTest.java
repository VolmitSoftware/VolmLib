package art.arcane.volmlib.nativelib.terrain.land;

import org.junit.Test;
import terrablender.api.Region;
import terrablender.worldgen.IExtendedParameterList;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class LandPlacementTest {
    private static final ClassLoader LOADER = LandPlacementTest.class.getClassLoader();

    private static class Divided implements IExtendedParameterList<String> {
        private final boolean initialized;
        private final Region[] regions;

        private Divided(boolean initialized, Region... regions) {
            this.initialized = initialized;
            this.regions = regions;
        }

        @Override
        public boolean isInitialized() {
            return initialized;
        }

        @Override
        public int getTreeCount() {
            return regions.length;
        }

        @Override
        public Region getRegion(int uniqueness) {
            regions[uniqueness].getName();
            return regions[uniqueness];
        }
    }

    @Test
    public void regions_dividedList_readsEveryRegionBesideTheOwnList() throws ReflectiveOperationException {
        LandPlacement.Regions regions = LandPlacement.regions(new Divided(true,
                new Region("minecraft:overworld", Region.Type.OVERWORLD, 10, List.of("plains")), null,
                new Region("mod:land", Region.Type.OVERWORLD, 6, List.of("a", "b"))), "registry");
        assertEquals(new LandPlacement.Regions(3, List.of(
                new LandPlacement.Region("minecraft:overworld", 10, List.of()),
                new LandPlacement.Region("mod:land", 6, List.of("registry/a", "registry/b")))), regions);
    }

    @Test
    public void regions_nether_usesItsOwnSize() throws ReflectiveOperationException {
        assertEquals(2, LandPlacement.regions(new Divided(true,
                new Region("minecraft:nether", Region.Type.NETHER, 1, List.of())), "registry").size());
    }

    @Test
    public void regions_plainOrUnusedList_isNotDivided() throws ReflectiveOperationException {
        assertNull(LandPlacement.regions("a list", "registry"));
        assertNull(LandPlacement.regions(new Divided(false), "registry"));
    }

    @Test
    public void regionsOf_dimensionTerraBlenderNeverSetUp_areTheRegisteredOnes() throws ReflectiveOperationException {
        assertEquals(new LandPlacement.Regions(3, List.of(
                new LandPlacement.Region("minecraft:overworld", 10, List.of()),
                new LandPlacement.Region("mod:land", 6, List.of("registry/a", "registry/b")))),
                LandPlacement.regionsOf("overworld", "registry", LOADER));
        assertEquals(new LandPlacement.Regions(2, List.of(new LandPlacement.Region("minecraft:nether", 1, List.of()))),
                LandPlacement.regionsOf("nether", "registry", LOADER));
        assertNull(LandPlacement.regionsOf("moon", "registry", LOADER));
        assertNull(LandPlacement.regionsOf("overworld", "registry", ClassLoader.getPlatformClassLoader()));
    }

    @Test
    public void rule_isTheOneOfTheDimensionsKind() throws ReflectiveOperationException {
        assertEquals("OVERWORLD before stone", LandPlacement.rule("overworld", false, "stone", LOADER));
        assertEquals("NETHER before stone", LandPlacement.rule("nether", false, "stone", LOADER));
        assertEquals("END before stone", LandPlacement.rule("the_end", true, "stone", LOADER));
        assertEquals("stone", LandPlacement.rule("moon", false, "stone", LOADER));
        Region already = new Region("rules of TerraBlender", Region.Type.OVERWORLD, 1, List.of());
        assertSame(already, LandPlacement.rule("overworld", false, already, LOADER));
        assertEquals("stone", LandPlacement.rule("overworld", false, "stone", ClassLoader.getPlatformClassLoader()));
    }

    @Test
    public void end_readsTerraBlenderAndFabric() throws ReflectiveOperationException {
        List<LandPlacement.Area> areas = LandPlacement.end(LOADER);
        assertEquals(new LandPlacement.Area("highlands", null, 4, List.of(new LandPlacement.Choice("end_highlands", 10.0D),
                new LandPlacement.Choice("mod:crags", 4.0D))), areas.get(0));
        assertEquals(new LandPlacement.Area("biomes", "end_highlands", 0, List.of(new LandPlacement.Choice("end_highlands", 1.0D),
                new LandPlacement.Choice("mod:spires", 0.5D))), areas.get(4));
        assertEquals(5, areas.size());
    }

    @Test
    public void end_withoutEitherMod_isEmpty() throws ReflectiveOperationException {
        assertEquals(List.of(), LandPlacement.end(ClassLoader.getPlatformClassLoader()));
    }
}
