package fr.zazac1.custombiomes.smoke;

import static fr.zazac1.custombiomes.smoke.BiomeCoreChecks.reject;
import static fr.zazac1.custombiomes.smoke.BiomeCoreChecks.require;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import fr.zazac1.custombiomes.BiomeGeneration;
import fr.zazac1.custombiomes.BiomeProject;
import fr.zazac1.custombiomes.WorldgenDiscovery;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.BiomeSource;

/** Only the dedicated, isolated V1 fixture prepared by validation/test-biome-core.ps1. */
final class BiomeCoreServerChecks {
    static void run(MinecraftServer server) throws IOException {
        var game = FabricLoader.getInstance().getGameDir();
        require(game.getFileName().toString().startsWith("run-smoke-core-") && Files.isRegularFile(game.resolve("missing-source.json")),
                "Expected the isolated core profile");
        require(!FabricLoader.getInstance().isModLoaded("customdimensions"), "Unexpected partner dependency");
        var registries = server.registryAccess();
        var audit = WorldgenDiscovery.audit();
        require(audit != null && audit.checked().keySet().equals(Set.of("custombiomes_beta:mist_forest",
                "minecraft:plains", "example:mist_forest")), "Incomplete audit: " + audit);
        require(audit.problems().size() == 1 && audit.problems().getFirst().contains("example:missing"),
                "Invalid index was not isolated: " + audit);
        var negative = JsonParser.parseString(Files.readString(game.resolve("missing-source.json"))).getAsJsonObject();
        var missing = negative.get("biome").getAsString();
        reject(() -> BiomeGeneration.require(registries, missing), missing);
        require(BiomeSource.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, registries), negative).error().isPresent(),
                "Native source accepted missing biome");
        var original = JsonParser.parseString(WorldgenDiscovery.loaded().templates().get("minecraft:plains")).getAsJsonObject();
        var project = new BiomeProject();
        project.applyBase("minecraft:plains", original);
        project.id = "example:staged";
        project.name = "Staged";
        project.customSurface = true;
        var selected = List.of(project.id, "minecraft:plains", project.id);
        BiomeGeneration.validateSource(registries, List.of(project), selected);
        reject(() -> BiomeGeneration.validateSource(registries, List.of(project), List.of(missing)), missing);
        var bad = project.copy();
        bad.topBlock = missing;
        reject(() -> BiomeGeneration.validateSource(registries, List.of(bad), selected), "surface block");
        bad.topBlock = project.topBlock;
        bad.id = "minecraft:plains";
        reject(() -> BiomeGeneration.validateSource(registries, List.of(bad), selected), "already registered");
        bad.overridesExisting = true;
        BiomeGeneration.validateSource(registries, List.of(bad), List.of(bad.id));
        bad.id = bad.baseBiome = missing;
        reject(() -> BiomeGeneration.validateSource(registries, List.of(bad), selected), "missing override target");
        var feature = project.biomeJson();
        feature.getAsJsonArray("features").get(6).getAsJsonArray().add(missing);
        reject(() -> BiomeGeneration.decode(registries, project.id, feature), ".features");
        reject(() -> BiomeGeneration.decode(registries, project.id, feature), missing);
        var carver = project.biomeJson();
        carver.getAsJsonArray("carvers").add(missing);
        reject(() -> BiomeGeneration.decode(registries, project.id, carver), ".carvers");
        reject(() -> BiomeGeneration.decode(registries, project.id, carver), missing);
        var cycle = project.copy();
        var ores = cycle.baseData.getAsJsonArray("features").get(6).getAsJsonArray();
        var first = ores.get(0);
        ores.set(0, ores.get(1));
        ores.set(1, first);
        BiomeGeneration.validateSource(registries, List.of(cycle), List.of(cycle.id));
        reject(() -> BiomeGeneration.validateSource(registries, List.of(cycle), selected), "cycle");
        require(original.equals(project.baseData), "Validation mutated template");
        reject(() -> BiomeGeneration.require(registries, project.id), project.id);

        checkChunk(server, "example:mist_isles", "example:mist_forest");
        checkChunk(server, "example:client_isles", "custombiomes_beta:mist_forest");
        var before = WorldgenDiscovery.loaded();
        var plains = BiomeGeneration.require(registries, "minecraft:plains");
        server.reloadResources(List.copyOf(server.getPackRepository().getSelectedIds())).join();
        require(WorldgenDiscovery.loaded() != before && WorldgenDiscovery.loaded().world().equals(before.world()),
                "Successful reload did not publish a new snapshot");
        require(WorldgenDiscovery.audit() != audit && WorldgenDiscovery.audit().equals(audit), "Reload audit mismatch");
        require(BiomeGeneration.require(server.registryAccess(), "minecraft:plains") == plains, "Unexpected worldgen replacement");
        checkChunk(server, "example:client_isles", "custombiomes_beta:mist_forest");
        System.out.println("PASS V1 real exports, missing references, decoration cycles, two fixed dimensions, chunks and native reload");
    }

    private static void checkChunk(MinecraftServer server, String dimension, String id) throws IOException {
        var level = java.util.stream.StreamSupport.stream(server.getAllLevels().spliterator(), false)
                .filter(value -> value.dimension().identifier().toString().equals(dimension)).findFirst().orElseThrow();
        var chunk = level.getChunk(3, 5);
        var expected = BiomeGeneration.require(server.registryAccess(), id);
        require(chunk.getNoiseBiome(12, 16, 20).value() == expected && level.getBiome(new BlockPos(49, 64, 81)).value() == expected,
                "Generated chunk does not use " + id);
        require(expected.getBaseTemperature() == 1.25f && (expected.getWaterColor() & 0xFFFFFF) == 0x55aacc,
                "Definition settings missing in " + dimension);
    }

    private BiomeCoreServerChecks() {}
}
