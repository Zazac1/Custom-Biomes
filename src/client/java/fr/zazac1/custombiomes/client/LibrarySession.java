package fr.zazac1.custombiomes.client;

import fr.zazac1.custombiomes.BiomeLibrary;
import fr.zazac1.custombiomes.BiomeProject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** One Home, one target. Commit the entire batch once, or leave disk untouched. */
final class LibrarySession {
    private final BiomeLibrary store;
    private final List<BiomeLibrary.Change> undo = new ArrayList<>();
    private BiomeLibrary.Change work;
    private java.util.Map<String, String> saved;
    private String message = "";

    LibrarySession(EditorTarget target) throws IOException { store = BiomeProjectStore.open(target); }
    List<BiomeProject> projects() { return work == null ? store.projects() : work.projects(); }
    boolean dirty() { return work != null; }
    boolean canUndo() { return !undo.isEmpty(); }
    String message() { return message; }
    boolean modified(BiomeProject project) {
        if (!dirty()) return false;
        if (saved == null) {
            saved = new java.util.HashMap<>();
            for (var p : store.projects()) saved.put(p.projectKey, p.fingerprint());
        }
        return !project.fingerprint().equals(saved.get(project.projectKey));
    }
    void stage(BiomeProject p) throws IOException {
        accept(work == null ? store.stageSave(p) : work.saveNext(p));
    }
    void stageImport(List<BiomeProject> incoming) throws IOException {
        accept(work == null ? store.stageImport(incoming) : work.importNext(incoming));
    }
    void remove(BiomeProject p) throws IOException {
        accept(work == null ? store.stageDelete(p) : work.deleteNext(p));
        message = "library.pending_delete";
    }
    private void accept(BiomeLibrary.Change next) {
        if (undo.size() >= 5) undo.removeFirst();
        undo.add(work);
        work = next;
        message = "";
    }
    void undo() {
        if (!canUndo()) return;
        work = undo.removeLast();
        message = "";
    }
    void discard() { work = null; saved = null; undo.clear(); message = ""; }
    boolean save() {
        if (!dirty()) return true;
        try {
            work.commit();
            discard();
            message = "library.saved";
            return true;
        } catch (IOException error) {
            fr.zazac1.custombiomes.CustomBiomesMod.LOGGER.error("Failed to commit biome projects", error);
            message = "library.conflict";
            return false;
        }
    }
}
