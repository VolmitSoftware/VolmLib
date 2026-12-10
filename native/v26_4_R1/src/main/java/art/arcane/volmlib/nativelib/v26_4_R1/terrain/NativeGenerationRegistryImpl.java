package art.arcane.volmlib.nativelib.v26_4_R1.terrain;

import art.arcane.volmlib.nativelib.terrain.NativeGenerationRegistry;
import com.mojang.serialization.Codec;
import java.io.IOException;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.DimensionType;

import java.util.Objects;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.CraftServer;
import java.util.function.Supplier;

public final class NativeGenerationRegistryImpl implements NativeGenerationRegistry {
    private static final String BIOME_REGISTRY = "minecraft:worldgen/biome";
    private static final String STRUCTURE_REGISTRY = "minecraft:worldgen/structure";
    private static final String DIMENSION_TYPE_REGISTRY = "minecraft:dimension_type";
    private static final String BLOCK_REGISTRY = "minecraft:block";
    private static final String ENTITY_TYPE_REGISTRY = "minecraft:entity_type";

    private final Supplier<RegistryAccess> registryAccess;
    public NativeGenerationRegistryImpl() {
        this(() -> ((CraftServer) Bukkit.getServer()).getServer().registryAccess());
    }

    public NativeGenerationRegistryImpl(Supplier<RegistryAccess> registryAccess) {
        this.registryAccess = Objects.requireNonNull(registryAccess, "registryAccess");
    }

    @Override
    public Definition definition(String registryKey, String resourceKey) {
        RegistryAccess access = Objects.requireNonNull(registryAccess.get(), "Minecraft registry access");
        return switch (registryKey) {
            case BIOME_REGISTRY -> presence(access, Registries.BIOME, registryKey, resourceKey);
            case STRUCTURE_REGISTRY -> presence(access, Registries.STRUCTURE, registryKey, resourceKey);
            case DIMENSION_TYPE_REGISTRY -> presence(
                    access,
                    Registries.DIMENSION_TYPE,
                    registryKey,
                    resourceKey
            );
            case BLOCK_REGISTRY -> presence(access, Registries.BLOCK, registryKey, resourceKey);
            case ENTITY_TYPE_REGISTRY -> presence(access, Registries.ENTITY_TYPE, registryKey, resourceKey);
            default -> throw new IllegalArgumentException("Unsupported generation registry: " + registryKey);
        };
    }

    @Override
    public Definition canonicalDefinition(String registryKey, String resourceKey, String sourceJson) {
        RegistryAccess access = Objects.requireNonNull(registryAccess.get(), "Minecraft registry access");
        return switch (registryKey) {
            case BIOME_REGISTRY -> canonicalize(access, Biome.DIRECT_CODEC, sourceJson);
            case DIMENSION_TYPE_REGISTRY -> canonicalize(access, DimensionType.DIRECT_CODEC, sourceJson);
            default -> throw new IllegalArgumentException(
                    "Registry does not accept generated JSON definitions: " + registryKey
            );
        };
    }

    @Override
    public Definition generatedDefinition(String registryKey, String resourceKey) {
        RegistryAccess access = Objects.requireNonNull(registryAccess.get(), "Minecraft registry access");
        return switch (registryKey) {
            case BIOME_REGISTRY -> exactRegistered(
                    access,
                    Registries.BIOME,
                    Biome.DIRECT_CODEC,
                    resourceKey
            );
            case DIMENSION_TYPE_REGISTRY -> exactRegistered(
                    access,
                    Registries.DIMENSION_TYPE,
                    DimensionType.DIRECT_CODEC,
                    resourceKey
            );
            default -> throw new IllegalArgumentException(
                    "Registry does not contain generated definitions: " + registryKey
            );
        };
    }

    private static <T> Definition presence(
            RegistryAccess access,
            ResourceKey<? extends Registry<T>> registryKey,
            String registryResourceKey,
            String resourceKey
    ) {
        Registry<T> registry = access.lookupOrThrow(registryKey);
        Identifier identifier = requireIdentifier(resourceKey);
        T value = registry.getValue(identifier);
        if (value == null) {
            throw new IllegalStateException("Missing registry definition " + registryKey.identifier()
                    + " / " + resourceKey + ".");
        }
        return Definition.resourceIdentity(registryResourceKey, resourceKey);
    }

    private static <T> Definition canonicalize(RegistryAccess access, Codec<T> codec, String sourceJson) {
        RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, access);
        try {
            Tag source = RegistryDefinitionJson.toNbt(RegistryDefinitionJson.read(Objects.requireNonNull(sourceJson, "sourceJson")));
            T decoded = codec.parse(ops, source).getOrThrow(IllegalArgumentException::new);
            Tag encoded = codec.encodeStart(ops, decoded).getOrThrow(IllegalStateException::new);
            return Definition.exactJson(RegistryDefinitionJson.encode(encoded));
        } catch (IOException failure) {
            throw new IllegalArgumentException("Invalid generated registry definition", failure);
        }
    }

    private static <T> Definition exactRegistered(
            RegistryAccess access,
            ResourceKey<? extends Registry<T>> registryKey,
            Codec<T> codec,
            String resourceKey
    ) {
        Registry<T> registry = access.lookupOrThrow(registryKey);
        Identifier identifier = requireIdentifier(resourceKey);
        T value = registry.getValue(identifier);
        if (value == null) {
            throw new IllegalStateException("Missing generated registry definition "
                    + registryKey.identifier() + " / " + resourceKey + ".");
        }
        RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, access);
        Tag encoded = codec.encodeStart(ops, value).getOrThrow(IllegalStateException::new);
        try {
            return Definition.exactJson(RegistryDefinitionJson.encode(encoded));
        } catch (IOException failure) {
            throw new IllegalStateException("Native registry definition cannot be encoded", failure);
        }
    }

    private static Identifier requireIdentifier(String resourceKey) {
        Identifier identifier = Identifier.tryParse(resourceKey);
        if (identifier == null) {
            throw new IllegalArgumentException("Invalid registry resource key: " + resourceKey);
        }
        return identifier;
    }

}
