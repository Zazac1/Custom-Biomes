package fr.zazac1.custombiomes.smoke;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import fr.zazac1.custombiomes.BiomeDistribution;
import fr.zazac1.custombiomes.BiomeProject;
import fr.zazac1.custombiomes.WorldgenDiscovery;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;

/** Real loaded registries, mod data fixture and vanilla biome-source codecs; no generator mutation. */
final class WorldgenDiscoveryChecks {
    static void run(MinecraftServer server) {
        String fixture = "custombiomes_smoke:catalog_fixture";
        var catalog = WorldgenDiscovery.capture(server);
        require(catalog.biomes().contains(fixture), "Non-vanilla biome was not detected");
        require(catalog.features().contains(fixture), "Non-vanilla placed feature was not detected");
        require(WorldgenDiscovery.installed().biomes().contains(fixture), "Installed resource scan missed the mod fixture");
        require(catalog.templates().containsKey(fixture), "Complete runtime template is missing");
        var dimension = catalog.dimensions().get(fixture);
        require(dimension != null && dimension.biomes().equals(java.util.Set.of(fixture)), "Per-dimension possible biomes incorrect");
        require(dimension.source().equals("minecraft:fixed") && dimension.generator().equals("minecraft:noise"), "Source/generator identification incorrect");
        require(catalog.world().equals(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize()), "World identity incorrect");
        var ops = RegistryOps.create(JsonOps.INSTANCE, server.registryAccess());
        Biome.DIRECT_CODEC.parse(ops, JsonParser.parseString(catalog.templates().get(fixture))).getOrThrow();
        BiomeSource.CODEC.parse(ops, JsonParser.parseString(dimension.sourceJson())).getOrThrow();
        BiomeDistribution plan = new BiomeDistribution();
        var fixed = BiomeSource.CODEC.parse(ops, plan.source("single", fixture, "minecraft:plains")).getOrThrow();
        require(fixed.possibleBiomes().size() == 1, "Fixed projection contains extra biomes");
        var checkerboard = BiomeSource.CODEC.parse(ops, plan.source("checkerboard", fixture, "minecraft:plains")).getOrThrow();
        require(checkerboard.possibleBiomes().size() == 2, "Checkerboard projection lost a biome");
        JsonObject multi = new JsonObject(); multi.addProperty("type", "minecraft:multi_noise");
        JsonArray entries = new JsonArray(); entries.add(plan.climateEntry(fixture)); multi.add("biomes", entries);
        BiomeSource.CODEC.parse(ops, multi).getOrThrow();
        plan.minimum.set(0, "1"); plan.maximum.set(0, "-1"); require(!plan.valid(), "Reversed climate range accepted");
        plan.minimum.set(0, "-2.1"); plan.maximum.set(0, "1"); require(!plan.valid(), "Out-of-codec climate accepted");
        plan.minimum.set(0, "-1"); plan.offset = "NaN"; require(!plan.valid(), "Nonfinite offset accepted");
        plan.offset = "1.1"; require(!plan.valid(), "Offset above codec range accepted");
        plan.offset = "0"; plan.checkerboardScale = "13"; require(!plan.valid(), "Editor scale limit ignored");
        plan.checkerboardScale = "2"; require(plan.valid(), "Valid plan rejected");
        var old = new Gson().toJsonTree(new BiomeProject()).getAsJsonObject(); old.remove("distribution");
        require(new Gson().fromJson(old, BiomeProject.class).distribution.valid(), "Old projects did not receive distribution defaults");
        require(WorldgenDiscovery.loaded() != null && WorldgenDiscovery.loaded().world().equals(catalog.world()), "Lifecycle snapshot is missing");
    }
    private static void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
}
