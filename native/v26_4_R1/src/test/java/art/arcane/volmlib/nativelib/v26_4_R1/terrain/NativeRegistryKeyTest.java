package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import com.mojang.serialization.Lifecycle;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.ReloadableServerRegistries;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.tags.TagKey;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.CraftServer;
import org.junit.BeforeClass;
import org.junit.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

public class NativeRegistryKeyTest {
    private static final ResourceKey<Registry<String>> FIELDS =
            ResourceKey.createRegistryKey(Identifier.parse("worldgen/demo_field"));

    @BeforeClass
    public static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    public void readsTheKeysAndTagsOfTheLastReload() {
        CraftServer server = mock(CraftServer.class);
        DedicatedServer nativeServer = mock(DedicatedServer.class);
        when(server.getServer()).thenReturn(nativeServer);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            NativeRegistryAccessImpl access = new NativeRegistryAccessImpl();
            when(nativeServer.reloadableRegistries()).thenReturn(holding("demo:ridge", "demo:high"));
            assertEquals(List.of("demo:ridge"), access.getRegistryKeys("worldgen/demo_field"));
            assertEquals(List.of("demo:high"), access.getTagKeys("worldgen/demo_field"));

            when(nativeServer.reloadableRegistries()).thenReturn(holding("demo:basin", "demo:low"));
            assertEquals(List.of("demo:basin"), access.getRegistryKeys("worldgen/demo_field"));
            assertEquals(List.of("demo:low"), access.getTagKeys("worldgen/demo_field"));

            IllegalStateException unknown = assertThrows(IllegalStateException.class,
                    () -> access.getRegistryKeys("worldgen/unknown"));
            assertTrue(unknown.getMessage().contains("worldgen/unknown"));
        }
    }

    @Test
    public void readsThePacksThatAreSwitchedOn() {
        CraftServer server = mock(CraftServer.class);
        DedicatedServer nativeServer = mock(DedicatedServer.class);
        PackRepository packs = mock(PackRepository.class);
        when(server.getServer()).thenReturn(nativeServer);
        when(nativeServer.getPackRepository()).thenReturn(packs);
        when(packs.getSelectedIds()).thenReturn(List.of("vanilla", "file/highlands.zip"));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getServer).thenReturn(server);
            assertEquals(List.of("vanilla", "file/highlands.zip"), new NativeRegistryAccessImpl().getEnabledDatapacks());
        }
    }

    private static ReloadableServerRegistries.Holder holding(String key, String tag) {
        MappedRegistry<String> registry = new MappedRegistry<>(FIELDS, Lifecycle.stable());
        Holder<String> entry = registry.register(ResourceKey.create(FIELDS, Identifier.parse(key)), key, RegistrationInfo.BUILT_IN);
        registry.bindTags(Map.of(TagKey.create(FIELDS, Identifier.parse(tag)), List.of(entry)));
        registry.freeze();
        return new ReloadableServerRegistries.Holder(new RegistryAccess.ImmutableRegistryAccess(List.of(registry)));
    }
}
