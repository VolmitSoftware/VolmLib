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

import art.arcane.volmlib.nativelib.minecraft26_2.modded.ModdedPlatformWorld;

import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeJigsawMetadata;

import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeStructureGenerationKeys;
import art.arcane.volmlib.nativelib.minecraft26_2.terrain.NativeStructureFactory;
import art.arcane.volmlib.nativelib.terrain.JigsawSourceMetadata;
import art.arcane.volmlib.nativelib.terrain.NativeWorld;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

public final class NativeStructureOperations {
    private final Supplier<NativeModdedServer> server;

    public NativeStructureOperations(Supplier<NativeModdedServer> server) {
        this.server = Objects.requireNonNull(server);
    }

    public List<String> structureKeys() {
        return registryKeys(Registries.STRUCTURE);
    }

    public List<String> jigsawStructureKeys() {
        List<String> keys = new ArrayList<>();
        MinecraftServer instance = requireServer("read registered jigsaw structures");
        Registry<Structure> structures = instance.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (Map.Entry<ResourceKey<Structure>, Structure> entry : structures.entrySet()) {
            if (entry.getValue() instanceof JigsawStructure) {
                keys.add(entry.getKey().location().toString());
            }
        }
        return keys;
    }

    public List<String> templatePoolKeys() {
        return registryKeys(Registries.TEMPLATE_POOL);
    }

    public JigsawSourceMetadata jigsawSourceMetadata(String structureKey) {
        MinecraftServer instance = requireServer("resolve live jigsaw metadata for registered structure '"
                + structureKey + "'");
        try {
            ResourceLocation identifier = ResourceLocation.tryParse(structureKey);
            if (identifier == null) {
                throw new IllegalArgumentException("Invalid registered structure key: " + structureKey);
            }
            Registry<Structure> registry = instance.registryAccess().registryOrThrow(Registries.STRUCTURE);
            Structure structure = registry.get(identifier);
            if (structure == null) {
                throw new IllegalArgumentException("Registered structure does not exist: " + structureKey);
            }
            if (!(structure instanceof JigsawStructure jigsaw)) {
                throw new IllegalArgumentException("Registered structure is not a jigsaw: " + structureKey);
            }
            return NativeJigsawMetadata.sourceMetadata(
                    instance.registryAccess(), instance.getStructureManager(), jigsaw);
        } catch (RuntimeException error) {
            throw new IllegalStateException("Failed to resolve live jigsaw metadata for registered structure '"
                    + structureKey + "' from the modded structure registry", error);
        }
    }

    public int templatePoolHorizontalSpan(String templatePoolKey) {
        MinecraftServer instance = requireServer("resolve the live horizontal span for registered template pool '"
                + templatePoolKey + "'");
        try {
            return NativeJigsawMetadata.templatePoolHorizontalSpan(
                    instance.registryAccess(), instance.getStructureManager(), templatePoolKey);
        } catch (RuntimeException error) {
            throw new IllegalStateException("Failed to resolve the live horizontal span for registered "
                    + "template pool '" + templatePoolKey + "' from the modded template-pool registry", error);
        }
    }

    public int jigsawStartPoolHorizontalSpan(String structureKey, String templatePoolKey) {
        MinecraftServer instance = requireServer("resolve the effective start-pool span for registered jigsaw '"
                + structureKey + "'");
        try {
            ResourceLocation identifier = ResourceLocation.tryParse(structureKey);
            if (identifier == null) {
                throw new IllegalArgumentException("Invalid registered structure key: " + structureKey);
            }
            Structure structure = instance.registryAccess().registryOrThrow(Registries.STRUCTURE)
                    .get(identifier);
            if (!(structure instanceof JigsawStructure jigsaw)) {
                throw new IllegalArgumentException("Registered structure is not a jigsaw: " + structureKey);
            }
            return NativeJigsawMetadata.jigsawStartPoolHorizontalSpan(
                    instance.registryAccess(), instance.getStructureManager(), jigsaw, templatePoolKey);
        } catch (RuntimeException error) {
            throw new IllegalStateException("Failed to resolve the effective start-pool span for registered "
                    + "jigsaw structure '" + structureKey + "' and pool '" + templatePoolKey
                    + "' from the modded registries", error);
        }
    }

    public List<String> structureSetKeys() {
        return registryKeys(Registries.STRUCTURE_SET);
    }

    public List<String> structureBiomeKeys(String structureKey) {
        List<String> keys = new ArrayList<>();
        MinecraftServer instance = requireServer("resolve biome keys for registered structure '" + structureKey + "'");
        try {
            ResourceLocation identifier = ResourceLocation.tryParse(structureKey);
            if (identifier == null) {
                throw new IllegalArgumentException("Registered structure key is invalid: " + structureKey);
            }
            Registry<Structure> registry = instance.registryAccess().registryOrThrow(Registries.STRUCTURE);
            Structure structure = registry.get(identifier);
            if (structure == null) {
                throw new IllegalArgumentException("Registered structure does not exist: " + structureKey);
            }
            boolean hasFilterEntries = false;
            for (Holder<Biome> holder : structure.biomes()) {
                hasFilterEntries = true;
                Optional<ResourceKey<Biome>> key = holder.unwrapKey();
                if (key.isPresent()) {
                    keys.add(key.get().location().toString());
                }
            }
            // An empty biome filter is legal datapack content (opt-in structures whose tags only
            // reference absent modded biomes); the structure is unreachable, not an error state.
            if (keys.isEmpty() && hasFilterEntries) {
                throw new IllegalStateException("Registered structure '" + structureKey
                        + "' has biome filter entries but none resolve to registered biome keys");
            }
        } catch (RuntimeException error) {
            throw new IllegalStateException("Failed to resolve biome keys for registered structure '"
                    + structureKey + "' from the modded structure registry", error);
        }
        return keys;
    }

    public List<String> reachableStructureKeys(NativeWorld world) {
        ServerLevel level = requireLevel(world, "resolve reachable structures");
        try {
            BiomeSource source = level.getChunkSource().getGenerator().getBiomeSource();
            Set<String> possibleBiomes = possibleBiomeKeys(source);
            return new ArrayList<>(NativeStructureGenerationKeys.reachable(level, possibleBiomes));
        } catch (RuntimeException error) {
            throw new IllegalStateException("Failed to resolve reachable structures for modded level '"
                    + level.dimension().location() + "'", error);
        }
    }

    public List<String> possibleBiomeKeys(NativeWorld world) {
        List<String> keys = new ArrayList<>();
        ServerLevel level = requireLevel(world, "resolve possible structure biome keys");
        try {
            keys.addAll(possibleBiomeKeys(level.getChunkSource().getGenerator().getBiomeSource()));
        } catch (RuntimeException error) {
            throw new IllegalStateException("Failed to resolve possible structure biome keys for modded level '"
                    + level.dimension().location() + "'", error);
        }
        return keys;
    }

    private static Set<String> possibleBiomeKeys(BiomeSource source) {
        if (source == null) {
            throw new IllegalStateException("Minecraft chunk generator has no biome source");
        }
        Set<String> keys = new LinkedHashSet<>();
        for (Holder<Biome> holder : source.possibleBiomes()) {
            Optional<ResourceKey<Biome>> key = holder.unwrapKey();
            if (key.isPresent()) {
                keys.add(key.get().location().toString());
            }
        }
        if (keys.isEmpty()) {
            throw new IllegalStateException("Minecraft biome source exposes no registered possible biomes");
        }
        return keys;
    }

    private static ServerLevel level(NativeWorld world) {
        return world instanceof ModdedPlatformWorld moddedWorld ? moddedWorld.level() : null;
    }

    private <T> List<String> registryKeys(ResourceKey<Registry<T>> registryKey) {
        List<String> keys = new ArrayList<>();
        MinecraftServer instance = requireServer("read registry '" + registryKey.location() + "'");
        try {
            Registry<T> registry = instance.registryAccess().registryOrThrow(registryKey);
            for (ResourceLocation identifier : registry.keySet()) {
                keys.add(identifier.toString());
            }
        } catch (RuntimeException error) {
            throw new IllegalStateException("Failed to read modded registry '"
                    + registryKey.location() + "'", error);
        }
        return keys;
    }

    private MinecraftServer requireServer(String operation) {
        MinecraftServer instance;
        try {
            NativeModdedServer host = server.get();
            instance = host == null ? null : host.server();
        } catch (RuntimeException error) {
            throw new IllegalStateException("Failed to access the Minecraft server to " + operation, error);
        }
        if (instance == null) {
            throw new IllegalStateException("Cannot " + operation + " before the Minecraft server is available");
        }
        return instance;
    }

    private static ServerLevel requireLevel(NativeWorld world, String operation) {
        ServerLevel level = level(world);
        if (level == null) {
            throw new IllegalStateException("Cannot " + operation
                    + " without a bound modded ServerLevel");
        }
        return level;
    }
}
