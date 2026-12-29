package fr.zazac1.custombiomes.client;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.network.chat.Component;

/** An editor destination, independent of any future biome data format. */
public record EditorTarget(String id, String name, String savePath) {
    public static final EditorTarget GLOBAL = new EditorTarget("", "");

    public EditorTarget(String id, String name) { this(id, name, ""); }

    public EditorTarget {
        if (id == null || name == null || savePath == null) throw new IllegalArgumentException("Null target context");
        if (id.isEmpty()) { name = ""; savePath = ""; }
    }

    public static EditorTarget world(Path directory, String name) {
        String path = directory.toAbsolutePath().normalize().toString();
        return new EditorTarget("world-" + UUID.nameUUIDFromBytes(path.getBytes(StandardCharsets.UTF_8)), name, path);
    }

    /** Validate optional cross-mod context without changing this target's historical library identifier. */
    public EditorTarget forLink(boolean locked) {
        if (isGlobal()) {
            if (locked) throw new IllegalArgumentException("A global target cannot be locked");
            return GLOBAL;
        }
        var client = net.minecraft.client.Minecraft.getInstance();
        Path saves = client.getLevelSource().getBaseDir().toAbsolutePath().normalize();
        try {
            Path requested = savePath.isBlank() ? null : Path.of(savePath);
            if (requested == null) {
                // Older preferences contain only the hash. Resolve it by folder identity, never by display name.
                try (var folders = java.nio.file.Files.list(saves)) {
                    requested = folders.filter(java.nio.file.Files::isDirectory)
                            .filter(path -> world(path, name).id().equals(id)).findFirst().orElseThrow();
                }
            }
            if (!requested.isAbsolute()) throw new IllegalArgumentException("An absolute save path is required");
            requested = requested.normalize();
            Path real = requested.toRealPath();
            if (!real.getParent().equals(saves.toRealPath()) || (!java.nio.file.Files.isRegularFile(real.resolve("level.dat"))
                    && !java.nio.file.Files.isRegularFile(real.resolve("level.dat_old")))) throw new IllegalArgumentException("Not a local save");
            if (!world(requested, name).id().equals(id)) throw new IllegalArgumentException("Save path does not match target identifier");
            if (name.length() > 512) throw new IllegalArgumentException("World name too long");
            if (locked) {
                var server = client.getSingleplayerServer();
                if (server == null || !real.equals(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toRealPath()))
                    throw new IllegalArgumentException("Locked target is not the current local world");
            }
            return world(requested, name);
        } catch (java.io.IOException error) { throw new IllegalArgumentException("Local save unavailable", error); }
    }

    public boolean isGlobal() { return id.isEmpty(); }

    Component description() {
        if (savePath.isBlank()) return displayName();
        try {
            Path folder = Path.of(savePath).getFileName();
            if (folder != null && !name.equals(folder.toString()))
                return Component.literal(name + " · " + folder);
        } catch (java.nio.file.InvalidPathException ignored) { /* Legacy preference. */ }
        return displayName();
    }

    public Component displayName() {
        return isGlobal() ? Component.translatable("custombiomes.target.global") : Component.literal(name);
    }
}
