package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

public class NativeBiomeCellsTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private final Map<List<Integer>, Holder<Biome>> noise = new HashMap<>();
    private final NativeBiomeCells cells = new NativeBiomeCells(LevelHeightAccessor.create(-64, 384), new ChunkPos(-2, 3), (x, y, z) -> {
        Holder<Biome> biome = Holder.direct(mock(Biome.class));
        assertNull(noise.put(List.of(x, y, z), biome));
        return biome;
    });

    @Test
    public void everyCellOfTheChunkComesFromTheNoiseOnce() {
        assertEquals(4 * 4 * 96, noise.size());
        noise.forEach((cell, biome) -> assertSame(biome, cells.at(cell.get(0), cell.get(1), cell.get(2))));
    }

    @Test
    public void aboveAndBelowTheWorldTheLastCellGoesOn() {
        assertTrue(noise.keySet().stream().allMatch(cell -> cell.get(1) >= -16 && cell.get(1) < 80));
        assertSame(noise.get(List.of(-8, 79, 12)), cells.at(-8, 80, 12));
        assertSame(noise.get(List.of(-5, -16, 15)), cells.at(-5, -17, 15));
    }
}
