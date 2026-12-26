package art.arcane.volmlib.nativelib.v26_2_R1.terrain;

import art.arcane.volmlib.nativelib.terrain.NativeBiomeAccess;
import art.arcane.volmlib.util.collection.KMap;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.util.CraftNamespacedKey;

public class NativeBiomeAccessImpl extends NativeRegistryAccessImpl implements NativeBiomeAccess {
    private static final Logger LOG = Logger.getLogger("VolmLib-Native");

    private final KMap<Biome, Holder<net.minecraft.world.level.biome.Biome>> baseBiomeCache = new KMap<>();

    protected Registry<net.minecraft.world.level.biome.Biome> getCustomBiomeRegistry() {
        return registry().lookup(Registries.BIOME).orElseThrow(() -> new IllegalStateException(
                "Iris cannot resolve the Minecraft biome registry on this server version"));
    }

    private net.minecraft.world.level.biome.Biome getBiomeBaseFromId(int id) {
        return getCustomBiomeRegistry().get(id).map(Holder::value).orElse(null);
    }

    @Override
    public String getTrueBiomeBaseKey(Location location) {
        Holder<net.minecraft.world.level.biome.Biome> biome = ((CraftWorld) location.getWorld()).getHandle()
                .getBiome(new BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ()));
        Identifier key = getCustomBiomeRegistry().getKey(biome.value());
        if (key == null) {
            throw new IllegalStateException("No registry key exists for biome " + biome.value());
        }
        return key.getPath();
    }

    @Override
    public int getBiomeId(Location location) {
        Holder<net.minecraft.world.level.biome.Biome> biome = ((CraftWorld) location.getWorld()).getHandle()
                .getBiome(new BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ()));
        return getCustomBiomeRegistry().getId(biome.value());
    }

    @Override
    public boolean hasBiome(String key) {
        return getCustomBiomeRegistry().getValue(Identifier.parse(key)) != null;
    }

    public int getBiomeId(String key) {
        return getCustomBiomeRegistry().getId(getCustomBiomeRegistry().get(net.minecraft.resources.Identifier.parse(key)).map(Holder::value).orElse(null));
    }

    private Holder<net.minecraft.world.level.biome.Biome> getBiomeBase(Registry<net.minecraft.world.level.biome.Biome> registry, Biome biome) {
        Holder<net.minecraft.world.level.biome.Biome> v = baseBiomeCache.get(biome);

        if (v != null) {
            return v;
        }
        //noinspection unchecked
        v = biomeToBiomeBase(registry, biome);
        if (v == null) {
            // Ok so there is this new biome name called "CUSTOM" in Paper's new releases.
            // But, this does NOT exist within CraftBukkit which makes it return an error.
            // So, we will just return the ID that the plains biome returns instead.
            //noinspection unchecked
            return biomeToBiomeBase(registry, Biome.PLAINS);
        }
        baseBiomeCache.put(biome, v);
        return v;
    }

    @Override
    public int getBiomeId(Biome biome) {
        for (World i : Bukkit.getWorlds()) {
            if (i.getEnvironment().equals(World.Environment.NORMAL)) {
                Registry<net.minecraft.world.level.biome.Biome> registry = ((CraftWorld) i).getHandle().registryAccess().lookup(Registries.BIOME).orElse(null);
                if (registry == null) {
                    continue;
                }
                Holder<net.minecraft.world.level.biome.Biome> base = getBiomeBase(registry, biome);
                if (base != null) {
                    return registry.getId(base.value());
                }
            }
        }

        List<Biome> biomes = new ArrayList<>();
        for (Biome entry : org.bukkit.Registry.BIOME) {
            biomes.add(entry);
        }
        int index = biomes.indexOf(biome);
        return Math.max(index, 0);
    }

    @Override
    public int countCustomBiomes() {
        AtomicInteger a = new AtomicInteger(0);

        getCustomBiomeRegistry().keySet().forEach((i) -> {
            if (i.getNamespace().equals("minecraft")) {
                return;
            }

            a.incrementAndGet();
            LOG.fine("Custom Biome: " + i);
        });

        return a.get();
    }

    public static Holder<net.minecraft.world.level.biome.Biome> biomeToBiomeBase(Registry<net.minecraft.world.level.biome.Biome> registry, Biome biome) {
        if (registry == null || biome == null) {
            return null;
        }

        NamespacedKey biomeKey = resolveBiomeKey(biome);
        if (biomeKey == null) {
            return null;
        }

        ResourceKey<net.minecraft.world.level.biome.Biome> key = ResourceKey.create(Registries.BIOME, CraftNamespacedKey.toMinecraft(biomeKey));
        return registry.get(key).orElse(null);
    }

    private static NamespacedKey resolveBiomeKey(Biome biome) {
        Object keyOrNullValue = invokeNoThrow(biome, "getKeyOrNull", new Class<?>[0]);
        if (keyOrNullValue instanceof NamespacedKey namespacedKey) {
            return namespacedKey;
        }

        Object keyOrThrowValue = invokeNoThrow(biome, "getKeyOrThrow", new Class<?>[0]);
        if (keyOrThrowValue instanceof NamespacedKey namespacedKey) {
            return namespacedKey;
        }

        Object keyValue = invokeNoThrow(biome, "getKey", new Class<?>[0]);
        if (keyValue instanceof NamespacedKey namespacedKey) {
            return namespacedKey;
        }

        return null;
    }

    private static Object invokeNoThrow(Object target, String methodName, Class<?>[] parameterTypes, Object... args) {
        if (target == null) {
            return null;
        }

        try {
            Method method = target.getClass().getMethod(methodName, parameterTypes);
            return method.invoke(target, args);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
