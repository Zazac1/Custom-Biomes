package fr.zazac1.custombiomes.smoke;

import static fr.zazac1.custombiomes.smoke.BiomeCoreChecks.require;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.zazac1.custombiomes.BiomeGeneration;
import fr.zazac1.custombiomes.WorldgenDiscovery;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.StreamSupport;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

/** Read-only chunk observations. The only world is a disposable local 26.3 server. */
public final class TerrainChecks {
    static void run(MinecraftServer server, Path result) throws Exception {
        var phase = System.getProperty("custombiomes.terrainLab");
        var root = result.getParent().toRealPath();
        require(root.getFileName().toString().matches("run-smoke-terrain-[0-9a-f]{8}") &&
                Files.isRegularFile(root.resolve("lab-world/datapacks/terrain.zip")) &&
                List.of("first", "second").contains(phase), "Wrong terrain profile");
        require(!FabricLoader.getInstance().isModLoaded("customdimensions"), "Unexpected partner");
        var level = StreamSupport.stream(server.getAllLevels().spliterator(), false)
                .filter(v -> v.dimension().identifier().toString().equals(TerrainLab.DIM)).findFirst().orElseThrow();
        var generator = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        var settings = generator.generatorSettings();
        var rule = settings.value().materialRule();
        require(settings.is(net.minecraft.resources.Identifier.parse(TerrainLab.DIM)) &&
                rule.is(net.minecraft.resources.Identifier.parse(TerrainLab.DIM)), "Wrong material or terrain settings");
        var report = new JsonObject();
        report.addProperty("phase", phase);
        report.addProperty("biome", TerrainLab.BIOME);
        report.addProperty("dimension", TerrainLab.DIM);
        var original = measure(level, 1, 1, 1);
        var control = measure(level, 5, 1, 0);
        report.add("original", original);
        report.add("control", control);
        if (phase.equals("first")) {
            var snapshot = WorldgenDiscovery.loaded();
            var biome = BiomeGeneration.require(server.registryAccess(), TerrainLab.BIOME);
            server.reloadResources(List.copyOf(server.getPackRepository().getSelectedIds())).join();
            var current = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
            require(WorldgenDiscovery.loaded() != snapshot && current == generator
                    && current.generatorSettings().value().materialRule().value() == rule.value()
                    && BiomeGeneration.require(server.registryAccess(), TerrainLab.BIOME) == biome,
                    "Unexpected worldgen or snapshot lifecycle");
            report.addProperty("reload_refreshed_snapshot_and_retained_generator_biome_rule", true);
        } else {
            var previous = JsonParser.parseString(Files.readString(root.resolve("first-result.json"))).getAsJsonObject();
            require(previous.getAsJsonObject("original").equals(original)
                    && previous.getAsJsonObject("control").equals(control), "Persisted markers changed");
            report.addProperty("original_markers_identical", true);
            report.add("fresh", measure(level, 65, 1, 2));
            report.add("fresh_control", measure(level, 69, 1, 0));
        }
        report.addProperty("status", "PASS");
        Files.writeString(result, new Gson().toJson(report));
        System.out.println("PASS terrain lab " + report);
    }

    public static JsonObject measure(ServerLevel level, int cx, int cz, int revision) throws Exception {
        var chunk = level.getChunk(cx, cz);
        String id = revision == 0 ? "minecraft:plains" : TerrainLab.BIOME;
        var expected = BiomeGeneration.require(level.registryAccess(), id);
        int cells = 0;
        for (int qx = 0; qx < 4; qx++) for (int qz = 0; qz < 4; qz++) for (int qy = -16; qy < 80; qy++) {
            require(chunk.getNoiseBiome(cx * 4 + qx, qy, cz * 4 + qz).value() == expected, "Wrong persisted biome " + id);
            cells++;
        }
        int dry = 0, wet = 0, complete = 0, wrong = 0, under = 0, underwater = 0;
        var digest = MessageDigest.getInstance("SHA-256");
        var pos = new BlockPos.MutableBlockPos();
        for (int x = cx * 16; x < cx * 16 + 16; x++) for (int z = cz * 16; z < cz * 16 + 16; z++) {
            int run = -1;
            for (int y = 319; y >= -64; y--) {
                var block = chunk.getBlockState(pos.set(x, y, z)).getBlock();
                int value = block == Blocks.CONCRETE.red() ? 1 : block == Blocks.CONCRETE.orange() ? 2
                        : block == Blocks.CONCRETE.lime() ? 3 : block == Blocks.CONCRETE.cyan() ? 4
                        : block == Blocks.CONCRETE.purple() ? 5 : 0;
                digest.update((byte)value);
                if (value == 5) {
                    under++;
                    if (run >= 0) run++;
                    continue;
                }
                if (run == 4) complete++;
                run = -1;
                if (value == 0) continue;
                if (revision != (value + 1) / 2) wrong++;
                if ((value & 1) == 1) dry++;
                else {
                    wet++;
                    if (chunk.getBlockState(pos.set(x, y + 1, z)).getBlock() == Blocks.WATER) underwater++;
                }
                run = 0;
            }
        }
        var stats = new JsonObject();
        stats.addProperty("x", cx); stats.addProperty("z", cz); stats.addProperty("id", id);
        stats.addProperty("cells", cells); stats.addProperty("dry", dry); stats.addProperty("wet", wet);
        stats.addProperty("water_above", underwater); stats.addProperty("under", under);
        stats.addProperty("exactly_four_below", complete); stats.addProperty("wrong_revision", wrong);
        stats.addProperty("marker_mask_sha256", HexFormat.of().formatHex(digest.digest()));
        System.out.println("MEASURE " + stats);
        require(wrong == 0 && (revision == 0 ? under == 0 : complete >= 64), "Unexpected terrain " + stats);
        return stats;
    }

    private TerrainChecks() {}
}
