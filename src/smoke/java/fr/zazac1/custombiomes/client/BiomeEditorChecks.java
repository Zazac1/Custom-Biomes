package fr.zazac1.custombiomes.client;

import com.google.gson.JsonParser;
import fr.zazac1.custombiomes.BiomeProject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import com.mojang.blaze3d.platform.InputConstants;

/** Creation/editing validation in a real client; only local project files are written. */
public final class BiomeEditorChecks {
    private static BiomeEditorScreen editor;
    private static HomeScreen home;
    private static BiomeProject saved;

    public static Screen open(Minecraft client, Screen title) {
        require(client.gameDirectory.getName().startsWith("run-smoke-"), "An isolated profile is required");
        home = new HomeScreen(title);
        home.selectTarget(EditorTarget.GLOBAL);
        press(home, 3);
        editor = (BiomeEditorScreen) client.gui.screen();
        require(draft().hasBase(), "Vanilla biome template did not load from Minecraft resources");
        return editor;
    }

    public static Screen climate(Minecraft client, Screen title) {
        open(client, title);
        var p = draft();
        p.name = "Alpine";
        p.id = fr.zazac1.custombiomes.smoke.TerrainLab.BIOME;
        p.placement = "climate";
        p.customSurface = true;
        p.topBlock = "minecraft:red_concrete";
        p.underBlock = "minecraft:purple_concrete";
        p.underwaterBlock = "minecraft:orange_concrete";
        p.inheritFeatures = false;
        tab(client, "PLACEMENT");
        String prefix = "custombiomes.distribution.";
        field(prefix + "depth.min").setValue("1.2");
        require(!saveButton().active, "Inverted climate range accepted");
        field(prefix + "depth.min").setValue("-0.08");
        field(prefix + "depth.max").setValue("0.08");
        field(prefix + "temperature.max").setValue("0.2");
        field(prefix + "offset").setValue("0.125");
        require(saveButton().active, "Valid climate plan rejected");
        return editor;
    }

    public static Screen saveClimate(Minecraft client) throws Exception {
        review(client);
        accept(client);
        BiomeLibraryChecks.commit(client);
        var stored = BiomeProjectStore.list(home.target()).getFirst();
        require(stored.fingerprint().equals(draft().fingerprint()), "Lost climate plan");
        return client.gui.screen();
    }

    public static void verifyGeneral() {
        require(VanillaWorldgenCatalog.biomes().size() == 67 && VanillaWorldgenCatalog.features().size() == 273, "Wrong 26.3 catalog");
        field("custombiomes.editor.name").setValue("");
        require(!saveButton().active, "Empty names must disable Save");
        field("custombiomes.editor.name").setValue("Forêt de brume");
        field("custombiomes.editor.id").setValue("bad id");
        require(!saveButton().active, "Invalid IDs must disable Save");
        field("custombiomes.editor.id").setValue("custombiomes:validation_" + draft().projectKey.substring(0, 8));
        field("custombiomes.editor.temperature").setValue("NaN");
        require(!saveButton().active, "Nonfinite climate must disable Save");
        field("custombiomes.editor.temperature").setValue("2.25");
        require(saveButton().active, "Finite temperatures above 1 must be supported");
        draft().baseData.addProperty("preserved_test_field", "keep me");
    }

    public static Screen tab(Minecraft client, String name) {
        client.gui.setScreen(editor);
        try {
            var method = BiomeEditorScreen.class.getDeclaredMethod("switchTab", BiomeEditorScreen.Tab.class);
            method.setAccessible(true);
            method.invoke(editor, BiomeEditorScreen.Tab.valueOf(name));
        } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
        return editor;
    }

    public static void verifySurface() {
        select("minecraft:mycelium");
        require(draft().customSurface && draft().topBlock.equals("minecraft:mycelium"), "Block palette selection failed");
        field("custombiomes.editor.soil_depth").setValue("0");
        require(!saveButton().active, "Zero depth must disable Save");
        field("custombiomes.editor.soil_depth").setValue("4");
        require(saveButton().active, "Valid depth must enable Save");
    }

    public static void verifyDecorations() {
        String id = VanillaWorldgenCatalog.features().stream().filter(value -> !draft().containsFeature(value)).findFirst().orElseThrow();
        int before = draft().addedFeatures.size();
        select(id);
        select(id);
        require(draft().addedFeatures.size() == before + 1, "Repeated feature was added twice");
        // A notification must not alter or invalidate the draft.
        require(saveButton().active, "Duplicate click should keep the existing valid draft");
    }

    public static void verifyAppearance() {
        field("custombiomes.editor.water_color").setValue("#ZZ0000");
        require(!saveButton().active, "Invalid colors must disable Save");
        field("custombiomes.editor.water_color").setValue("#112233");
        field("custombiomes.editor.sky_color").setValue("#99aabb");
        require(saveButton().active, "Valid colors must enable Save");
    }

    public static Screen confirm(Minecraft client) {
        editor.onClose();
        require(client.gui.screen() instanceof DraftDiscardScreen, "Dirty draft needs confirmation");
        return client.gui.screen();
    }

    public static Screen keep(Minecraft client) {
        client.gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0));
        require(client.gui.screen() == editor && draft().name.equals("Forêt de brume"), "Escape must preserve draft");
        return editor;
    }

    public static Screen review(Minecraft client) throws Exception {
        saveButton().onPress(input());
        require(client.gui.screen() instanceof BiomeReviewScreen, "Review missing");
        var json = (String) read(client.gui.screen(), "json");
        require(JsonParser.parseString(json).equals(JsonParser.parseString(draft().checkedDefinition().toString())), "Wrong projection");
        return client.gui.screen();
    }

    public static Screen raw(Minecraft client) {
        press(client.gui.screen(), 0);
        require((boolean) read(client.gui.screen(), "raw"), "Raw view missing");
        return client.gui.screen();
    }

    public static void accept(Minecraft client) {
        require(client.gui.screen() instanceof BiomeReviewScreen, "Skipped review");
        press(client.gui.screen(), 3);
    }

    public static Screen save(Minecraft client) throws Exception {
        saved = draft().copy();
        String beforeBase = saved.baseData.toString();
        var projected = saved.biomeJson();
        require(projected.get("preserved_test_field").getAsString().equals("keep me"), "Unknown base fields were lost");
        require(projected.get("carvers").equals(saved.baseData.get("carvers")), "Carvers changed");
        require(projected.getAsJsonObject("attributes").has("minecraft:gameplay/natural_mob_spawns"), "Mob spawns were lost");
        require(projected.getAsJsonObject("attributes").get("minecraft:visual/sky_color").getAsString().equals("#99aabb"), "Wrong 26.3 sky-color field");
        require(!projected.has("top_block") && !projected.has("name") && !projected.has("surface_rule"), "Editor-only fields leaked into biome JSON");
        require(saved.baseData.toString().equals(beforeBase), "Projection mutated base data");
        client.gui.screen().onClose();
        require(client.gui.screen() == editor && saved.fingerprint().equals(draft().fingerprint()), "Review lost draft");
        review(client);
        accept(client);
        require(client.gui.screen() instanceof BiomeLibraryScreen, "Save must open the target library");
        require(home.dirty(), "Editor bypassed working library");
        BiomeLibraryChecks.commit(client);
        var loaded = BiomeProjectStore.list(home.target()).stream().filter(value -> value.projectKey.equals(saved.projectKey)).findFirst().orElseThrow();
        require(loaded.fingerprint().equals(saved.fingerprint()), "Saved project did not round-trip");
        EditorTarget other = EditorTarget.world(client.gameDirectory.toPath().resolve("saves/unopened-other-world"), "Other world");
        require(BiomeProjectStore.list(other).stream().noneMatch(value -> value.projectKey.equals(saved.projectKey)), "Projects leaked between targets");
        return client.gui.screen();
    }

    public static Screen afterExport(Minecraft client) throws Exception {
        DatapackExportChecks.verifyCreated(client, saved);
        return reopen(client);
    }

    public static Screen reopen(Minecraft client) throws Exception {
        var existing = BiomeProjectStore.list(home.target()).stream().filter(value -> value.projectKey.equals(saved.projectKey)).findFirst().orElseThrow();
        editor = new BiomeEditorScreen(home, client.gui.screen(), existing);
        return editor;
    }

    public static void verifyFailedSave(Minecraft client) throws Exception {
        Path file = client.gameDirectory.toPath().resolve("config/custombiomes-projects.json");
        byte[] previous = Files.readAllBytes(file);
        byte[] invalid = "{invalid library".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        try {
            Files.write(file, invalid);
            boolean rejected = false;
            try { BiomeProjectStore.save(home.target(), draft().copy()); }
            catch (java.io.IOException expected) { rejected = true; }
            require(rejected && java.util.Arrays.equals(invalid, Files.readAllBytes(file)), "Corrupt library was overwritten");
        } finally { Files.write(file, previous); }
    }

    public static Screen compact(Minecraft client) {
        EditorPreferences.get().automatic_gui_scale = false;
        client.options.guiScale().set(3);
        client.resizeGui();
        client.getWindow().setWindowed(960, 720);
        return editor;
    }

    public static Screen compactPicker(Minecraft client) {
        client.gui.setScreen(editor);
        return new BiomePaletteScreen(editor, BiomePalette.Kind.BLOCKS, id -> draft().topBlock = id);
    }

    public static void finish(Minecraft client) throws Exception {
        verifyFailedSave(client);
        require(Files.isRegularFile(client.gameDirectory.toPath().resolve("config/custombiomes-projects.json.previous"))
                || BiomeProjectStore.list(home.target()).size() == 1, "Expected a recoverable library");
    }

    private static void select(String id) {
        try {
            var method = BiomeEditorScreen.class.getDeclaredMethod("paletteSelected", String.class);
            method.setAccessible(true);
            method.invoke(editor, id);
        } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }

    @SuppressWarnings("unchecked") private static EditBox field(String key) {
        return ((Map<String, EditBox>) read(editor, "fields")).get(key);
    }
    private static BiomeProject draft() { return (BiomeProject) read(editor, "draft"); }
    private static Button saveButton() { return (Button) read(editor, "save"); }
    private static Object read(Object object, String name) {
        try { var field = object.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(object); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    private static void press(Screen screen, int index) {
        screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList().get(index).onPress(input());
    }
    private static InputWithModifiers input() {
        return new InputWithModifiers() {
            @Override public int input() { return 0; }
            @Override public int modifiers() { return 0; }
        };
    }
    private static void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
    private BiomeEditorChecks() {}
}
