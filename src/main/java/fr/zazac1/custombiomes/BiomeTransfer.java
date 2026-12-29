package fr.zazac1.custombiomes;

import static fr.zazac1.custombiomes.BiomeJson.JSON;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** Portable V1 projects. Contains no target, world path, local revision or installation instructions. */
public final class BiomeTransfer {
    public static Path export(Path directory, List<BiomeProject> projects) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("format_version", 1);
        root.addProperty("minecraft_version", "26.3");
        root.add("custombiomes_projects", JSON.toJsonTree(projects));
        byte[] bytes = JSON.toJson(root).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > BiomeJson.MAX_BYTES) throw new IOException("Project bundle exceeds 16 MiB");
        decode(bytes);
        Files.createDirectories(directory);
        Path file = directory.resolve("custombiomes-" + UUID.randomUUID() + ".json");
        Path temporary = Files.createTempFile(directory, ".custombiomes-", ".tmp");
        try {
            Files.write(temporary, bytes);
            return Files.move(temporary, file);
        } finally { Files.deleteIfExists(temporary); }
    }

    public static List<BiomeProject> read(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Expected a regular file");
        try (var stream = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            return decode(BiomeJson.read(stream, BiomeJson.MAX_BYTES));
        }
    }

    private static List<BiomeProject> decode(byte[] bytes) throws IOException {
        try {
            JsonObject root = BiomeJson.object(bytes);
            BiomeJson.version(root, "format_version", 1);
            if (!"26.3".equals(BiomeJson.string(root, "minecraft_version"))) throw new IOException("Unsupported Minecraft version");
            var entries = root.getAsJsonArray("custombiomes_projects");
            if (entries == null || entries.isEmpty() || entries.size() > 256) throw new IOException("Invalid project count");
            var keys = new HashSet<String>();
            var ids = new HashSet<String>();
            var result = new ArrayList<BiomeProject>();
            for (var entry : entries) {
                var object = entry.getAsJsonObject();
                String key = BiomeJson.string(object, "projectKey");
                String id = BiomeJson.string(object, "id");
                if (!keys.add(key) || !ids.add(id)) throw new IOException("Duplicate project or biome ID");
                BiomeProject value = JSON.fromJson(object, BiomeProject.class);
                value.checkedDefinition();
                if (value.name.length() > 200 || value.name.chars().anyMatch(Character::isISOControl)
                        || !JSON.toJsonTree(value).equals(object)) throw new IOException("Unsupported project fields");
                result.add(value);
            }
            return List.copyOf(result);
        } catch (RuntimeException error) { throw new IOException("Invalid project bundle", error); }
    }

    private BiomeTransfer() {}
}
