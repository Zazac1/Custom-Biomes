package fr.zazac1.custombiomes;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.ResourceManager;

/** Optional read-only diagnostics for enabled V1 exports. Never used as a registry or during worldgen. */
public record BiomePackAudit(Map<String, String> checked, List<String> problems) {
    public BiomePackAudit {
        checked = Map.copyOf(checked);
        problems = List.copyOf(problems);
    }

    static BiomePackAudit capture(MinecraftServer server, WorldgenDiscovery.Catalog catalog) {
        var manager = server.getResourceManager();
        var checked = new LinkedHashMap<String, String>();
        var problems = new ArrayList<String>();
        for (var pack : manager.listPacks().toList()) {
            try {
                var supplier = pack.getRootResource(BiomePackIndex.FILE);
                if (supplier == null) continue;
                BiomePackIndex index;
                try (var stream = supplier.get()) { index = BiomePackIndex.read(stream); }
                // A failed entry must not expose a partially checked pack.
                checked.putAll(checkPack(server, manager, pack, index));
            } catch (IOException | RuntimeException error) {
                String problem = pack.packId() + ": " + error.getMessage();
                problems.add(problem);
                CustomBiomesMod.LOGGER.warn("Biome export audit skipped {}", problem);
            }
        }
        for (var dimension : catalog.dimensions().values()) {
            if (java.util.Collections.disjoint(checked.keySet(), dimension.biomes())) continue;
            try {
                BiomeGeneration.validateSource(server.registryAccess(), List.of(), dimension.biomes());
            } catch (IOException | RuntimeException error) {
                String problem = dimension.id() + ": " + error.getMessage();
                problems.add(problem);
                CustomBiomesMod.LOGGER.warn("Biome source validation failed for {}", problem);
            }
        }
        return new BiomePackAudit(checked, problems);
    }

    private static Map<String, String> checkPack(MinecraftServer server, ResourceManager manager,
                                                 PackResources pack, BiomePackIndex index) throws IOException {
        var checked = new LinkedHashMap<String, String>();
        int remaining = BiomeJson.MAX_BYTES;
        for (var entry : index.biomes()) {
            String id = entry.id();
            var file = Identifier.parse(id).withPrefix("worldgen/biome/").withSuffix(".json");
            var resource = manager.getResource(file).orElseThrow(() -> new IOException("Missing biome resource: " + id));
            if (!resource.sourcePackId().equals(pack.packId()))
                throw new IOException(id + " supplied by another pack: " + resource.sourcePackId());
            BiomeGeneration.require(server.registryAccess(), id);
            try (var stream = resource.open()) {
                var bytes = BiomeJson.read(stream, remaining);
                remaining -= bytes.length;
                BiomeGeneration.decode(server.registryAccess(), id, BiomeJson.object(bytes));
            }
            checked.put(id, pack.packId());
        }
        return checked;
    }
}
