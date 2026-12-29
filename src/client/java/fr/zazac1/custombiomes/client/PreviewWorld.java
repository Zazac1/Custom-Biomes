package fr.zazac1.custombiomes.client;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import fr.zazac1.custombiomes.PreviewClimate;
import fr.zazac1.custombiomes.BiomeGeneration;
import fr.zazac1.custombiomes.BiomeProject;
import fr.zazac1.custombiomes.TerrainPack;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.DataPackConfig;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelStorageSource;

/** No caller-supplied path. Only the last preview of this process may supply a copy. */
final class PreviewWorld {
    static final long SEED = 58321L;
    private static final String MARK = "custombiomes-preview.id";
    private static final String PACK = "datapacks/" + TerrainPack.FILE;
    private static PreviewWorld last;
    final String folder;
    private final String token = UUID.randomUUID().toString();
    private final BiomeProject plan;
    private final long seed;
    private final JsonObject sourceData;
    private PreviewWorld source;
    private byte[] installed;

    PreviewWorld(String name, BiomeProject project, boolean copy, long seed, String limit) {
        if (!name.matches("[A-Za-z0-9_-]{1,32}")) throw new IllegalArgumentException("Invalid preview name");
        folder = "CB-" + name;
        plan = project.copy();
        this.seed = seed;
        sourceData = sourceFor(plan, limit);
        source = copy ? java.util.Objects.requireNonNull(previous(plan, seed, limit)) : null;
    }

    private static JsonObject sourceFor(BiomeProject p, String limit) {
        return p.placement.equals("climate") ? PreviewClimate.source(p, limit)
                : p.distribution.source(p.placement, p.id, p.replacementBiome);
    }

    static PreviewWorld previous(BiomeProject p, long seed, String limit) {
        if (last == null || last.seed != seed || !last.sourceData.equals(sourceFor(p, limit))) return null;
        var q = last.plan;
        return q.projectKey.equals(p.projectKey) && q.id.equals(p.id)
                && q.replacementBiome.equals(p.replacementBiome)
                && q.biomeJson().toString().equals(p.biomeJson().toString()) ? last : null;
    }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Unexpected or unsafe preview directory");
    }

    private static LevelStorageSource.LevelStorageAccess locked(LevelStorageSource storage, String name) throws IOException {
        try { return storage.validateAndCreateAccess(name); }
        catch (net.minecraft.world.level.validation.ContentValidationException error) { throw new IOException(error); }
    }

    // Worker thread. Staging and publication never replace a destination directory.
    void prepare(LevelStorageSource storage, String description) throws IOException {
        Path saves = storage.getBaseDir().toRealPath();
        Path destination = saves.resolve(folder);
        require(Files.notExists(destination, LinkOption.NOFOLLOW_LINKS));
        Path stage = Files.createTempDirectory(saves, ".cb-preview-");
        try {
            Files.createDirectory(stage.resolve("datapacks"));
            TerrainPack.write(stage.resolve(PACK), plan, description);
            installed = Files.readAllBytes(stage.resolve(PACK));
            Files.writeString(stage.resolve(MARK), token, StandardOpenOption.CREATE_NEW);
            if (source != null) {
                source.copyClosed(storage, saves, stage);
                try (var access = locked(storage, stage.getFileName().toString())) {
                    access.renameLevel(folder);
                }
            }
            Files.move(stage, destination);
        } catch (IOException | RuntimeException error) {
            // The only removable tree is the unpublished temporary directory we created above.
            try {
                require(stage.getParent().equals(saves) && stage.getFileName().toString().startsWith(".cb-preview-")
                        && stage.toRealPath().equals(stage) && !Files.isSymbolicLink(stage));
                try (var files = Files.walk(stage)) {
                    for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(file);
                }
            } catch (IOException cleanup) { error.addSuppressed(cleanup); }
            throw error;
        }
    }

    private void copyClosed(LevelStorageSource storage, Path saves, Path stage) throws IOException {
        Path root = saves.resolve(folder);
        require(root.toRealPath().equals(root) && !Files.isSymbolicLink(root));
        require(Files.isRegularFile(root.resolve(MARK), LinkOption.NOFOLLOW_LINKS)
                && Files.size(root.resolve(MARK)) == token.length() && Files.readString(root.resolve(MARK)).equals(token));
        require(Files.isRegularFile(root.resolve("level.dat"), LinkOption.NOFOLLOW_LINKS));
        require(!Files.isSymbolicLink(root.resolve("session.lock")));
        try (var access = locked(storage, folder)) {
            var entries = new ArrayList<Path>();
            long bytes = 0;
            try (var paths = Files.walk(root)) {
                for (var it = paths.iterator(); it.hasNext();) {
                    var path = it.next();
                    require(!Files.isSymbolicLink(path) && path.toRealPath().equals(path));
                    Path relative = root.relativize(path);
                    if (path.equals(root) || relative.equals(Path.of("session.lock")) || relative.equals(Path.of(MARK))) continue;
                    if (relative.startsWith("datapacks")) {
                        require(relative.equals(Path.of("datapacks")) || relative.equals(Path.of(PACK)));
                        continue;
                    }
                    if (!Files.isDirectory(path)) {
                        require(Files.isRegularFile(path));
                        bytes += Files.size(path);
                    }
                    require(bytes <= 512L * 1024 * 1024 && entries.size() < 20000);
                    entries.add(relative);
                }
            }
            require(Files.isRegularFile(root.resolve(PACK), LinkOption.NOFOLLOW_LINKS)
                    && Files.size(root.resolve(PACK)) == installed.length
                    && java.util.Arrays.equals(installed, Files.readAllBytes(root.resolve(PACK))));
            require(Files.getFileStore(stage).getUsableSpace() > bytes * 2 + 134217728);
            require(access.makeWorldBackup() > 0);
            for (var item : entries) {
                Path from = root.resolve(item);
                if (Files.isDirectory(from)) Files.createDirectory(stage.resolve(item));
                else {
                    Files.copy(from, stage.resolve(item));
                    require(Files.mismatch(from, stage.resolve(item)) == -1);
                }
            }
        }
    }

    void open(Minecraft client, Screen failure) {
        pending = this;
        var flows = client.createWorldOpenFlows();
        if (source != null) {
            flows.openWorld(folder, () -> client.gui.setScreen(failure));
            return;
        }
        var config = WorldDataConfiguration.DEFAULT;
        var packs = new ArrayList<>(config.dataPacks().getEnabled());
        packs.add("file/" + TerrainPack.FILE);
        var settings = new LevelSettings(folder, GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true,
                new WorldDataConfiguration(new DataPackConfig(packs, List.of()), config.enabledFeatures()));
        flows.createFreshLevel(folder, settings, new WorldOptions(seed, false, false), this::dimensions, failure);
    }

    private WorldDimensions dimensions(HolderLookup.Provider lookup) {
        try {
            var biomes = lookup.lookupOrThrow(Registries.BIOME);
            var custom = biomes.getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.parse(plan.id)));
            var other = biomes.getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.parse(plan.replacementBiome)));
            var decoded = BiomeGeneration.decodeLoaded(lookup, plan.id, plan.checkedDefinition());
            FeatureSorter.buildFeaturesPerStep(List.of(decoded, other.value()), b -> b.getGenerationSettings().features(), false);
            var settings = lookup.lookupOrThrow(Registries.NOISE_SETTINGS)
                    .getOrThrow(ResourceKey.create(Registries.NOISE_SETTINGS, Identifier.parse(TerrainPack.SETTINGS)));
            var source = BiomeSource.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, lookup), sourceData).getOrThrow();
            require(source.possibleBiomes().equals(java.util.Set.of(custom, other)));
            return WorldPresets.createNormalWorldDimensions(lookup)
                    .replaceOverworldGenerator(lookup, new NoiseBasedChunkGenerator(source, settings));
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static PreviewWorld pending;
    static void joined(Minecraft client) {
        if (pending == null || client.player == null || !client.hasSingleplayerServer()) return;
        var snapshot = fr.zazac1.custombiomes.WorldgenDiscovery.loaded();
        if (snapshot == null) return;
        var dim = snapshot.dimensions().get("minecraft:overworld");
        if (snapshot.world().equals(client.getLevelSource().getLevelPath(pending.folder).toAbsolutePath().normalize())
                && dim != null && dim.source().equals(pending.sourceData.get("type").getAsString())
                && dim.biomes().equals(java.util.Set.of(pending.plan.id, pending.plan.replacementBiome))) {
            pending.source = null;
            last = pending;
        }
        pending = null;
    }
}
