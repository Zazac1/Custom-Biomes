package fr.zazac1.custombiomes;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.levelgen.carver.WorldCarver;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/** Preflight against frozen server registries. No installation, disk access or chunk generation. */
public final class BiomeGeneration {
    public static Biome require(RegistryAccess registries, String id) throws IOException {
        if (!BiomeProject.validId(id)) throw new IOException("Invalid biome reference: " + id);
        return registries.lookupOrThrow(Registries.BIOME).getOptional(Identifier.parse(id))
                .orElseThrow(() -> new IOException("Unknown biome: " + id));
    }

    /** BiomeGenerationSettings promotes partial results. Inspect both lists before that can lose entries. */
    public static Biome decode(RegistryAccess registries, String id, JsonObject definition) throws IOException {
        return decodeLoaded(registries, id, definition);
    }

    public static Biome decodeLoaded(net.minecraft.core.HolderLookup.Provider registries, String id,
                                     JsonObject definition) throws IOException {
        var ops = RegistryOps.create(JsonOps.INSTANCE, registries);
        strict(WorldCarver.LIST_CODEC, ops, definition.get("carvers"), id + ".carvers");
        strict(PlacedFeature.LIST_OF_LISTS_CODEC, ops, definition.get("features"), id + ".features");
        return strict(Biome.DIRECT_CODEC, ops, definition, id);
    }

    private static <T> T strict(Codec<T> codec, RegistryOps<JsonElement> ops, JsonElement value,
                                String location) throws IOException {
        if (value == null || value.isJsonNull()) throw new IOException(location + ": missing value");
        try {
            var result = codec.parse(ops, value);
            if (result.error().isPresent()) throw new IOException(location + ": " + result.error().get().message());
            return result.getOrThrow();
        } catch (RuntimeException error) { throw new IOException(location + ": cannot decode " + error.getMessage(), error); }
    }

    /** Validate one proposed source at a time. Never combine unrelated dimensions' decorations. */
    public static void validateSource(RegistryAccess registries, List<BiomeProject> staged,
                                      Collection<String> sourceIds) throws IOException {
        if (sourceIds.isEmpty()) throw new IOException("Missing source biomes");
        var candidates = new LinkedHashMap<String, Biome>();
        for (BiomeProject project : staged) {
            var definition = project.checkedDefinition();
            boolean exists = registries.lookupOrThrow(Registries.BIOME).containsKey(Identifier.parse(project.id));
            if (project.overridesExisting != exists)
                throw new IOException(project.id + (exists ? ": biome already registered" : ": missing override target"));
            if (project.customSurface) {
                var blocks = registries.lookupOrThrow(Registries.BLOCK);
                for (String id : List.of(project.topBlock, project.underBlock, project.underwaterBlock)) {
                    if (!blocks.containsKey(Identifier.parse(id))) throw new IOException(project.id + ": unknown surface block " + id);
                }
            }
            if (candidates.putIfAbsent(project.id, decode(registries, project.id, definition)) != null)
                throw new IOException("Duplicate staged biome: " + project.id);
        }
        var selected = new LinkedHashMap<String, Biome>();
        for (String id : sourceIds) {
            Biome candidate = candidates.get(id);
            selected.put(id, candidate == null ? require(registries, id) : candidate);
        }
        try {
            FeatureSorter.buildFeaturesPerStep(List.copyOf(selected.values()), b -> b.getGenerationSettings().features(), false);
        } catch (IllegalStateException error) {
            throw new IOException("Decoration order cycle in " + selected.keySet(), error);
        }
    }

    private BiomeGeneration() {}
}
