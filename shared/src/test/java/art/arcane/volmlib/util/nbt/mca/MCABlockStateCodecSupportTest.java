package art.arcane.volmlib.util.nbt.mca;

import art.arcane.volmlib.util.nbt.tag.CompoundTag;
import art.arcane.volmlib.util.nbt.tag.StringTag;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

public class MCABlockStateCodecSupportTest {
    @Test
    public void encodesCapitalizedBlockStateForEarlierServers() {
        CompoundTag tag = MCABlockStateCodecSupport.encodeBlockState(
                "minecraft:oak_log[axis=x]", "minecraft:oak_log", MCABlockStateCodecSupport.Format.CAPITALIZED);

        assertEquals("minecraft:oak_log", tag.getString("Name"));
        assertEquals("x", tag.getCompoundTag("Properties").getString("axis"));
        assertFalse(tag.containsKey("id"));
        assertEquals("minecraft:oak_log[axis=x]", MCABlockStateCodecSupport.decodeBlockStateString(
                tag, MCABlockStateCodecSupport.Format.CAPITALIZED));
    }

    @Test
    public void readsAndWritesLowercaseBlockStateFor26_3() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:oak_log");
        CompoundTag properties = new CompoundTag();
        properties.putString("axis", "z");
        tag.put("properties", properties);

        assertEquals("minecraft:oak_log[axis=z]", MCABlockStateCodecSupport.decodeBlockStateString(
                tag, MCABlockStateCodecSupport.Format.LOWERCASE));
        assertEquals(tag, MCABlockStateCodecSupport.encodeBlockState(
                "minecraft:oak_log[axis=z]", "minecraft:oak_log", MCABlockStateCodecSupport.Format.LOWERCASE));
        assertFalse(tag.containsKey("Name"));
    }

    @Test
    public void readsScalarAndMixedPaletteBlockStates() {
        CompoundTag wrapped = new CompoundTag();
        wrapped.putString("", "minecraft:stone");

        assertEquals("minecraft:stone", MCABlockStateCodecSupport.decodeBlockStateString(
                new StringTag("minecraft:stone"), MCABlockStateCodecSupport.Format.LOWERCASE));
        assertEquals("minecraft:stone", MCABlockStateCodecSupport.decodeBlockStateString(
                wrapped, MCABlockStateCodecSupport.Format.LOWERCASE));
    }

    @Test
    public void defaultBlockStatesNeedNoProperties() {
        for (MCABlockStateCodecSupport.Format format : MCABlockStateCodecSupport.Format.values()) {
            CompoundTag tag = MCABlockStateCodecSupport.encodeBlockState("minecraft:stone", "minecraft:stone", format);
            assertFalse(tag.containsKey(format.propertiesKey()));
            assertEquals("minecraft:stone", MCABlockStateCodecSupport.decodeBlockStateString(tag, format));
            assertNull(MCABlockStateCodecSupport.decodeBlockStateString(null, format));
        }
    }
}
