package fr.zazac1.custombiomes.client;

import fr.zazac1.custombiomes.BiomeLibrary;
import fr.zazac1.custombiomes.BiomeProject;
import java.io.IOException;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Client target adapter. All format, validation and commit rules live in common code. */
final class BiomeProjectStore {
    static BiomeLibrary open(EditorTarget target) throws IOException {
        return new BiomeLibrary(FabricLoader.getInstance().getConfigDir(), target.isGlobal() ? "global" : target.id());
    }

    static List<BiomeProject> list(EditorTarget target) throws IOException {
        return open(target).projects();
    }

    static void save(EditorTarget target, BiomeProject project) throws IOException {
        open(target).stageSave(project).commit();
    }

    static void delete(EditorTarget target, BiomeProject expected) throws IOException {
        open(target).stageDelete(expected).commit();
    }

    private BiomeProjectStore() {}
}
