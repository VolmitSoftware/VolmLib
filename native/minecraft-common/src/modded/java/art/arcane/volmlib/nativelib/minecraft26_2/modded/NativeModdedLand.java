/*
 * Iris is a World Generator for Minecraft Servers
 * Copyright (c) 2026 Arcane Arts (Volmit Software)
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

package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import art.arcane.volmlib.nativelib.minecraft26_2.land.LandEncoder;
import art.arcane.volmlib.nativelib.minecraft26_2.land.LandStems;
import art.arcane.volmlib.nativelib.minecraft26_2.land.NativeLandGame;
import art.arcane.volmlib.nativelib.terrain.NativeWorld;
import art.arcane.volmlib.nativelib.terrain.land.NativeLandDimension;
import art.arcane.volmlib.nativelib.terrain.land.LandFormat;
import art.arcane.volmlib.nativelib.terrain.land.LandPart;
import art.arcane.volmlib.nativelib.terrain.land.LandTerrain;
import art.arcane.volmlib.nativelib.terrain.land.NativeLand;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The {@code world} of its loaded dimensions is a {@link NativeWorld}. */
public final class NativeModdedLand implements NativeLand {
    private final MinecraftServer server;
    private final LandEncoder encoder;

    public NativeModdedLand(NativeModdedServer server, NativeModdedLoader loader) {
        this.server = server.server();
        this.encoder = new LandEncoder(server.registryAccess(), new NativeLandGame(), loader::modOf);
    }

    /** The generator of a dimension, or what is behind it, when it is a {@code type}, else null. */
    public static <T> T generator(NativeLandDimension dimension, Class<T> type) {
        return dimension.world() instanceof NativeWorld world ? NativeWorldGenerators.find(world, type)
                : NativeWorldGenerators.find(LandStems.of(dimension).generator(), type);
    }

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
        return new NativeLandDimension(level.dimension().identifier().toString(), new ModdedPlatformWorld(level), level);
    }

    @Override
    public List<NativeLandDimension> originals(String id) {
        return encoder.originals(server.getResourceManager(), server.getWorldGenSettings().dimensions().dimensions(), id);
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
        if (!(dimension.world() instanceof NativeWorld world)) {
            return encoder.terrain(dimension);
        }
        ServerLevel level = (ServerLevel) world.nativeHandle();
        return encoder.terrain(level.dimensionTypeRegistration(), level.getChunkSource().getGenerator(), part -> part);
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
