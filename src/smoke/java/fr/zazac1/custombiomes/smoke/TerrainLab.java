package fr.zazac1.custombiomes.smoke;

import static fr.zazac1.custombiomes.smoke.BiomeCoreChecks.reject;
import static fr.zazac1.custombiomes.smoke.BiomeCoreChecks.require;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.zazac1.custombiomes.BiomeLibrary;
import fr.zazac1.custombiomes.BiomePackIndex;
import fr.zazac1.custombiomes.BiomeProject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Experimental companion to one known client export. No production pack or world writes. */
public final class TerrainLab {
    static final String DIM = "cb_lab:garden";
    public static final String BIOME = "custombiomes:validation_ddcb91ad";
    private static final Gson JSON = new Gson();
    private static final Set<String> MARKERS = Set.of("minecraft:red_concrete", "minecraft:orange_concrete",
            "minecraft:lime_concrete", "minecraft:cyan_concrete", "minecraft:purple_concrete");

    public static void main(String[] args) throws IOException {
        var dir = Path.of(args[0]).toRealPath();
        require(dir.getParent().equals(Path.of("").toRealPath()) && dir.getFileName().toString().matches("run-smoke-terrain-[0-9a-f]{8}")
                && !Files.exists(dir.resolve("lab-world")), "Expected a new disposable profile");
        var plan = new BiomeLibrary(dir, "global").projects().stream().filter(p -> p.id.equals(BIOME)).findFirst().orElseThrow();
        try (var input = new ZipFile(dir.resolve("client.zip").toFile())) {
            var definition = input.getInputStream(input.getEntry(BiomePackIndex.path(BIOME))).readAllBytes();
            // Compare serialized numeric forms, e.g. 0.4f and the decimal 0.4 emitted by the ZIP.
            require(JsonParser.parseString(JSON.toJson(plan.checkedDefinition())).equals(
                    JsonParser.parseString(new String(definition, StandardCharsets.UTF_8))),
                    "Library does not match the definition exported in the client");
            require(plan.customSurface && plan.soilDepth.equals("4"), "Expected the four-block subsoil fixture");
            var meta = input.getInputStream(input.getEntry("pack.mcmeta")).readAllBytes();
            var pack = JsonParser.parseString(new String(meta, StandardCharsets.UTF_8)).getAsJsonObject();
            pack.getAsJsonObject("pack").addProperty("description", "Isolated 26.3 terrain lab, requires client.zip");
            var settings = vanilla("noise_settings/overworld");
            require(settings.get("material_rule").getAsString().equals("minecraft:overworld"), "Unexpected 26.3 terrain");
            settings.addProperty("material_rule", DIM);
            var lab = plan.copy();
            lab.dimension = DIM;
            lab.placement = "checkerboard";
            lab.replacementBiome = "minecraft:plains";
            lab.distribution.checkerboardScale = "2";
            lab.topBlock = "minecraft:red_concrete";
            lab.underwaterBlock = "minecraft:orange_concrete";
            lab.underBlock = "minecraft:purple_concrete";
            var invalid = lab.copy();
            invalid.dimension = "minecraft:overworld";
            reject(() -> rule(invalid), "target");
            invalid.dimension = DIM;
            invalid.soilDepth = "17";
            reject(() -> rule(invalid), "soilDepth");
            invalid.soilDepth = "4";
            invalid.topBlock = "minecraft:water";
            reject(() -> rule(invalid), "marker");
            invalid.topBlock = lab.topBlock;
            invalid.placement = "climate";
            reject(() -> rule(invalid), "source");
            write(dir.resolve("first.zip"), lab, pack, settings);
            lab.topBlock = "minecraft:lime_concrete";
            lab.underwaterBlock = "minecraft:cyan_concrete";
            write(dir.resolve("second.zip"), lab, pack, settings);
            require(plan.dimension.equals("minecraft:overworld") && plan.placement.equals("replace"), "Client plan mutated");
            System.out.println("PASS matched client ZIP, refused foreign target, depth, block and mode, prepared both lab revisions");
        }
    }

    private static JsonObject vanilla(String name) throws IOException {
        try (var input = TerrainLab.class.getResourceAsStream("/data/minecraft/worldgen/" + name + ".json")) {
            if (input == null) throw new IOException("Missing 26.3 resource " + name);
            return JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static void write(Path path, BiomeProject p, JsonObject meta, JsonObject settings) throws IOException {
        var material = rule(p);
        var source = p.distribution.source(p.placement, p.id, p.replacementBiome);
        var dimension = Map.of("type", "minecraft:overworld", "generator",
                Map.of("type", "minecraft:noise", "settings", DIM, "biome_source", source));
        try (var out = new ZipOutputStream(Files.newOutputStream(path, StandardOpenOption.CREATE_NEW))) {
            entry(out, "pack.mcmeta", meta);
            entry(out, "data/cb_lab/dimension/garden.json", dimension);
            entry(out, "data/cb_lab/worldgen/noise_settings/garden.json", settings);
            entry(out, "data/cb_lab/worldgen/material_rule/garden.json", material);
        }
    }

    private static void entry(ZipOutputStream out, String key, Object value) throws IOException {
        var entry = new ZipEntry(key);
        entry.setTime(0);
        out.putNextEntry(entry);
        out.write(JSON.toJson(value).getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }

    private static Object rule(BiomeProject p) throws IOException {
        p.checkedDefinition();
        if (!DIM.equals(p.dimension) || !BIOME.equals(p.id) || p.overridesExisting || !p.customSurface)
            throw new IOException("Invalid test target");
        if (!p.placement.equals("checkerboard") || !p.replacementBiome.equals("minecraft:plains")
                || !p.distribution.checkerboardScale.equals("2")) throw new IOException("Unexpected source");
        if (!MARKERS.containsAll(List.of(p.topBlock, p.underBlock, p.underwaterBlock))) throw new IOException("Unknown marker");
        var depth = vanilla("material_condition/on_floor");
        require(!depth.get("add_surface_depth").getAsBoolean() && depth.get("secondary_depth_range").getAsInt() == 0,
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
            require(stage.getAsJsonObject("if_true").get("type").getAsString().equals("minecraft:above_preliminary_surface"),
                    "Unexpected surface guard");
            stage.add("then_run", JSON.toJsonTree(sequence(local, "minecraft:overworld/surface")));
            found++;
        }
        require(found == 1, "Ambiguous surface stage");
        return pipeline;
    }

    private static Object sequence(Object... rules) { return Map.of("type", "minecraft:sequence", "sequence", List.of(rules)); }
    private static Object block(String id) { return Map.of("type", "minecraft:block", "result_state", id); }
    private static Object when(Object condition, Object rule) {
        return Map.of("type", "minecraft:condition", "if_true", condition, "then_run", rule);
    }
}
