package fr.zazac1.custombiomes.smoke;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import fr.zazac1.custombiomes.BiomeProject;
import fr.zazac1.custombiomes.BiomeGeneration;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;

/** Parse projected blueprints with Minecraft's real worldgen codecs and server registries. */
final class BiomeProjectCodecChecks {
    static int run(MinecraftServer server) throws Exception {
        JsonObject index = json("/assets/custombiomes/catalog/worldgen.json");
        var ops = RegistryOps.create(JsonOps.INSTANCE, server.registryAccess());
        int checked = 0;
        for (var entry : index.getAsJsonArray("biomes")) {
            String id = entry.getAsString();
            JsonObject base = json("/data/minecraft/worldgen/biome/" + id.substring(id.indexOf(':') + 1) + ".json");
            BiomeProject project = new BiomeProject();
            project.baseBiome = id;
            project.name = "Codec validation";
            project.baseData = base;
            project.temperature = "2.25";
            project.downfall = "0.7";
            project.waterColor = "#112233";
            project.skyColor = "#99aabb";
            project.grassColor = "#228844";
            String unchanged = base.toString();
            JsonObject projection = project.biomeJson();
            Biome decoded = BiomeGeneration.decode(server.registryAccess(), id, project.checkedDefinition());
            require((decoded.getWaterColor() & 0xFFFFFF) == 0x112233 && decoded.getBaseTemperature() == 2.25F,
                    "Overrides lost for " + id + "; water=" + Integer.toHexString(decoded.getWaterColor())
                            + "; temperature=" + decoded.getBaseTemperature());
            require(base.toString().equals(unchanged), "Template mutated for " + id);
            require(base.get("carvers").equals(projection.get("carvers")), "Carvers changed for " + id);
            require(base.get("features").equals(projection.get("features")), "Feature order changed for " + id);
            require(!projection.has("top_block") && !projection.has("surface_rule") && !projection.has("name"), "Blueprint data leaked into biome JSON");
            project.inheritFeatures = false;
            JsonObject empty = project.biomeJson();
            require(empty.getAsJsonArray("features").size() == 11, "Expected eleven decoration steps");
            Biome.DIRECT_CODEC.parse(ops, empty).getOrThrow();
            project.addedFeatures.add(new BiomeProject.Feature("minecraft:ore_diamond", 6));
            Biome.DIRECT_CODEC.parse(ops, project.biomeJson()).getOrThrow();
            checked++;
        }
        require(!BiomeProject.finiteFloat("NaN") && !BiomeProject.finiteFloat("Infinity"), "Nonfinite numbers accepted");
        require(BiomeProject.finiteFloat("-0.7") && BiomeProject.finiteFloat("2.25"), "Finite climate rejected");
        require(!BiomeProject.validId("bad id") && !BiomeProject.validId("test:../escape"), "Invalid identifier accepted");
        return checked;
    }

    private static JsonObject json(String path) throws Exception {
        try (var stream = BiomeProjectCodecChecks.class.getResourceAsStream(path)) {
            if (stream == null) throw new IllegalStateException("Resource not found: " + path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
    private static void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
    private BiomeProjectCodecChecks() {}
}
