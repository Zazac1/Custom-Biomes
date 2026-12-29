package fr.zazac1.custombiomes.client;

import com.mojang.blaze3d.platform.InputConstants;
import fr.zazac1.custombiomes.BiomeProject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Real-client library checks, confined to a run-smoke profile and synthetic projects. */
public final class BiomeLibraryChecks {
    private static HomeScreen home;
    private static BiomeLibraryScreen library;
    private static BiomeProject source;
    private static BiomeProject copy;
    private static EditorTarget other;
    private static byte[] before;

    public static Screen open(Minecraft client, Screen title) throws Exception {
        require(client.gameDirectory.getName().startsWith("run-smoke-"), "An isolated profile is required");
        client.getWindow().setWindowed(1920, 1080);
        home = new HomeScreen(title);
        home.selectTarget(EditorTarget.GLOBAL);
        source = new BiomeProject();
        source.name = "Forêt bibliothèque " + source.projectKey.substring(0, 8);
        new WorldgenCatalog(home.target()).applyBase(source, "minecraft:plains");
        // Plains already inherits ore_diamond. Use a genuinely additional decoration.
        source.addedFeatures.add(new BiomeProject.Feature("custombiomes_smoke:catalog_fixture", 6));
        BiomeProjectStore.save(home.target(), source);
        other = EditorTarget.world(client.gameDirectory.toPath().resolve("saves/library-other"), "Same display name");
        BiomeProjectStore.save(other, source.copy());
        library = new BiomeLibraryScreen(home);
        client.gui.setScreen(library);
        search().setValue(source.id.toUpperCase(java.util.Locale.ROOT));
        require(shown() == 1, "Case-insensitive ID search failed");
        search().setValue("MINECRAFT:PLAINS");
        require(shown() >= 1, "Starting-biome search failed");
        search().setValue(source.name);
        require(shown() == 1, "Project-name search failed");
        return library;
    }

    public static Screen duplicate(Minecraft client) throws Exception {
        before = Files.readAllBytes(file(client));
        pressRow("custombiomes.library.duplicate");
        require(client.gui.screen() instanceof BiomeEditorScreen, "Duplicate did not open the editor");
        copy = ((BiomeProject) read(client.gui.screen(), "draft"));
        require(!copy.projectKey.equals(source.projectKey) && !copy.id.equals(source.id), "Copy kept the original identity");
        require(copy.baseData.equals(source.baseData) && copy.addedFeatures.equals(source.addedFeatures), "Copy lost biome data");
        copy.baseData.addProperty("copy_only_test", true);
        copy.distribution.minimum.set(0, "-0.8");
        copy.addedFeatures.clear();
        require(!source.baseData.has("copy_only_test") && source.addedFeatures.size() == 1
                && !source.distribution.minimum.getFirst().equals("-0.8"), "Copy shares mutable source data");
        require(Arrays.equals(before, Files.readAllBytes(file(client))), "Opening a copy wrote the library");
        Screen editor = client.gui.screen();
        editor.onClose();
        require(client.gui.screen() instanceof DraftDiscardScreen, "Unsaved copy needs discard confirmation");
        escape(client);
        require(client.gui.screen() == editor, "Escape did not preserve the copied draft");
        return editor;
    }

    public static Screen saveCopy(Minecraft client) throws Exception {
        ((Button) read(client.gui.screen(), "save")).onPress(input());
        BiomeEditorChecks.accept(client);
        require(client.gui.screen() instanceof BiomeLibraryScreen, "Copy was not saved");
        library = (BiomeLibraryScreen) client.gui.screen();
        require(Arrays.equals(before, Files.readAllBytes(file(client))), "Adding draft wrote target");
        search().setValue("");
        require(shown() == 3 && home.dirty(), "Draft or source missing");
        return library;
    }

    public static Screen commitCopy(Minecraft client) throws Exception {
        commit(client);
        require(BiomeProjectStore.list(home.target()).stream().anyMatch(p -> p.projectKey.equals(copy.projectKey)), "Copy missing after save");
        require(original().fingerprint().equals(source.fingerprint()), "Saving a copy changed the original");
        search().setValue(copy.id);
        require(shown() == 1, "Copy cannot be found by its own ID");
        return library;
    }

    public static Screen confirm(Minecraft client) {
        pressRow("custombiomes.library.delete");
        require(client.gui.screen() instanceof ProjectDeleteScreen, "Delete skipped the confirmation");
        return client.gui.screen();
    }

    public static Screen cancel(Minecraft client) throws Exception {
        before = Files.readAllBytes(file(client));
        escape(client);
        require(client.gui.screen() == library && search().getValue().equals(copy.id), "Cancel lost the library or query");
        require(Arrays.equals(before, Files.readAllBytes(file(client))), "Cancelling delete wrote the file");
        return library;
    }

    public static Screen remove(Minecraft client) throws Exception {
        confirm(client);
        before = Files.readAllBytes(file(client));
        press(client.gui.screen(), "custombiomes.library.delete");
        require(client.gui.screen() == library && shown() == 0, "Confirmed deletion did not refresh search results");
        require(home.library().message().equals("library.pending_delete"), "Missing pending deletion status");
        return library;
    }

    public static Screen checkDisk(Minecraft client) throws Exception {
        require(BiomeProjectStore.list(home.target()).stream().noneMatch(p -> p.projectKey.equals(copy.projectKey)), "Confirmed project remains");
        require(original().fingerprint().equals(source.fingerprint()), "Deletion changed the source project");
        require(BiomeProjectStore.list(other).stream().anyMatch(p -> p.projectKey.equals(source.projectKey)), "Deletion leaked to another target");
        require(Arrays.equals(before, Files.readAllBytes(file(client).resolveSibling("custombiomes-projects.json.previous"))), "Previous-file backup is not the pre-delete library");
        verifyRejectedDeletes(client);
        byte[] discarded = Files.readAllBytes(file(client));
        home.library().stage(source.duplicate());
        library.onClose();
        home.onClose();
        press(client.gui.screen(), "custombiomes.library.ignore");
        require(!home.dirty() && Arrays.equals(discarded, Files.readAllBytes(file(client))), "Discard failed");
        client.gui.setScreen(library);
        search().setValue("no-project-matches-this-query");
        require(shown() == 0, "Empty-result search failed");
        return library;
    }

    public static Screen compact(Minecraft client) {
        search().setValue(source.id);
        EditorPreferences.get().automatic_gui_scale = false;
        client.options.guiScale().set(3);
        client.resizeGui();
        client.getWindow().setWindowed(960, 720);
        return library;
    }

    public static void verifyCompact() {
        require(shown() == 1, "Resize lost the search");
        var buttons = library.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
        require(buttons.size() == 10, "Library controls missing");
        for (var a : buttons) for (var b : buttons) if (a != b)
            require(a.getRight() <= b.getX() || a.getX() >= b.getRight() || a.getBottom() <= b.getY()
                    || a.getY() >= b.getBottom(), "Library actions overlap");
    }

    public static Screen unsaved(Minecraft client) throws Exception {
        require(home.dirty() && Arrays.equals(before, Files.readAllBytes(file(client))), "Draft reached disk");
        client.getWindow().setWindowed(854, 480);
        library.onClose();
        home.onClose();
        require(client.gui.screen() instanceof SaveChangesScreen, "Unprotected exit");
        return client.gui.screen();
    }

    public static Screen resume(Minecraft client) throws Exception {
        escape(client);
        require(client.gui.screen() == home && home.dirty(), "Escape lost changes");
        ((Button) home.children().getFirst()).onPress(input());
        require(client.gui.screen() instanceof SaveChangesScreen, "Unprotected target change");
        escape(client);
        client.gui.setScreen(library);
        require(search().getValue().equals(copy.id), "Lost search");
        press(library, "custombiomes.library.undo");
        require(!home.dirty() && shown() == 1, "Undo failed");
        confirm(client);
        press(client.gui.screen(), "custombiomes.library.delete");
        require(shown() == 0 && home.dirty(), "Deletion not staged");
        press(library, "custombiomes.home.save");
        require(!home.dirty(), "Save did not commit");
        search().setValue("");
        client.getWindow().setWindowed(1920, 1080);
        return library;
    }

    static void commit(Minecraft client) {
        press(client.gui.screen(), "custombiomes.home.save");
    }

    private static void verifyRejectedDeletes(Minecraft client) throws Exception {
        byte[] intact = Files.readAllBytes(file(client));
        expectFailure(() -> BiomeProjectStore.delete(home.target(), copy));
        require(Arrays.equals(intact, Files.readAllBytes(file(client))), "Missing-project delete changed data");
        BiomeProject changed = source.copy();
        changed.name += " changed";
        BiomeProjectStore.save(home.target(), changed);
        byte[] updated = Files.readAllBytes(file(client));
        expectFailure(() -> BiomeProjectStore.delete(home.target(), source));
        require(Arrays.equals(updated, Files.readAllBytes(file(client))), "Stale confirmation deleted an updated project");
        BiomeProjectStore.save(home.target(), source);
        intact = Files.readAllBytes(file(client));
        byte[] corrupt = "{invalid project library".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        try {
            Files.write(file(client), corrupt);
            expectFailure(() -> BiomeProjectStore.delete(home.target(), source));
            require(Arrays.equals(corrupt, Files.readAllBytes(file(client))), "Corrupt library overwritten by deletion");
        } finally { Files.write(file(client), intact); }
    }

    private static BiomeProject original() throws IOException {
        return BiomeProjectStore.list(home.target()).stream().filter(p -> p.projectKey.equals(source.projectKey)).findFirst().orElseThrow();
    }
    private static EditBox search() { return library.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow(); }
    private static int shown() { return (int) read(library, "shown"); }
    private static Path file(Minecraft client) { return client.gameDirectory.toPath().resolve("config/custombiomes-projects.json"); }
    private static void pressRow(String key) { press(library, key); }
    private static void press(GuiEventListener parent, String key) {
        for (var child : ((net.minecraft.client.gui.components.events.ContainerEventHandler) parent).children()) {
            if (child instanceof Button button && button.getMessage().getString().equals(Component.translatable(key).getString())) {
                button.onPress(input()); return;
            }
            if (child instanceof net.minecraft.client.gui.components.events.ContainerEventHandler container) {
                for (var nested : container.children()) if (nested instanceof Button button
                        && button.getMessage().getString().equals(Component.translatable(key).getString())) {
                    button.onPress(input()); return;
                }
            }
        }
        throw new AssertionError("Button missing: " + key);
    }
    private static void escape(Minecraft client) { client.gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0)); }
    private static Object read(Object object, String name) {
        try { var field = object.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(object); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    private interface Checked { void run() throws IOException; }
    private static void expectFailure(Checked action) throws IOException {
        try { action.run(); } catch (IOException expected) { return; }
        throw new AssertionError("Unsafe deletion was accepted");
    }
    private static InputWithModifiers input() {
        return new InputWithModifiers() {
            @Override public int input() { return 0; }
            @Override public int modifiers() { return 0; }
        };
    }
    private static void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
    private BiomeLibraryChecks() {}
}
