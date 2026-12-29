package fr.zazac1.custombiomes.smoke;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.zazac1.custombiomes.BiomeDatapackExporter;
import fr.zazac1.custombiomes.BiomeLibrary;
import fr.zazac1.custombiomes.BiomePackIndex;
import fr.zazac1.custombiomes.BiomeProject;
import fr.zazac1.custombiomes.TerrainPack;
import fr.zazac1.custombiomes.PreviewClimate;
import fr.zazac1.custombiomes.BiomeTransfer;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.zip.ZipFile;

/** Standalone contract and local persistence checks, no game startup or private profile. */
public final class BiomeCoreChecks {
    private static final Path FIXTURE = Path.of("docs/interop/v1");
    private static final Path PACK = FIXTURE.resolve("pack");
    private static final String ID = "example:mist_forest";

    public static void main(String[] args) throws Exception {
        Path work = Files.createTempDirectory(Files.createDirectories(Path.of("build/biome-core")), "fixture-");
        BiomeProject project = contract(work);
        preview(work, project.copy());
        persistence(work, project);
        Path transfer = BiomeTransfer.export(work, List.of(project, project.duplicate()));
        var imported = BiomeTransfer.read(transfer);
        require(imported.size() == 2 && project.fingerprint().equals(imported.getFirst().fingerprint()), "Project bundle changed");
        var target = new BiomeLibrary(work.resolve("import"), "local-only");
        var pending = target.stageImport(imported);
        reject(() -> pending.importNext(imported), "Duplicate");
        require(target.projects().isEmpty(), "Partial import");
        pending.commit();
        reject(() -> target.stageImport(imported), "Duplicate");
        reject(() -> BiomeTransfer.export(work, List.of(project, project)), "Duplicate");
        var bundle = json(transfer);
        bundle.addProperty("format_version", 2);
        Files.writeString(transfer, bundle.toString());
        reject(() -> BiomeTransfer.read(transfer), "format_version");
        bundle.addProperty("format_version", 1);
        bundle.getAsJsonArray("custombiomes_projects").get(1).getAsJsonObject().remove("projectKey");
        Files.writeString(transfer, bundle.toString());
        reject(() -> BiomeTransfer.read(transfer), "projectKey");
        System.out.println("PASS V1 portable project roundtrip, versions, duplicate and incomplete batch refusal");
        var directory = work.resolve("batch");
        var library = new BiomeLibrary(directory, "test");
        var first = library.stageSave(project);
        var second = first.saveNext(project.duplicate());
        var third = second.deleteNext(second.projects().getFirst());
        require(first.projects().size() == 1 && second.projects().size() == 2 && library.projects().isEmpty()
                && Files.notExists(directory.resolve("custombiomes-projects.json")), "Batch not isolated");
        third.commit();
        reject(() -> first.saveNext(project), "Expired change");
        reject(second::commit, "Stale project library");
        require(new BiomeLibrary(directory, "test").projects().size() == 1, "Batch commit failed");
        System.out.println("PASS pending batch, undo snapshots, expiry, isolation");
        System.out.println("PASS V1 fixtures, export, independent edits, stale commits, rollback, reload and failures");
        if (args.length != 0) checkConsumer(args);
    }

    /** Opt-in public reader test. No build, registration, config or class dependency on the partner. */
    private static void checkConsumer(String[] args) throws Exception {
        require(args.length == 2 && args[0].matches("run-smoke-core-[a-zA-Z0-9_-]+"), "Expected smoke profile and class directory");
        Path profile = Path.of(args[0]).toRealPath();
        Path zip = Path.of(Files.readString(profile.resolve("beta-export-path.txt")).trim()).toRealPath();
        require(zip.getParent().equals(profile.resolve("custombiomes/exports").toRealPath()), "Unexpected export path");
        URL classes = Path.of(args[1]).toRealPath().toUri().toURL();
        try (var loader = new URLClassLoader(new URL[] { classes }, BiomeCoreChecks.class.getClassLoader())) {
            var reader = loader.loadClass("fr.zazac1.customdimensions.BiomeExportIndex");
            var index = ((Optional<?>) reader.getMethod("read", Path.class).invoke(null, zip)).orElseThrow();
            var entries = (Map<?, ?>) reader.getMethod("entries").invoke(index);
            String id = "custombiomes_beta:mist_forest";
            require(entries.keySet().equals(Set.of(id, "minecraft:plains")), "Consumer lost a biome");
            var row = entries.get(id);
            require((boolean) row.getClass().getMethod("surfaceOmitted").invoke(row)
                    && (boolean) row.getClass().getMethod("replacesExisting").invoke(entries.get("minecraft:plains")),
                    "Consumer lost V1 flags");
            var source = json(FIXTURE.resolve("dimension.json")).getAsJsonObject("generator").getAsJsonObject("biome_source");
            source.addProperty("biome", id);
            var project = loader.loadClass("fr.zazac1.customdimensions.DimensionProject");
            require((boolean) project.getMethod("validSource", JsonObject.class).invoke(null, source), "Consumer rejected fixed source");
            System.out.println("PASS Dimensions V1 reader, two IDs, flags and native fixed source: " + zip.getFileName());
        }
    }

    private static BiomeProject contract(Path work) throws Exception {
        JsonObject index = json(PACK.resolve(BiomePackIndex.FILE));
        var entry = parse(index).biomes().getFirst();
        require(entry.id().equals(ID) && !entry.replacesExisting(), "Unexpected fixture ID");
        JsonObject source = json(FIXTURE.resolve("dimension.json")).getAsJsonObject("generator").getAsJsonObject("biome_source");
        require(source.get("biome").getAsString().equals(ID), "Inconsistent consumer fixture");
        require(!json(FIXTURE.resolve("missing-source.json")).get("biome").getAsString().equals(ID), "Invalid negative fixture");
        for (String id : List.of("plains", ":x", "..:x", ".:x", "bad:.", "bad:a/./b", "bad:x//y",
                "bad:x/../b", "bad:/x", "bad:x/", "test:X", "test:x:y", "test:" + "a".repeat(196))) {
            var bad = index.deepCopy();
            bad.getAsJsonArray("biomes").get(0).getAsJsonObject().addProperty("id", id);
            reject(() -> parse(bad), "ID");
        }
        var duplicate = index.deepCopy();
        duplicate.getAsJsonArray("biomes").add(index.getAsJsonArray("biomes").get(0));
        reject(() -> parse(duplicate), "duplicate");
        for (String key : List.of("format_version", "minecraft_version", "data_format")) {
            var bad = index.deepCopy();
            bad.addProperty(key, 999);
            reject(() -> parse(bad), key);
        }
        var weak = index.deepCopy();
        weak.addProperty("format_version", "1");
        reject(() -> parse(weak), "format_version");
        weak.addProperty("format_version", 1);
        weak.getAsJsonArray("biomes").get(0).getAsJsonObject().addProperty("replaces_existing", "false");
        reject(() -> parse(weak), "replaces_existing");
        reject(() -> BiomePackIndex.read(new ByteArrayInputStream(new byte[BiomePackIndex.MAX_BYTES + 1])), "exceeds");

        BiomeProject p = new BiomeProject();
        JsonObject base = json(PACK.resolve(BiomePackIndex.path(ID)));
        p.applyBase("example:original", base);
        p.id = entry.id();
        p.name = entry.name();
        base.addProperty("temperature", 42);
        require(p.biomeJson().get("temperature").getAsFloat() == 1.25f, "Shared template");
        var before = p.fingerprint();
        try { p.applyBase("example:invalid", new JsonObject()); throw new AssertionError("Invalid template accepted"); }
        catch (IllegalStateException expected) { require(p.fingerprint().equals(before), "Failed template mutated project"); }
        try (ZipFile zip = new ZipFile(BiomeDatapackExporter.export(work, List.of(p)).toFile())) {
            require(json(zip, BiomePackIndex.FILE).equals(index), "Exported V1 index drift");
            require(json(zip, BiomePackIndex.path(ID)).equals(json(PACK.resolve(BiomePackIndex.path(ID)))), "Fixture projection drift");
            require(json(zip, "pack.mcmeta").getAsJsonObject("pack").get("pack_format")
                    .equals(json(PACK.resolve("pack.mcmeta")).getAsJsonObject("pack").get("pack_format")), "Data format drift");
        }
        return p;
    }

    private static void preview(Path work, BiomeProject p) throws Exception {
        var path = work.resolve("private.zip");
        reject(() -> TerrainPack.write(path, p, "test"), "custom surface");
        p.customSurface = true;
        p.placement = "replace";
        reject(() -> TerrainPack.write(path, p, "test"), "two biome IDs");
        p.placement = "climate";
        p.replacementBiome = PreviewClimate.CONTROL;
        p.distribution.maximum.set(4, "0.12");
        p.distribution.offset = "0.24999";
        var entries = PreviewClimate.source(p, "0.25").getAsJsonArray("biomes");
        require(entries.size() == 2 && entries.get(0).equals(p.distribution.climateEntry(p.id)), "Changed bounds");
        var ref = entries.get(1).getAsJsonObject().getAsJsonObject("parameters");
        require(ref.get("offset").getAsFloat() == 0.25f, "Reference penalty");
        for (var axis : fr.zazac1.custombiomes.BiomeDistribution.AXES)
            require(ref.get(axis).toString().equals("[-2.0,2.0]"), "Reference range " + axis);
        for (String offset : List.of("0.25", "0.999", "1", "-0.5", "NaN")) {
            p.distribution.offset = offset;
            require(!PreviewClimate.selectable(p.distribution, "0.25"), "Invalid penalty " + offset);
        }
        p.distribution.offset = "0";
        require(!PreviewClimate.selectable(p.distribution, "0.2"), "Unsupported limit");
        p.distribution.minimum.set(4, "0.13");
        require(!PreviewClimate.selectable(p.distribution, "1"), "Inverted bounds");
        p.distribution.minimum.set(4, "-1");
        TerrainPack.write(work.resolve("climate.zip"), p, "test");
        System.out.println("PASS climate intervals, comparator, penalty and invalid plans");
        p.placement = "checkerboard";
        p.topBlock = "minecraft:lava";
        reject(() -> TerrainPack.write(path, p, "test"), "Unsafe");
        require(!Files.exists(path), "Created invalid preview ZIP");
        p.topBlock = "minecraft:green_terracotta";
        p.soilDepth = "16";
        TerrainPack.write(path, p, "test");
        byte[] before = Files.readAllBytes(path);
        reject(() -> TerrainPack.write(path, p, "test"), "");
        require(Arrays.equals(before, Files.readAllBytes(path)), "Replaced preview");
        try (ZipFile zip = new ZipFile(path.toFile())) {
            require(zip.size() == 4 && json(zip, "data/custombiomes_preview/worldgen/noise_settings/garden.json")
                    .get("material_rule").getAsString().equals(TerrainPack.SETTINGS), "Settings");
            var rules = json(zip, "data/custombiomes_preview/worldgen/material_rule/garden.json").toString();
            require(rules.contains(p.topBlock) && rules.contains(p.id) && rules.contains("minecraft:overworld/surface")
                    && rules.contains("\"offset\":16"), "Guarded custom material rule");
        }
        System.out.println("PASS isolated preview pack, refusal before writes, depth and no overwrite");
    }

    private static void persistence(Path work, BiomeProject original) throws Exception {
        Path file = work.resolve("custombiomes-projects.json");
        var library = new BiomeLibrary(work, "global");
        var create = library.stageSave(original);
        original.name = "after staging";
        create.projects().getFirst().id = "test:mutated_view";
        require(!Files.exists(file) && library.projects().isEmpty(), "Staging had side effects");
        create.commit();
        reject(create::commit, "Stale");
        var saved = library.projects().getFirst();
        require(saved.id.equals(ID) && !saved.name.equals(original.name), "Mutable stage");
        var other = new BiomeLibrary(work, "world-other");
        var otherProject = original.duplicate();
        other.stageSave(otherProject).commit();
        reject(library.stageDelete(saved)::commit, "Stale");
        library.reload();
        var edit = saved.copy();
        edit.temperature = "-0.5";
        edit.customSurface = true;
        edit.soilDepth = "4";
        edit.distribution.offset = "0.35";
        edit.baseData.addProperty("example:keep", 11);
        var update = library.stageSave(edit);
        require(library.projects().getFirst().temperature.equals("1.25"), "Early publish");
        update.commit();
        reject(() -> library.stageSave(saved), "changed");
        reject(() -> library.stageDelete(saved), "changed");
        var reopened = new BiomeLibrary(work, "global");
        var current = reopened.projects().getFirst();
        require(current.fingerprint().equals(edit.fingerprint()) && current.projectKey.equals(saved.projectKey)
                && current.biomeJson().has("example:keep"), "Edit or native extension lost");
        var invalid = current.copy();
        invalid.soilDepth = "17";
        reject(() -> reopened.stageSave(invalid), "soilDepth");
        invalid.soilDepth = "1";
        invalid.addedFeatures.add(new BiomeProject.Feature("minecraft:ore_diamond", 6));
        reject(() -> reopened.stageSave(invalid), "duplicate placed feature");
        invalid.addedFeatures.clear();
        invalid.distribution.offset = "NaN";
        reject(() -> reopened.stageSave(invalid), "Invalid");
        var collision = current.duplicate();
        collision.id = current.id;
        reject(() -> reopened.stageSave(collision), "Duplicate");
        var rollback = reopened.stageRollback();
        require(rollback.projects().getFirst().fingerprint().equals(saved.fingerprint()), "Wrong rollback preview");
        rollback.commit();
        other.reload();
        require(other.projects().getFirst().fingerprint().equals(otherProject.fingerprint()), "Rollback crossed targets");
        require(reopened.projects().getFirst().fingerprint().equals(saved.fingerprint()), "Rollback did not restore original");
        var delete = reopened.stageDelete(saved);
        byte[] intact = Files.readAllBytes(file);
        JsonObject old = json(file);
        var stored = old.getAsJsonObject("targets").getAsJsonArray("global").get(0).getAsJsonObject();
        stored.remove("distribution");
        stored.remove("overridesExisting");
        Files.writeString(file, old.toString());
        reopened.reload();
        require(reopened.projects().getFirst().distribution.valid() && !reopened.projects().getFirst().overridesExisting,
                "Pre-distribution V1 compatibility lost");
        stored.remove("projectKey");
        Files.writeString(file, old.toString());
        reject(reopened::reload, "projectKey");
        Files.writeString(file, "{broken");
        reject(reopened::reload, "JSON");
        reject(delete::commit, "Stale");
        require(reopened.projects().getFirst().id.equals(ID) && Files.readString(file).equals("{broken"),
                "Failed reload changed session or disk");
        Files.write(file, intact);
        reopened.reload();
        reopened.stageDelete(saved).commit();
        require(reopened.projects().isEmpty() && Arrays.equals(Files.readAllBytes(work.resolve("custombiomes-projects.json.previous")), intact),
                "Delete did not preserve previous bytes");
        reopened.stageRollback().commit();
        require(reopened.projects().getFirst().id.equals(ID), "Deleted project not restored");

        Path blocked = Files.createDirectory(work.resolve("blocked"));
        var failure = new BiomeLibrary(blocked, "global");
        failure.stageSave(original).commit();
        Files.createDirectory(blocked.resolve("custombiomes-projects.json.previous"));
        byte[] prior = Files.readAllBytes(blocked.resolve(file.getFileName()));
        reject(failure.stageDelete(original)::commit, "");
        require(Arrays.equals(prior, Files.readAllBytes(blocked.resolve(file.getFileName()))) && failure.projects().size() == 1,
                "Backup failure modified library");
        try (var files = Files.list(blocked)) {
            require(files.noneMatch(path -> path.toString().endsWith(".tmp")), "Abandoned temporary file");
        }
    }

    private static BiomePackIndex parse(JsonObject report) throws IOException {
        return BiomePackIndex.read(new ByteArrayInputStream(report.toString().getBytes(StandardCharsets.UTF_8)));
    }
    private static JsonObject json(Path file) throws IOException {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }
    private static JsonObject json(ZipFile zip, String path) throws IOException {
        try (var input = zip.getInputStream(zip.getEntry(path))) {
            return JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
    @FunctionalInterface interface Operation { void run() throws IOException; }
    static void reject(Operation operation, String message) {
        try { operation.run(); }
        catch (IOException expected) {
            require(expected.getMessage().contains(message), "Expected " + message + ", got " + expected);
            return;
        }
        throw new AssertionError("Accepted invalid input: " + message);
    }
    static void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
    private BiomeCoreChecks() {}
}
