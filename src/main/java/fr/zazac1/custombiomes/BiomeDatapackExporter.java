package fr.zazac1.custombiomes;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Exports biome definitions only. Never installs a pack or modifies a world. */
public final class BiomeDatapackExporter {
    public static final int DATA_FORMAT = 121;

    public static Path export(Path directory, List<BiomeProject> projects) throws IOException {
        if (projects.isEmpty() || projects.size() > BiomePackIndex.MAX_BIOMES)
            throw new IOException("Select between 1 and 256 biome projects");
        Map<String, byte[]> entries = new LinkedHashMap<>();
        JsonArray report = new JsonArray();
        Set<String> ids = new HashSet<>();
        long total = 0;
        for (BiomeProject project : projects) {
            if (project == null) throw new IOException("Missing project");
            byte[] data = json(project.checkedDefinition());
            if (!ids.add(project.id)) throw new IOException("Duplicate biome identifier: " + project.id);
            total += data.length;
            if (total > BiomeJson.MAX_BYTES) throw new IOException("Datapack definitions exceed 16 MiB");
            entries.put(BiomePackIndex.path(project.id), data);
            JsonObject item = new JsonObject();
            item.addProperty("id", project.id);
            item.addProperty("name", project.name);
            item.addProperty("replaces_existing", project.overridesExisting);
            item.addProperty("custom_surface_not_exported", project.customSurface);
            item.addProperty("placement_not_exported", true);
            report.add(item);
        }
        JsonObject metadata = new JsonObject();
        JsonObject pack = new JsonObject();
        pack.addProperty("description", "Custom Biomes beta - exported biome definitions for Minecraft 26.3");
        pack.addProperty("pack_format", DATA_FORMAT);
        JsonArray format = new JsonArray(); format.add(DATA_FORMAT); format.add(0);
        pack.add("min_format", format); pack.add("max_format", format.deepCopy());
        metadata.add("pack", pack);
        entries.put("pack.mcmeta", json(metadata));
        JsonObject exportReport = new JsonObject();
        exportReport.addProperty("format_version", BiomePackIndex.VERSION);
        exportReport.addProperty("minecraft_version", "26.3");
        exportReport.addProperty("data_format", DATA_FORMAT);
        exportReport.add("biomes", report);
        byte[] index = json(exportReport);
        if (index.length > BiomePackIndex.MAX_BYTES) throw new IOException("Biome index exceeds 1 MiB");
        entries.put(BiomePackIndex.FILE, index);
        entries.put("README.txt", ("Custom Biomes beta - Minecraft 26.3\n\n"
                + "This pack contains biome definitions: climate, colors, inherited data and placed decorations.\n"
                + "Surface layers and biome distribution plans are NOT exported.\n"
                + "New biome IDs are registered but are not automatically placed in the world.\n"
                + "A definition using an existing biome ID replaces that definition when this pack has priority.\n"
                + "Colors and ambience can change in existing chunks. Existing blocks are not regenerated.\n\n"
                + "Installation: back up the world, close it, put this ZIP in its datapacks folder,\n"
                + "then enable the pack and reopen the world. Worldgen registries require reopening; /reload is insufficient.\n"
                + "Keep all mods/datapacks referenced by these definitions installed.\n"
                + "Test on a copy first. Removing a pack with new biome IDs may break a world referencing those IDs.\n"
                + "To restore an existing biome, close the world and disable/remove this pack, then reopen.\n"
                + "This exporter never installs a pack or backs up a world automatically.\n").getBytes(StandardCharsets.UTF_8));
        Files.createDirectories(directory);
        Path destination = directory.resolve("custombiomes-26.3-" + UUID.randomUUID() + ".zip");
        Path temporary = Files.createTempFile(directory, ".custombiomes-", ".tmp");
        try {
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(temporary), StandardCharsets.UTF_8)) {
                for (var entry : entries.entrySet()) {
                    ZipEntry item = new ZipEntry(entry.getKey()); item.setTime(0);
                    zip.putNextEntry(item); zip.write(entry.getValue()); zip.closeEntry();
                }
            }
            // No REPLACE_EXISTING: an export never overwrites an earlier pack.
            Files.move(temporary, destination);
            return destination;
        } finally { Files.deleteIfExists(temporary); }
    }

    private static byte[] json(JsonObject value) { return (BiomeJson.JSON.toJson(value) + "\n").getBytes(StandardCharsets.UTF_8); }

    private BiomeDatapackExporter() {}
}
