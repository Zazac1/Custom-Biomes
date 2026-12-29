package fr.zazac1.custombiomes.client;

import com.google.gson.JsonParser;
import fr.zazac1.custombiomes.BiomeDatapackExporter;
import fr.zazac1.custombiomes.BiomePackIndex;
import fr.zazac1.custombiomes.BiomeProject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipFile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** Exports through the real screen, then inspects the exact pack loaded by the server check. */
public final class DatapackExportChecks {
    private static DatapackExportScreen screen;
    private static HomeScreen home;
    private static Path portable;
    private static List<BiomeProject> projects;

    public static Screen open(Minecraft client, Screen parent) throws Exception {
        require(client.gameDirectory.getName().startsWith("run-smoke-"), "An isolated profile is required");
        EditorPreferences.get().automatic_gui_scale = true;
        client.getWindow().setWindowed(1920, 1080);
        home = new HomeScreen(parent);
        home.selectTarget(EditorTarget.world(client.gameDirectory.toPath().resolve("saves/export-" + java.util.UUID.randomUUID()), "Export"));
        WorldgenCatalog catalog = new WorldgenCatalog(EditorTarget.GLOBAL);
        BiomeProject added = new BiomeProject();
        catalog.applyBase(added, "minecraft:forest");
        added.id = "custombiomes_beta:mist_forest"; added.name = "Beta export forest";
        added.temperature = "1.25"; added.waterColor = "#55aacc"; added.skyColor = "#778899";
        added.customSurface = true; added.topBlock = "minecraft:mycelium";
        BiomeProject replacement = new BiomeProject();
        catalog.applyBase(replacement, "minecraft:plains");
        replacement.overridesExisting = true; replacement.id = replacement.baseBiome;
        replacement.name = "Beta plains replacement"; replacement.waterColor = "#112233";
        projects = List.of(added, replacement);
        for (BiomeProject project : projects) BiomeProjectStore.save(home.target(), project);
        press(home, "button.export");
        screen = (DatapackExportScreen) client.gui.screen();
        return screen;
    }

    public static Screen write() {
        Button button = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getMessage().getString().equals(Component.translatable("custombiomes.export.write").getString())).findFirst().orElseThrow();
        require(button.active, "Export button disabled for valid saved definitions");
        button.onPress(new InputWithModifiers() {
            @Override public int input() { return 0; }
            @Override public int modifiers() { return 0; }
        });
        return screen;
    }

    public static boolean ready(Screen current) {
        return !(current instanceof DatapackExportScreen || current instanceof ProjectImportScreen) || !(boolean) read(current, "busy");
    }

    private static void press(Screen parent, String key) {
        Button b = parent.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(row -> row.getMessage().equals(Component.translatable("custombiomes." + key))).findFirst().orElseThrow();
        require(b.active, "Disabled " + key);
        b.onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0));
    }

    public static Screen exportCreated(Minecraft client) {
        press(client.gui.screen(), "button.export");
        press(client.gui.screen(), "export.write");
        return client.gui.screen();
    }

    public static void verifyCreated(Minecraft client, BiomeProject project) throws Exception {
        Path path = (Path) read(client.gui.screen(), "exported");
        String[] parts = project.id.split(":");
        try (ZipFile zip = new ZipFile(path.toFile())) {
            var entry = zip.getEntry("data/" + parts[0] + "/worldgen/biome/" + parts[1] + ".json");
            try (var input = zip.getInputStream(entry)) {
                var value = JsonParser.parseString(new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                require(value.equals(JsonParser.parseString(project.checkedDefinition().toString())), "Saved UI creation differs from its single-project export");
            }
        }
        client.gui.screen().onClose();
    }

    public static Screen exportProjects() {
        press(screen, "transfer.json");
        return screen;
    }

    public static Screen preview(Minecraft client) throws Exception {
        portable = (Path) read(screen, "exported");
        require(portable != null && !Files.readString(portable).contains(home.target().id()), "Leaked target");
        screen.onClose();
        home.selectTarget(EditorTarget.world(client.gameDirectory.toPath().resolve("saves/import-test"), "Import"));
        press(home, "button.import");
        Screen input = client.gui.screen();
        input.onFilesDrop(List.of(portable));
        return input;
    }

    public static Screen imported(Minecraft client) throws Exception {
        press(client.gui.screen(), "transfer.add");
        require(client.gui.screen() instanceof BiomeLibraryScreen && home.dirty()
                && BiomeProjectStore.list(home.target()).isEmpty(), "Import committed early");
        var values = home.library().projects();
        require(values.size() == 2 && values.getFirst().fingerprint().equals(projects.getFirst().fingerprint()),
                "Import changed project settings");
        return client.gui.screen();
    }

    public static Screen undoImport(Minecraft client) throws Exception {
        press(client.gui.screen(), "library.undo");
        require(!home.dirty() && home.library().projects().isEmpty(), "Must undo the entire batch");
        client.gui.screen().onClose();
        press(home, "button.import");
        client.gui.screen().onFilesDrop(List.of(portable));
        return client.gui.screen();
    }

    public static Screen duplicate(Minecraft client) throws Exception {
        imported(client);
        press(client.gui.screen(), "home.save");
        require(!home.dirty() && BiomeProjectStore.list(home.target()).size() == 2, "Batch failed");
        client.gui.screen().onClose();
        client.getWindow().setWindowed(960, 720);
        EditorPreferences.get().automatic_gui_scale = false;
        client.options.guiScale().set(3);
        client.resizeGui();
        press(home, "button.import");
        Screen input = client.gui.screen();
        input.children().stream().filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                .map(net.minecraft.client.gui.components.EditBox.class::cast).findFirst().orElseThrow().setValue(portable.toString());
        press(input, "transfer.read");
        return input;
    }

    public static void conflict(Minecraft client) {
        Screen input = client.gui.screen();
        require(!home.dirty() && !((Button) read(input, "accept")).active
                && ((Component) read(input, "status")).getString().contains(projects.getFirst().id), "Missing conflict");
    }

    public static Screen missing(Minecraft client) throws Exception {
        Path missing = portable.resolveSibling("missing.json");
        var json = JsonParser.parseString(Files.readString(portable)).getAsJsonObject();
        json.getAsJsonArray("custombiomes_projects").get(1).getAsJsonObject().addProperty("dimension", "absent:test");
        Files.writeString(missing, json.toString());
        home.selectTarget(EditorTarget.world(client.gameDirectory.toPath().resolve("saves/missing-test"), "Missing"));
        press(home, "button.import");
        client.gui.screen().onFilesDrop(List.of(missing));
        return client.gui.screen();
    }

    public static void verifyMissing(Minecraft client) {
        refused(client);
        require(((Component) read(client.gui.screen(), "status")).getString().contains("absent:test"), "Wrong missing reference");
    }

    public static Screen invalid(Minecraft client) throws Exception {
        Path bad = portable.resolveSibling("invalid.json");
        Files.writeString(bad, "{}");
        client.gui.screen().onFilesDrop(List.of(bad));
        return client.gui.screen();
    }
    public static void refused(Minecraft client) {
        require(!home.dirty() && !((Button) read(client.gui.screen(), "accept")).active, "Corrupt file accepted");
    }

    public static void verify(Minecraft client) {
        try {
            Path file = (Path) read(screen, "exported");
            require(file != null && Files.isRegularFile(file), "No ZIP produced by the export screen");
            try (ZipFile zip = new ZipFile(file.toFile())) {
                require(zip.size() == 5, "Unexpected export entries");
                try (var stream = zip.getInputStream(zip.getEntry(BiomePackIndex.FILE))) {
                    var entries = BiomePackIndex.read(stream).biomes();
                    require(entries.size() == 2 && entries.getFirst().id().equals(projects.getFirst().id)
                            && entries.getFirst().surfaceOmitted() && !entries.getFirst().replacesExisting()
                            && entries.getLast().replacesExisting() && entries.getLast().id().equals("minecraft:plains"),
                            "Wrong V1 report from the saved library");
                }
                for (BiomeProject p : projects) {
                    String[] id = p.id.split(":");
                    String path = "data/" + id[0] + "/worldgen/biome/" + id[1] + ".json";
                    var actual = JsonParser.parseString(new String(zip.getInputStream(zip.getEntry(path)).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                    require(actual.equals(JsonParser.parseString(p.biomeJson().toString())), "Exported definition differs from the editor");
                    require(!actual.getAsJsonObject().has("customSurface") && !actual.getAsJsonObject().has("distribution"), "Blueprint fields leaked into Minecraft data");
                }
                var meta = JsonParser.parseString(new String(zip.getInputStream(zip.getEntry("pack.mcmeta")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                require(meta.getAsJsonObject().getAsJsonObject("pack").get("pack_format").getAsInt() == 121, "Wrong 26.3 data format");
                String report = new String(zip.getInputStream(zip.getEntry("custombiomes-export-report.json")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                require(report.contains("custom_surface_not_exported") && !report.contains(client.gameDirectory.toString()), "Missing limitations or leaked local path");
            }
            long before;
            try (var files = Files.list(file.getParent())) { before = files.count(); }
            for (String id : List.of("bad:../escape", "bad:/absolute", "..:escape", "bad:folder//empty")) {
                BiomeProject invalid = projects.getFirst().copy(); invalid.id = id;
                rejected(file.getParent(), List.of(invalid));
            }
            rejected(file.getParent(), List.of(projects.getFirst(), projects.getFirst().copy()));
            try (var files = Files.list(file.getParent())) { require(before == files.count(), "Invalid export left partial files"); }
            String fingerprint = projects.getFirst().fingerprint();
            BiomeDatapackExporter.export(file.getParent(), projects);
            require(projects.getFirst().fingerprint().equals(fingerprint), "Export mutated the original project");
            Files.writeString(client.gameDirectory.toPath().resolve("beta-export-path.txt"), file.toAbsolutePath().toString());
        } catch (Exception error) { throw new IllegalStateException(error); }
    }

    private static void rejected(Path path, List<BiomeProject> values) throws Exception {
        try { BiomeDatapackExporter.export(path, values); }
        catch (java.io.IOException expected) { return; }
        throw new AssertionError("Unsafe or duplicate export accepted");
    }
    private static Object read(Object object, String field) {
        try { var f = object.getClass().getDeclaredField(field); f.setAccessible(true); return f.get(object); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    private static void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
    private DatapackExportChecks() {}
}
