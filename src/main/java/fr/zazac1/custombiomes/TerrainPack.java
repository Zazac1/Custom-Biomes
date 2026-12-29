package fr.zazac1.custombiomes;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Private to an isolated preview. No dimension override, functions, or changes to V1 exports. */
public final class TerrainPack {
    public static final String SETTINGS = "custombiomes_preview:garden";
    public static final String FILE = "custombiomes-preview.zip";
    private static final Gson JSON = new Gson();
    private static final Set<String> SOILS = Set.of("grass_block", "dirt", "coarse_dirt", "rooted_dirt",
            "mycelium", "podzol", "moss_block", "mud", "packed_mud", "clay", "sand", "red_sand",
            "sandstone", "red_sandstone", "gravel", "stone", "andesite", "diorite", "granite", "tuff",
            "calcite", "deepslate", "basalt", "blackstone", "terracotta", "snow_block", "packed_ice",
            "netherrack", "end_stone", "soul_soil", "crimson_nylium", "warped_nylium");

    private TerrainPack() {}

    public static boolean soil(String id) {
        return id.startsWith("minecraft:") && (SOILS.contains(id.substring(10))
                || id.matches("minecraft:(white|orange|magenta|light_blue|yellow|lime|pink|gray|light_gray|cyan|purple|blue|brown|green|red|black)_(concrete|terracotta)"));
    }

    private static void check(boolean valid, String reason) throws IOException {
        if (!valid) throw new IOException(reason);
    }

    public static void write(Path path, BiomeProject p, String description) throws IOException {
        var definition = p.checkedDefinition();
        check(!p.overridesExisting && !p.id.startsWith("minecraft:") && p.customSurface, "Expected new custom surface");
        check((p.placement.equals("checkerboard") || (p.placement.equals("climate")
                && PreviewClimate.CONTROL.equals(p.replacementBiome))) && !p.id.equals(p.replacementBiome), "Expected two biome IDs");
        for (String id : List.of(p.topBlock, p.underBlock, p.underwaterBlock)) check(soil(id), "Unsafe material " + id);
        var settings = vanilla("noise_settings/overworld");
        check(settings.get("material_rule").getAsString().equals("minecraft:overworld"), "Unexpected 26.3 terrain");
        settings.addProperty("material_rule", SETTINGS);
        var material = rule(p);
        var format = List.of(BiomeDatapackExporter.DATA_FORMAT, 0);
        try (var out = new ZipOutputStream(Files.newOutputStream(path, StandardOpenOption.CREATE_NEW))) {
            entry(out, "pack.mcmeta", Map.of("pack", Map.of("description", description,
                    "min_format", format, "max_format", format)));
            entry(out, BiomePackIndex.path(p.id), definition);
            entry(out, "data/custombiomes_preview/worldgen/noise_settings/garden.json", settings);
            entry(out, "data/custombiomes_preview/worldgen/material_rule/garden.json", material);
        }
    }

    private static void entry(ZipOutputStream out, String key, Object value) throws IOException {
        var bytes = JSON.toJson(value).getBytes(StandardCharsets.UTF_8);
        check(bytes.length <= BiomeJson.MAX_BYTES, "Preview data too large");
        var entry = new ZipEntry(key);
        entry.setTime(0);
        out.putNextEntry(entry);
        out.write(bytes);
        out.closeEntry();
    }

    private static JsonObject vanilla(String name) throws IOException {
        try (var input = TerrainPack.class.getResourceAsStream("/data/minecraft/worldgen/" + name + ".json")) {
            if (input == null) throw new IOException("Missing 26.3 resource " + name);
            return JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static Object rule(BiomeProject p) throws IOException {
        var depth = vanilla("material_condition/on_floor");
        check(!depth.get("add_surface_depth").getAsBoolean() && depth.get("secondary_depth_range").getAsInt() == 0,
                "Nonconstant floor depth");
        // The native test is stoneDepth <= 1 + offset. The UI specifies thickness BELOW the top.
        depth.addProperty("offset", Integer.parseInt(p.soilDepth));
        var top = when("minecraft:on_floor", sequence(when("minecraft:not_underwater", block(p.topBlock)), block(p.underwaterBlock)));
        var local = when(Map.of("type", "minecraft:biome", "biome_is", p.id), sequence(top, when(depth, block(p.underBlock))));
        // Preserve the vanilla order (bedrock, veins, surface, underground) in this isolated settings copy.
        var pipeline = vanilla("material_rule/overworld");
        int found = 0;
        for (var item : pipeline.getAsJsonArray("sequence")) {
            if (!item.isJsonObject()) continue;
            var stage = item.getAsJsonObject();
            if (!stage.has("then_run") || !stage.get("then_run").isJsonPrimitive()
                    || !stage.get("then_run").getAsString().equals("minecraft:overworld/surface")) continue;
            check(stage.getAsJsonObject("if_true").get("type").getAsString().equals("minecraft:above_preliminary_surface"),
                    "Unexpected surface guard");
            stage.add("then_run", JSON.toJsonTree(sequence(local, "minecraft:overworld/surface")));
            found++;
        }
        check(found == 1, "Ambiguous surface stage");
        return pipeline;
    }

    private static Object sequence(Object... rules) { return Map.of("type", "minecraft:sequence", "sequence", List.of(rules)); }
    private static Object block(String id) { return Map.of("type", "minecraft:block", "result_state", id); }
    private static Object when(Object condition, Object rule) {
        return Map.of("type", "minecraft:condition", "if_true", condition, "then_run", rule);
    }
}
