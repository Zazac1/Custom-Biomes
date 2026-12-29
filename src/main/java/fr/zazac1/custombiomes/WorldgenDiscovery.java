package fr.zazac1.custombiomes;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.storage.LevelResource;

/** Read-only discovery. Installed resources are candidates; a loaded world's registries are authoritative. */
public final class WorldgenDiscovery {
    public record Dimension(String id, String generator, String source, Set<String> biomes, String sourceJson) {
        public Dimension { biomes = Set.copyOf(biomes); }
    }
    public record Catalog(Path world, Set<String> biomes, Map<String, String> templates,
                          Set<String> features, Map<String, Dimension> dimensions, int unreadable) {
        public Catalog {
            biomes = Set.copyOf(biomes); templates = Map.copyOf(templates);
            features = Set.copyOf(features); dimensions = Map.copyOf(dimensions);
        }
    }
    private static Catalog installed = new Catalog(null, Set.of(), Map.of(), Set.of(), Map.of(), 0);
    private record Loaded(Catalog catalog, BiomePackAudit audit) {}
    private static volatile Loaded loaded;

    public static Catalog installed() { return installed; }
    public static Catalog loaded() { var state = loaded; return state == null ? null : state.catalog; }
    public static BiomePackAudit audit() { var state = loaded; return state == null ? null : state.audit; }

    public static void initialize() {
        installed = scanInstalled();
        ServerLifecycleEvents.SERVER_STARTED.register(WorldgenDiscovery::refresh);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            if (success) refresh(server);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> loaded = null);
    }

    private static Catalog scanInstalled() {
        Set<String> biomes = new HashSet<>(), features = new HashSet<>(), ambiguous = new HashSet<>();
        Map<String, String> templates = new HashMap<>();
        Map<String, Dimension> dimensions = new HashMap<>();
        int unreadable = 0;
        for (var mod : FabricLoader.getInstance().getAllMods()) {
            if (mod.getMetadata().getId().equals("minecraft")) continue;
            for (Path root : mod.getRootPaths()) {
                Path data = root.resolve("data");
                if (!Files.isDirectory(data)) continue;
                try (var namespaces = Files.list(data)) {
                    for (Path namespace : namespaces.filter(Files::isDirectory).toList()) {
                        for (String kind : List.of("worldgen/biome", "worldgen/placed_feature", "dimension")) {
                            Path folder = namespace.resolve(kind);
                            if (!Files.isDirectory(folder)) continue;
                            try (var paths = Files.walk(folder)) {
                                for (Path file : paths.filter(Files::isRegularFile).filter(path -> path.toString().endsWith(".json")).toList()) {
                                    String id = namespace.getFileName() + ":" + folder.relativize(file).toString().replace('\\', '/').replaceFirst("\\.json$", "");
                                    if (!BiomeProject.validId(id)) continue;
                                    if (kind.equals("worldgen/placed_feature")) { features.add(id); continue; }
                                    if (kind.equals("worldgen/biome")) biomes.add(id);
                                    try {
                                        if (Files.size(file) > 4 * 1024 * 1024) throw new IOException("Resource too large");
                                        String json = Files.readString(file);
                                        JsonObject object = JsonParser.parseString(json).getAsJsonObject();
                                        if (kind.equals("worldgen/biome")) {
                                            if (templates.putIfAbsent(id, json) != null) ambiguous.add(id);
                                        } else {
                                            JsonObject generator = object.getAsJsonObject("generator");
                                            JsonObject source = generator.getAsJsonObject("biome_source");
                                            dimensions.put(id, new Dimension(id, type(generator), type(source), Set.of(), source.toString()));
                                        }
                                    } catch (IOException | RuntimeException error) {
                                        unreadable++;
                                        if (kind.equals("dimension")) dimensions.putIfAbsent(id, new Dimension(id, "unknown", "unknown", Set.of(), ""));
                                    }
                                }
                            }
                        }
                    }
                } catch (IOException | RuntimeException error) { unreadable++; }
            }
        }
        // Pack priority and optional built-in packs are only known after the world is loaded.
        ambiguous.forEach(templates::remove);
        return new Catalog(null, biomes, templates, features, dimensions, unreadable + ambiguous.size());
    }

    public static void refresh(MinecraftServer server) {
        try {
            var catalog = capture(server);
            loaded = new Loaded(catalog, BiomePackAudit.capture(server, catalog));
        }
        catch (RuntimeException error) {
            CustomBiomesMod.LOGGER.warn("Cannot refresh world generation; keeping the last complete snapshot", error);
        }
    }

    /** Called on the server thread after registry loading. Never transfers registry objects to the client thread. */
    public static Catalog capture(MinecraftServer server) {
        if (!server.isSameThread()) throw new IllegalStateException("Worldgen discovery requires the server thread");
        var registries = server.registryAccess();
        var ops = RegistryOps.create(JsonOps.INSTANCE, registries);
        var biomeRegistry = registries.lookupOrThrow(Registries.BIOME);
        Set<String> biomes = new HashSet<>(), features = new HashSet<>();
        Map<String, String> templates = new HashMap<>();
        Map<String, Dimension> dimensions = new HashMap<>();
        int unreadable = 0;
        for (var holder : biomeRegistry.listElements().toList()) {
            String id = holder.key().identifier().toString();
            biomes.add(id);
            try {
                var encoded = Biome.DIRECT_CODEC.encodeStart(ops, holder.value()).result();
                if (encoded.isPresent()) templates.put(id, encoded.get().toString());
                else unreadable++;
            } catch (RuntimeException error) {
                unreadable++;
                CustomBiomesMod.LOGGER.warn("Cannot encode biome template {}; keeping its identifier in the catalog", id, error);
            }
        }
        registries.lookupOrThrow(Registries.PLACED_FEATURE).listElements().forEach(holder -> features.add(holder.key().identifier().toString()));
        for (var level : server.getAllLevels()) {
            String id = level.dimension().identifier().toString();
            try {
            var generator = level.getChunkSource().getGenerator();
            var source = generator.getBiomeSource();
            Set<String> possible = new HashSet<>();
            source.possibleBiomes().forEach(holder -> holder.unwrapKey().ifPresent(key -> possible.add(key.identifier().toString())));
            String sourceJson = BiomeSource.CODEC.encodeStart(ops, source).result().map(Object::toString).orElse("");
            String generatorType = ChunkGenerator.CODEC.encodeStart(ops, generator).result()
                    .filter(value -> value.isJsonObject()).map(value -> type(value.getAsJsonObject())).orElse("unknown");
            String sourceType = sourceJson.isEmpty() ? "unknown" : type(JsonParser.parseString(sourceJson).getAsJsonObject());
            dimensions.put(id, new Dimension(id, generatorType, sourceType, possible, sourceJson));
            if (sourceType.equals("unknown") || generatorType.equals("unknown")) unreadable++;
            } catch (RuntimeException error) {
                unreadable++;
                dimensions.put(id, new Dimension(id, "unknown", "unknown", Set.of(), ""));
                CustomBiomesMod.LOGGER.warn("Cannot inspect dimension {}; keeping its identifier in the catalog", id, error);
            }
        }
        return new Catalog(server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize(), biomes, templates, features, dimensions, unreadable);
    }

    private static String type(JsonObject object) {
        return object != null && object.has("type") && object.get("type").isJsonPrimitive() ? object.get("type").getAsString() : "unknown";
    }
    private WorldgenDiscovery() {}
}
