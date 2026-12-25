package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import art.arcane.volmlib.util.collection.KList;
import art.arcane.volmlib.util.collection.KMap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.Bootstrap;
import org.bukkit.Bukkit;
import org.junit.BeforeClass;
import org.junit.Test;
import org.mockito.MockedStatic;

import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mockStatic;

public class NativeTileTextTest {
    private static final String CAMPFIRE = "{CookingTimes:[I;40,0,0,0],CookingTotalTimes:[I;600,0,0,0],bytes:[B;1b,2b],longs:[L;5L],Items:[{Slot:0b,id:\"minecraft:beef\"}]}";
    private final NativeBlockAccessImpl access = access();

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static NativeBlockAccessImpl access() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            return new NativeRegistryAccessImpl();
        }
    }

    @Test
    public void numberArraysSurviveACapture() throws Exception {
        CompoundTag campfire = TagParser.parseCompoundFully(CAMPFIRE);

        KMap<String, Object> properties = access.tileProperties(campfire);

        assertEquals(List.of(40, 0, 0, 0), properties.get("CookingTimes"));
        assertEquals(campfire, access.tileTag(properties));
        assertArrayEquals(new int[]{40, 0, 0, 0}, access.tileTag(properties).getIntArray("CookingTimes").orElseThrow());
    }

    @Test
    public void aRecordWithoutReadableTextUsesItsMembers() {
        KMap<String, Object> properties = new KMap<>();
        properties.put("LootTable", "minecraft:chests/simple_dungeon");
        properties.put("Items", new KList<>());
        assertEquals("minecraft:chests/simple_dungeon", access.tileTag(properties).getStringOr("LootTable", ""));

        properties.put("nbt", "{broken");
        assertEquals("minecraft:chests/simple_dungeon", access.tileTag(properties).getStringOr("LootTable", ""));
    }
}
