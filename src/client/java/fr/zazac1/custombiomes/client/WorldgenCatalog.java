package fr.zazac1.custombiomes.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.zazac1.custombiomes.BiomeProject;
import fr.zazac1.custombiomes.WorldgenDiscovery;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.chat.Component;

/** Immutable view tied to one editor target. Never uses the generation-stripped remote client registry. */
final class WorldgenCatalog {
    private final WorldgenDiscovery.Catalog data;
    private final Set<String> biomes;
    private final Set<String> features;
    private final Map<String, WorldgenDiscovery.Dimension> dimensions;
    private final boolean live;

    WorldgenCatalog(EditorTarget target) {
        var loaded = WorldgenDiscovery.loaded();
        live = loaded != null && !target.isGlobal() && EditorTarget.world(loaded.world(), "").id().equals(target.id());
        data = live ? loaded : WorldgenDiscovery.installed();
        biomes = new HashSet<>(data.biomes()); features = new HashSet<>(data.features());
        dimensions = new HashMap<>(data.dimensions());
        if (!live) {
            biomes.addAll(VanillaWorldgenCatalog.biomes()); features.addAll(VanillaWorldgenCatalog.features());
            vanillaDimensions().forEach(dimensions::putIfAbsent);
        }
    }

    boolean live() { return live; }
    boolean hasBiome(String id) { return biomes.contains(id); }
    boolean hasFeature(String id) { return features.contains(id); }
    boolean hasDimension(String id) { return dimensions.containsKey(id); }
    int unreadable() { return data.unreadable(); }
    List<String> biomes() { return biomes.stream().sorted().toList(); }
    List<String> features() { return features.stream().sorted().toList(); }
    List<String> dimensions() { return dimensions.keySet().stream().sorted().toList(); }
    WorldgenDiscovery.Dimension dimension(String id) { return dimensions.get(id); }
    List<String> dimensionBiomes(String id) {
        var dimension = dimension(id);
        return live && dimension != null && !dimension.source().equals("unknown") ? dimension.biomes().stream().sorted().toList() : biomes();
    }
    String statusKey() { return live ? "custombiomes.discovery.loaded" : "custombiomes.discovery.installed"; }

    /** Exact structural comparison only. An ID or a pack report alone does not prove a match. */
    String comparison(BiomeProject p) {
        if (!live) return "registry.unknown";
        if (!hasBiome(p.id)) return "registry.absent";
        try {
            // Normalize Java floats through the exported JSON spelling (e.g. 0.4f versus 0.4).
            return template(p.id).equals(JsonParser.parseString(p.checkedDefinition().toString())) ? "registry.match" : "registry.diff";
        } catch (java.io.IOException | RuntimeException error) { return "registry.unknown"; }
    }

    void applyBase(BiomeProject project, String id) {
        project.applyBase(id, template(id));
    }

    private JsonObject template(String id) {
        if (!biomes.contains(id)) throw new IllegalArgumentException("Unknown biome " + id);
        String json = data.templates().get(id);
        if (json != null) return JsonParser.parseString(json).getAsJsonObject();
        if (!live && VanillaWorldgenCatalog.biomes().contains(id) && !data.biomes().contains(id)) return VanillaWorldgenCatalog.biome(id);
        throw new IllegalStateException("Template unavailable or ambiguous; open the local world to inspect the effective registry");
    }

    static String name(String id, boolean dimension) {
        String key = (dimension ? "dimension." : "biome.") + id.replace(':', '.').replace('/', '.');
        String translated = Component.translatable(key).getString();
        return translated.equals(key) ? id.substring(id.indexOf(':') + 1) : translated;
    }

    private static Map<String, WorldgenDiscovery.Dimension> vanillaDimensions() {
        Map<String, WorldgenDiscovery.Dimension> result = new HashMap<>();
        try (var stream = WorldgenCatalog.class.getResourceAsStream("/data/minecraft/worldgen/world_preset/normal.json")) {
            if (stream == null) return result;
            var root = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var entry : root.getAsJsonObject("dimensions").entrySet()) {
                var generator = entry.getValue().getAsJsonObject().getAsJsonObject("generator");
                var source = generator.getAsJsonObject("biome_source");
                result.put(entry.getKey(), new WorldgenDiscovery.Dimension(entry.getKey(), generator.get("type").getAsString(),
                        source.get("type").getAsString(), Set.of(), source.toString()));
            }
        } catch (java.io.IOException | RuntimeException error) {
            fr.zazac1.custombiomes.CustomBiomesMod.LOGGER.warn("Cannot read the vanilla world preset", error);
        }
        return result;
    }
}
