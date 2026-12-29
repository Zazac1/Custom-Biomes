package fr.zazac1.custombiomes;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** V1 export metadata. IDs are candidates until resolved against a loaded registry. */
public record BiomePackIndex(List<Entry> biomes) {
    public static final String FILE = "custombiomes-export-report.json";
    public static final int VERSION = 1;
    public static final int MAX_BYTES = 1024 * 1024;
    public static final int MAX_BIOMES = 256;

    public record Entry(String id, String name, boolean replacesExisting, boolean surfaceOmitted) {}
    public BiomePackIndex { biomes = List.copyOf(biomes); }

    public static String path(String id) {
        if (!BiomeProject.validId(id) || id.length() > 200) throw new IllegalArgumentException("Invalid biome ID: " + id);
        int colon = id.indexOf(':');
        return "data/" + id.substring(0, colon) + "/worldgen/biome/" + id.substring(colon + 1) + ".json";
    }

    public static BiomePackIndex read(InputStream input) throws IOException {
        JsonObject report = BiomeJson.object(BiomeJson.read(input, MAX_BYTES));
        BiomeJson.version(report, "format_version", VERSION);
        BiomeJson.version(report, "data_format", BiomeDatapackExporter.DATA_FORMAT);
        if (!"26.3".equals(BiomeJson.string(report, "minecraft_version")))
            throw new IOException("Unsupported minecraft_version");
        if (!report.has("biomes") || !report.get("biomes").isJsonArray()) throw new IOException("Missing biomes");
        var entries = report.getAsJsonArray("biomes");
        if (entries.isEmpty() || entries.size() > MAX_BIOMES) throw new IOException("Invalid biome count");
        var seen = new HashSet<String>();
        var result = new ArrayList<Entry>();
        for (var element : entries) {
            if (!element.isJsonObject()) throw new IOException("Expected biome entry");
            var item = element.getAsJsonObject();
            String id = BiomeJson.string(item, "id");
            if (!BiomeProject.validId(id) || id.length() > 200 || !seen.add(id))
                throw new IOException("Invalid or duplicate biome ID: " + id);
            if (!flag(item, "placement_not_exported")) throw new IOException("Unsupported placement for " + id);
            result.add(new Entry(id, BiomeJson.string(item, "name"), flag(item, "replaces_existing"),
                    flag(item, "custom_surface_not_exported")));
        }
        return new BiomePackIndex(result);
    }

    private static boolean flag(JsonObject item, String key) throws IOException {
        var flag = item.get(key);
        if (flag == null || !flag.isJsonPrimitive() || !flag.getAsJsonPrimitive().isBoolean())
            throw new IOException("Missing or invalid " + key);
        return flag.getAsBoolean();
    }
}
