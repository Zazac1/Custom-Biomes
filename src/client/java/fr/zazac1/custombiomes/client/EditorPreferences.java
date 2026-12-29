package fr.zazac1.custombiomes.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import fr.zazac1.custombiomes.CustomBiomesMod;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;

/** Client preferences only. Does not write into a save or store biome definitions. */
final class EditorPreferences {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("custombiomes-editor.json");
    private static EditorPreferences cached;
    boolean automatic_gui_scale = true;
    boolean selected_world_ambiguous;
    boolean guide_dismissed;
    fr.zazac1.custombiomes.client.tutorial.TutorialFlow.Checkpoint guide_progress;
    String selected_world_id = "";
    String selected_world_name = "";
    String selected_world_path = "";

    static EditorPreferences get() {
        if (cached != null) return cached;
        cached = new EditorPreferences();
        if (!Files.isRegularFile(FILE)) return cached;
        try {
            EditorPreferences loaded = GSON.fromJson(Files.readString(FILE), EditorPreferences.class);
            if (loaded != null && loaded.selected_world_id != null && loaded.selected_world_name != null) cached = loaded;
        } catch (IOException | RuntimeException error) {
            CustomBiomesMod.LOGGER.warn("Cannot read Custom Biomes editor preferences; keeping defaults", error);
        }
        return cached;
    }

    EditorTarget selectedTarget() {
        return selected_world_id.isEmpty() || selected_world_name.isBlank()
                ? EditorTarget.GLOBAL : new EditorTarget(selected_world_id, selected_world_name,
                        selected_world_path == null ? "" : selected_world_path);
    }

    boolean select(EditorTarget target, boolean ambiguous) {
        selected_world_ambiguous = ambiguous;
        selected_world_id = target.id();
        selected_world_name = target.name();
        selected_world_path = target.savePath();
        return save();
    }

    boolean save() {
        Path temporary = FILE.resolveSibling(FILE.getFileName() + ".tmp");
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(temporary, GSON.toJson(this));
            try {
                Files.move(temporary, FILE, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, FILE, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException | RuntimeException error) {
            CustomBiomesMod.LOGGER.error("Cannot save Custom Biomes editor preferences", error);
            return false;
        }
    }
}
