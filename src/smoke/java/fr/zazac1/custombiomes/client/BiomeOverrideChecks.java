package fr.zazac1.custombiomes.client;

import com.mojang.blaze3d.platform.InputConstants;
import fr.zazac1.custombiomes.BiomeProject;
import java.nio.file.Files;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Local replacement drafts and original-definition reset, without world application. */
public final class BiomeOverrideChecks {
    private static BiomeEditorScreen editor;
    private static HomeScreen home;
    private static String changed;

    public static Screen open(Minecraft client, Screen title) {
        require(client.gameDirectory.getName().startsWith("run-smoke-"), "An isolated profile is required");
        client.getWindow().setWindowed(1920, 1080);
        home = new HomeScreen(title);
        home.selectTarget(EditorTarget.GLOBAL);
        editor = new BiomeEditorScreen(home, home, null);
        client.gui.setScreen(editor);
        String newId = draft().id;
        press(editor, "custombiomes.editor.operation.create");
        require(draft().overridesExisting && draft().id.equals(draft().baseBiome), "Replacement identity mismatch");
        invoke("paletteSelected", String.class, "minecraft:forest");
        require(draft().id.equals("minecraft:forest"), "Choosing another original did not update the replacement ID");
        press(editor, "custombiomes.editor.operation.replace");
        require(!draft().overridesExisting && draft().id.equals(newId), "Switching back lost the new-biome ID");
        press(editor, "custombiomes.editor.operation.create");
        draft().name = "Forest override validation";
        draft().temperature = "2.25";
        draft().waterColor = "#112233";
        draft().customSurface = true;
        draft().inheritFeatures = false;
        draft().addedFeatures.add(new BiomeProject.Feature("minecraft:ore_diamond", 6));
        draft().distribution.minimum.set(0, "-0.8");
        // Rebuild visible fields and validation after intentionally changing the draft fixture.
        client.gui.setScreen(editor);
        require(((Button) read(editor, "save")).active, "An explicit vanilla replacement is rejected");
        BiomeProject copy = draft().duplicate();
        require(!copy.overridesExisting && !copy.id.equals(draft().id), "A replacement copy must create a new biome");
        return editor;
    }

    public static Screen confirm(Minecraft client) {
        changed = draft().fingerprint();
        press(editor, "custombiomes.editor.restore_original");
        require(client.gui.screen() instanceof BiomeResetScreen, "Restoration skipped confirmation");
        return client.gui.screen();
    }

    public static Screen cancel(Minecraft client) {
        client.gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0));
        require(client.gui.screen() == editor && draft().fingerprint().equals(changed), "Cancelling reset modified the draft");
        return editor;
    }

    public static Screen restore(Minecraft client) {
        String key = draft().projectKey;
        String name = draft().name;
        press(editor, "custombiomes.editor.restore_original");
        press(client.gui.screen(), "custombiomes.editor.restore_confirm");
        require(client.gui.screen() == editor, "Restoration did not return to the same editor");
        // Compare emitted JSON: Gson's in-memory Float(0.7) and parsed decimal
        // wrappers differ in double precision even though both serialize as 0.7.
        var emitted = com.google.gson.JsonParser.parseString(draft().biomeJson().toString());
        require(emitted.equals(draft().baseData), "Restoration differs from the original biome JSON: "
                + emitted + " versus " + draft().baseData);
        require(draft().projectKey.equals(key) && draft().name.equals(name) && draft().overridesExisting
                && draft().id.equals("minecraft:forest"), "Restoration changed project identity");
        require(!draft().customSurface && draft().inheritFeatures && draft().addedFeatures.isEmpty(), "Local overrides remain after reset");
        require(draft().distribution.minimum.getFirst().equals("-0.8"), "Reset changed the independent placement plan");
        return editor;
    }

    public static Screen save(Minecraft client) throws Exception {
        BiomeProject expected = draft().copy();
        ((Button) read(editor, "save")).onPress(input());
        BiomeEditorChecks.accept(client);
        require(client.gui.screen() instanceof BiomeLibraryScreen, "Restored replacement was not saved");
        require(home.dirty(), "Editor bypassed working library");
        BiomeLibraryChecks.commit(client);
        BiomeProject stored = BiomeProjectStore.list(home.target()).stream().filter(p -> p.projectKey.equals(expected.projectKey)).findFirst().orElseThrow();
        require(stored.overridesExisting && stored.fingerprint().equals(expected.fingerprint()), "Replacement state lost on save");
        var file = client.gameDirectory.toPath().resolve("config/custombiomes-projects.json");
        byte[] before = Files.readAllBytes(file);
        BiomeProject invalid = stored.copy();
        invalid.id = "minecraft:plains";
        boolean rejected = false;
        try { BiomeProjectStore.save(home.target(), invalid); }
        catch (java.io.IOException expectedError) { rejected = true; }
        require(rejected && java.util.Arrays.equals(before, Files.readAllBytes(file)), "Mismatched replacement target overwrote the project");
        return client.gui.screen();
    }

    private static BiomeProject draft() { return (BiomeProject) read(editor, "draft"); }
    private static void invoke(String method, Class<?> type, Object value) {
        try { var m = BiomeEditorScreen.class.getDeclaredMethod(method, type); m.setAccessible(true); m.invoke(editor, value); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    private static Object read(Object object, String name) {
        try { var field = object.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(object); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    private static boolean tryPress(ContainerEventHandler parent, String key) {
        for (var child : parent.children()) {
            if (child instanceof Button button && button.getMessage().getString().equals(Component.translatable(key).getString())) {
                button.onPress(input()); return true;
            }
            if (child instanceof ContainerEventHandler container && tryPress(container, key)) return true;
        }
        return false;
    }
    private static void press(Screen parent, String key) { require(tryPress(parent, key), "Missing button: " + key); }
    private static InputWithModifiers input() {
        return new InputWithModifiers() {
            @Override public int input() { return 0; }
            @Override public int modifiers() { return 0; }
        };
    }
    private static void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
    private BiomeOverrideChecks() {}
}
