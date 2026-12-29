package fr.zazac1.custombiomes;

import static fr.zazac1.custombiomes.BiomeJson.JSON;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

/** A target-scoped session over the original V1 config. No client, level or registry required. */
public final class BiomeLibrary {
    private static final Object WRITERS = new Object();
    private final Path file;
    private final Path previous;
    private final String target;
    private Snapshot current;

    private record Snapshot(byte[] bytes, JsonObject root, List<BiomeProject> projects) {}

    public BiomeLibrary(Path configDirectory, String target) throws IOException {
        if (target == null || target.isBlank()) throw new IllegalArgumentException("Missing library target");
        this.target = target;
        file = configDirectory.resolve("custombiomes-projects.json");
        previous = file.resolveSibling(file.getFileName() + ".previous");
        reload();
    }

    /** Parse fully before swapping. A rejected reload leaves the last good session readable. */
    public synchronized void reload() throws IOException {
        current = parse(read(file));
    }

    public synchronized List<BiomeProject> projects() {
        return current.projects.stream().map(BiomeProject::copy).toList();
    }

    public synchronized Change stageSave(BiomeProject draft) throws IOException {
        return save(current, draft);
    }

    public synchronized Change stageDelete(BiomeProject expected) throws IOException {
        return delete(current, expected);
    }

    private Change save(Snapshot from, BiomeProject draft) throws IOException {
        if (draft == null) throw new IOException("Missing project");
        draft.checkedDefinition();
        JsonArray projects = entries(from.root).deepCopy();
        int index = indexOf(from, draft.projectKey);
        if (draft.loadedRevision != null && (index < 0 ||
                !draft.loadedRevision.equals(from.projects.get(index).loadedRevision)))
            throw new IOException("Project changed since opening: " + draft.id);
        JsonObject saved = JSON.toJsonTree(draft).getAsJsonObject();
        if (index < 0) projects.add(saved);
        else {
            // Preserve extension fields belonging to the existing project.
            JsonObject original = projects.get(index).getAsJsonObject();
            saved.entrySet().forEach(entry -> original.add(entry.getKey(), entry.getValue()));
        }
        return stage(projects);
    }

    public synchronized Change stageImport(List<BiomeProject> values) throws IOException {
        return append(current, values);
    }

    private Change append(Snapshot from, List<BiomeProject> values) throws IOException {
        if (values.isEmpty() || values.size() > 256) throw new IOException("Invalid project count");
        JsonArray projects = entries(from.root).deepCopy();
        for (BiomeProject value : values) projects.add(JSON.toJsonTree(value));
        // parse() checks both identity and biome IDs, across all existing and pending projects.
        return stage(projects);
    }

    private Change delete(Snapshot from, BiomeProject expected) throws IOException {
        int index = indexOf(from, expected.projectKey);
        if (index < 0 || !from.projects.get(index).fingerprint().equals(expected.fingerprint()))
            throw new IOException("Project disappeared or changed since confirmation");
        JsonArray projects = entries(from.root).deepCopy();
        projects.remove(index);
        return stage(projects);
    }

    /** Restore only this target from the previous complete file, preserving all other targets. */
    public synchronized Change stageRollback() throws IOException {
        byte[] bytes = read(previous);
        if (bytes == null) throw new IOException("No previous library");
        return stage(entries(parse(bytes).root));
    }

    private int indexOf(Snapshot from, String key) {
        for (int i = 0; i < from.projects.size(); i++)
            if (from.projects.get(i).projectKey.equals(key)) return i;
        return -1;
    }

    private Change stage(JsonArray projects) throws IOException {
        JsonObject root = current.root.deepCopy();
        root.getAsJsonObject("targets").add(target, projects);
        byte[] bytes = JSON.toJson(root).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > BiomeJson.MAX_BYTES) throw new IOException("Project library exceeds 16 MiB");
        return new Change(current, parse(bytes));
    }

    /** Dropping a change cancels it. Only commit touches the filesystem. */
    public final class Change {
        private final Snapshot base;
        private final Snapshot next;

        private Change(Snapshot base, Snapshot next) { this.base = base; this.next = next; }

        public List<BiomeProject> projects() {
            return next.projects.stream().map(BiomeProject::copy).toList();
        }

        /** Extend the pending snapshot without changing the original CAS baseline. */
        public Change saveNext(BiomeProject project) throws IOException {
            synchronized (BiomeLibrary.this) {
                if (current != base) throw new IOException("Expired change");
                return save(next, project);
            }
        }

        public Change importNext(List<BiomeProject> values) throws IOException {
            synchronized (BiomeLibrary.this) {
                if (current != base) throw new IOException("Expired change");
                return append(next, values);
            }
        }

        public Change deleteNext(BiomeProject project) throws IOException {
            synchronized (BiomeLibrary.this) {
                if (current != base) throw new IOException("Expired change");
                return delete(next, project);
            }
        }

        public void commit() throws IOException {
            synchronized (BiomeLibrary.this) {
                synchronized (WRITERS) {
                    if (current != base || !Arrays.equals(base.bytes, read(file)))
                        throw new IOException("Stale project library; reload before saving");
                    Files.createDirectories(file.getParent());
                    if (base.bytes != null) replace(previous, base.bytes);
                    replace(file, next.bytes);
                    current = next;
                }
            }
        }
    }

    private static void replace(Path destination, byte[] bytes) throws IOException {
        Path temporary = Files.createTempFile(destination.getParent(), ".custombiomes-", ".tmp");
        try {
            Files.write(temporary, bytes);
            // Refuse to risk an existing library on a filesystem without atomic rename.
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary); }
    }

    private static byte[] read(Path path) throws IOException {
        if (Files.notExists(path)) return null;
        try (var input = Files.newInputStream(path)) { return BiomeJson.read(input, BiomeJson.MAX_BYTES); }
    }

    private JsonArray entries(JsonObject root) {
        var targets = root.getAsJsonObject("targets");
        return targets.has(target) ? targets.getAsJsonArray(target) : new JsonArray();
    }

    private Snapshot parse(byte[] bytes) throws IOException {
        if (bytes == null) {
            JsonObject root = new JsonObject();
            root.addProperty("format_version", 1);
            root.addProperty("minecraft_version", "26.3");
            root.add("targets", new JsonObject());
            return new Snapshot(null, root, List.of());
        }
        try {
            JsonObject root = BiomeJson.object(bytes);
            BiomeJson.version(root, "format_version", 1);
            if (!"26.3".equals(BiomeJson.string(root, "minecraft_version")) || !root.has("targets")
                    || !root.get("targets").isJsonObject()) throw new IOException("Unsupported project library");
            var projects = new ArrayList<BiomeProject>();
            var keys = new HashSet<String>();
            var ids = new HashSet<String>();
            for (var entry : entries(root)) {
                JsonObject object = entry.getAsJsonObject();
                // Gson's constructor defaults generate identities. Never invent them for stored projects.
                String key = BiomeJson.string(object, "projectKey");
                String id = BiomeJson.string(object, "id");
                if (!ids.add(id) || !keys.add(key)) throw new IOException("Duplicate project or biome ID: " + id);
                BiomeProject project = JSON.fromJson(object, BiomeProject.class);
                project.checkedDefinition();
                project.loadedRevision = project.fingerprint();
                projects.add(project);
            }
            return new Snapshot(bytes, root, List.copyOf(projects));
        } catch (RuntimeException error) { throw new IOException("Invalid project library; original preserved", error); }
    }
}
