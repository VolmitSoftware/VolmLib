package art.arcane.volmlib.nativelib.v26_2_R1.terrain;

import art.arcane.volmlib.nativelib.minecraft26_2.land.LandEncoder;
import art.arcane.volmlib.nativelib.minecraft26_2.land.LandStems;
import art.arcane.volmlib.nativelib.minecraft26_2.land.NativeLandGame;
import art.arcane.volmlib.nativelib.terrain.land.NativeLandDimension;
import art.arcane.volmlib.nativelib.terrain.land.LandFormat;
import art.arcane.volmlib.nativelib.terrain.land.LandPart;
import art.arcane.volmlib.nativelib.terrain.land.LandTerrain;
import art.arcane.volmlib.nativelib.terrain.land.NativeLand;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.BiomeSource;
import org.bukkit.World;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class NativeLandImpl implements NativeLand {
    private final MinecraftServer server = MinecraftServer.getServer();
    private final LandEncoder encoder = new LandEncoder(server.registryAccess(), new NativeLandGame(),
            type -> JavaPlugin.getProvidingPlugin(type).getName());

    @Override
    public List<NativeLandDimension> dimensions() {
        List<NativeLandDimension> dimensions = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            dimensions.add(loaded(level));
        }
        dimensions.addAll(encoder.dimensions());
        return dimensions;
    }

    @Override
    public List<NativeLandDimension> dimensions(String id) {
        List<NativeLandDimension> dimensions = new ArrayList<>();
        ServerLevel level = LandStems.level(server, id);
        if (level != null) {
            dimensions.add(loaded(level));
        }
        dimensions.addAll(encoder.dimensions(id));
        return dimensions;
    }

    private static NativeLandDimension loaded(ServerLevel level) {
        return new NativeLandDimension(level.dimension().identifier().toString(), level.getWorld(), level);
    }

    @Override
    public Object datapacks() {
        return server.getResourceManager();
    }

    @Override
    public LandFormat format() {
        return encoder.format();
    }

    @Override
    public LandTerrain terrain(NativeLandDimension dimension) {
        if (!(dimension.world() instanceof World world)) {
            return encoder.terrain(dimension);
        }
        ServerLevel level = ((CraftWorld) world).getHandle();
        return encoder.terrain(level.dimensionTypeRegistration(), level.getChunkSource().getGenerator(), wrapper -> {
            Object author = wrapper instanceof BiomeSource ? world.getBiomeProvider() : world.getGenerator();
            return author == null ? wrapper : author;
        });
    }

    @Override
    public Set<String> keys(String registry) {
        return encoder.keys(registry);
    }

    @Override
    public LandPart element(String registry, String key) {
        return encoder.element(registry, key);
    }

    @Override
    public String datapack(String registry, String key) {
        return LandEncoder.datapack(server.getResourceManager(), registry, key);
    }

    @Override
    public List<String> tag(String registry, String tag) {
        return encoder.tag(registry, tag);
    }
}
