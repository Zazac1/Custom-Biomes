package fr.zazac1.custombiomes.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.zazac1.custombiomes.BiomeProject;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Shipped vanilla templates, not the truncated generation data of a remote client registry. */
final class VanillaWorldgenCatalog {
    private static final JsonObject INDEX = index();
    static List<String> biomes() { return entries("biomes"); }
    static List<String> features() { return entries("placed_features"); }

    private static JsonObject index() {
        try (var stream = VanillaWorldgenCatalog.class.getResourceAsStream("/assets/custombiomes/catalog/worldgen.json")) {
            if (stream == null) throw new IllegalStateException("Missing vanilla worldgen index");
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (java.io.IOException error) { throw new IllegalStateException(error); }
    }

    private static List<String> entries(String key) {
        return INDEX.getAsJsonArray(key).asList().stream().map(value -> value.getAsString()).toList();
    }

    static JsonObject biome(String id) {
        if (!biomes().contains(id)) throw new IllegalArgumentException("Unknown vanilla biome: " + id);
        String path = "/data/minecraft/worldgen/biome/" + id.substring(id.indexOf(':') + 1) + ".json";
        try (var stream = VanillaWorldgenCatalog.class.getResourceAsStream(path)) {
            if (stream == null) throw new IllegalStateException("Missing Minecraft biome resource: " + path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (java.io.IOException error) { throw new IllegalStateException(error); }
    }

    static String biomeName(String id) {
        return Component.translatable("biome." + id.replace(':', '.')).getString();
    }

    static void applyBase(BiomeProject project, String id) {
        project.applyBase(id, biome(id));
    }

    private VanillaWorldgenCatalog() {}
}
