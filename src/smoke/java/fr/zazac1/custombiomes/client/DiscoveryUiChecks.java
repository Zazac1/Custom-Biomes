package fr.zazac1.custombiomes.client;

import fr.zazac1.custombiomes.BiomeProject;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;

/** Real client and integrated-server discovery checks; never injects a fake live snapshot. */
public final class DiscoveryUiChecks {
    private static BiomeEditorScreen editor;
    private static HomeScreen home;

    public static Screen catalogue(Minecraft client, Screen title) {
        EditorPreferences.get().automatic_gui_scale = true;
        client.getWindow().setWindowed(854, 480);
        home = new HomeScreen(title);
        client.gui.setScreen(home);
        press(home, 4);
        require(client.gui.screen() instanceof WorldgenBrowserScreen, "Catalogue entry missing");
        return client.gui.screen();
    }

    public static Screen cloneTemplate(Minecraft client) {
        Screen browser = client.gui.screen();
        press(browser, 4);
        require(client.gui.screen() instanceof BiomeEditorScreen, "Cannot use browser template");
        var draft = (BiomeProject) get(client.gui.screen(), "draft");
        require(draft.hasBase() && draft.baseBiome.equals("minecraft:plains") && !draft.overridesExisting, "Incorrect template");
        client.getWindow().setWindowed(1920, 1080);
        return client.gui.screen();
    }

    public static Screen picker(Minecraft client) {
        editor = (BiomeEditorScreen) client.gui.screen();
        return new BiomePaletteScreen(editor, BiomePalette.Kind.BLOCKS, id -> {
            BiomeProject p = (BiomeProject) get(editor, "draft");
            p.customSurface = true;
            p.topBlock = id;
        });
    }

    public static Screen selectBlock(Minecraft client) {
        Screen screen = client.gui.screen();
        var search = screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
        press(screen, 1);
        require((int) get(screen, "page") == 1, "Page button not handled");
        press(screen, 0);
        require((int) get(screen, "page") == 0, "Previous page not handled");
        search.setValue("minecraft:mycelium");
        var list = screen.children().stream().filter(BiomePalette.class::isInstance).map(BiomePalette.class::cast).findFirst().orElseThrow();
        require(list.children().size() == 1, "Block search");
        var row = list.children().getFirst();
        for (int button : new int[]{3, 1}) {
            require(client.gui.screen() == screen, "Secondary click selected a block");
            screen.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(row.getX() + 10, row.getY() + 8,
                    new net.minecraft.client.input.MouseButtonInfo(button, 0)), false);
        }
        require(client.gui.screen() == editor && ((BiomeProject) get(editor, "draft")).topBlock.equals("minecraft:mycelium"),
                "Picker selection did not reach draft");
        field("custombiomes.editor.id").setValue("invalid");
        require(!save().active, "Error left review enabled");
        return editor;
    }

    private static void press(Screen screen, int i) {
        screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList().get(i)
                .onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0));
    }

    public static Screen browser(Minecraft client, HomeScreen current) {
        home = current;
        var catalog = new WorldgenCatalog(current.target());
        require(catalog.live(), "Loaded catalog did not match the pause-menu world");
        require(!new WorldgenCatalog(EditorTarget.GLOBAL).live(), "Loaded data leaked into global target");
        require(!new WorldgenCatalog(EditorTarget.world(client.gameDirectory.toPath().resolve("saves/not-open"), "Other")).live(), "Loaded data leaked into another world");
        String fixture = "custombiomes_smoke:catalog_fixture";
        require(catalog.dimensionBiomes(fixture).equals(java.util.List.of(fixture)), "Dimension filtering mixed unrelated biomes");
        for (String id : catalog.biomes()) {
            BiomeProject probe = new BiomeProject(); probe.name = "Native clone check";
            catalog.applyBase(probe, id);
            require(probe.wellFormed(), "Loaded biome cannot be cloned: " + id + "; water=" + probe.waterColor);
        }
        require(catalog.features().contains(fixture), "Loaded placed features missed the fixture");
        return new WorldgenBrowserScreen(home);
    }

    public static Screen dimensions(Minecraft client) {
        var browser = new WorldgenBrowserScreen(home);
        client.gui.setScreen(browser);
        try {
            var kind = WorldgenBrowserScreen.class.getDeclaredField("kind"); kind.setAccessible(true); kind.set(browser, BiomePalette.Kind.DIMENSIONS);
            var selected = WorldgenBrowserScreen.class.getDeclaredField("selected"); selected.setAccessible(true); selected.set(browser, "custombiomes_smoke:catalog_fixture");
        } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
        client.gui.setScreen(browser);
        return browser;
    }

    public static Screen climate(Minecraft client) {
        var catalog = new WorldgenCatalog(home.target());
        BiomeProject project = new BiomeProject(); project.name = "Forêt de cristal";
        catalog.applyBase(project, "custombiomes_smoke:catalog_fixture");
        project.dimension = "minecraft:overworld"; project.placement = "climate";
        editor = new BiomeEditorScreen(home, home, project);
        client.gui.setScreen(editor); placement();
        field("custombiomes.distribution.temperature.min").setValue("1.5");
        field("custombiomes.distribution.temperature.max").setValue("1");
        require(!save().active, "Reversed climate range did not disable Save");
        field("custombiomes.distribution.temperature.min").setValue("-0.7");
        require(save().active, "Valid climate range did not enable Save");
        return editor;
    }

    public static Screen checkerboard(Minecraft client) {
        var project = (BiomeProject) get(editor, "draft");
        project.dimension = "custombiomes_smoke:catalog_fixture"; project.placement = "checkerboard";
        project.replacementBiome = "custombiomes_smoke:catalog_fixture";
        client.gui.setScreen(editor); placement();
        field("custombiomes.distribution.scale").setValue("13"); require(!save().active, "Invalid checkerboard scale accepted");
        field("custombiomes.distribution.scale").setValue("2"); require(save().active, "Valid checkerboard scale rejected");
        try {
            BiomeProjectStore.save(home.target(), project.copy());
            var loaded = BiomeProjectStore.list(home.target()).stream().filter(value -> value.projectKey.equals(project.projectKey)).findFirst().orElseThrow();
            require(project.fingerprint().equals(loaded.fingerprint()), "Modded template/distribution roundtrip failed");
        } catch (java.io.IOException error) { throw new IllegalStateException(error); }
        return editor;
    }

    public static Screen compare(Minecraft client, boolean different) throws Exception {
        EditorPreferences.get().automatic_gui_scale = true;
        client.getWindow().setWindowed(1920, 1080);
        var catalog = new WorldgenCatalog(home.target());
        var local = new BiomeProject();
        local.name = "Forest / registry";
        local.overridesExisting = true;
        catalog.applyBase(local, "minecraft:forest");
        require(catalog.comparison(local).equals("registry.match"), "Identical loaded JSON not recognized");
        require(catalog.comparison(local.duplicate()).equals("registry.absent"), "New ID treated as active");
        require(new WorldgenCatalog(EditorTarget.GLOBAL).comparison(local).equals("registry.unknown"), "Global registry leaked");
        if (different) {
            local = home.library().projects().stream().filter(p -> p.id.equals("minecraft:forest")).findFirst().orElseThrow();
            local.temperature = "1.725";
            require(catalog.comparison(local).equals("registry.diff"), "Changed local data marked active");
            home.library().stage(local);
        } else {
            BiomeProjectStore.save(home.target(), local);
        }
        var library = new BiomeLibraryScreen(home);
        library.select(local.projectKey);
        return library;
    }

    public static Screen compactComparison(Minecraft client) {
        EditorPreferences.get().automatic_gui_scale = false;
        client.options.guiScale().set(3);
        client.getWindow().setWindowed(960, 720);
        client.resizeGui();
        return client.gui.screen();
    }

    /** Exercise the real hover branch without moving the OS cursor. */
    public static Screen hoverComparison(Minecraft client) {
        var library = (BiomeLibraryScreen) client.gui.screen();
        require(library.width == 320 && library.height == 240, "Expected compact library");
        return new Screen(library.getTitle()) {
            @Override public void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor g, int x, int y, float delta) {
                library.extractRenderState(g, 58, height - 81, delta);
            }
        };
    }

    public static void disconnected() { require(fr.zazac1.custombiomes.WorldgenDiscovery.loaded() == null, "Stopped server snapshot was retained"); }
    public static Screen compactClimate(Minecraft client) {
        EditorPreferences.get().automatic_gui_scale = false;
        client.options.guiScale().set(3);
        client.resizeGui();
        client.getWindow().setWindowed(960, 720);
        ((BiomeProject) get(editor, "draft")).placement = "climate";
        client.gui.setScreen(editor); placement();
        require(save().active, "Compact layout changed a valid distribution");
        return editor;
    }
    private static void placement() {
        try { var method = BiomeEditorScreen.class.getDeclaredMethod("switchTab", BiomeEditorScreen.Tab.class); method.setAccessible(true); method.invoke(editor, BiomeEditorScreen.Tab.PLACEMENT); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    @SuppressWarnings("unchecked") private static EditBox field(String key) { return ((Map<String, EditBox>) get(editor, "fields")).get(key); }
    private static Button save() { return (Button) get(editor, "save"); }
    private static Object get(Object target, String name) {
        try { var field = target.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(target); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    private static void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
}
