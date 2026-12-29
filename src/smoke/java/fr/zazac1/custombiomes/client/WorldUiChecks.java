package fr.zazac1.custombiomes.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

/** Real UI actions against metadata-only fixtures in the isolated smoke profile. */
public final class WorldUiChecks {
    private static final List<Path> fixtures = new ArrayList<>();
    private static final Map<Path, String> hashes = new LinkedHashMap<>();
    private static HomeScreen home;
    private static WorldTargetSelectScreen picker;

    public static void prepare(Minecraft client) throws Exception {
        if (!client.gameDirectory.getName().startsWith("run-smoke-")) {
            throw new IllegalStateException("World UI fixtures require an isolated run-smoke-* profile");
        }
        Path saves = client.getLevelSource().getBaseDir();
        for (int i = 0; i < 14; i++) {
            Path folder = saves.resolve("cb-ui-" + String.format("%02d", i));
            Path marker = folder.resolve("custombiomes-ui-fixture.txt");
            if (Files.exists(folder) && !Files.isRegularFile(marker)) throw new IOException("Refusing to overwrite " + folder);
            Files.createDirectories(folder);
            Files.writeString(marker, "Custom Biomes metadata-only UI fixture; not a playable world.\n");
            String name = i < 2 ? "Forêt des Brumes" : i == 2 ? "Archipel" : i == 3
                    ? "Montagnes — un nom de monde très long pour vérifier la liste" : "Monde de test " + i;
            CompoundTag data = new CompoundTag();
            data.putString("LevelName", name);
            data.putLong("LastPlayed", 1796230800000L - i * 3600000L);
            data.putInt("GameType", i % 4);
            data.putBoolean("allowCommands", i % 2 == 0);
            CompoundTag version = new CompoundTag();
            version.putString("Name", "26.3");
            data.put("Version", version);
            CompoundTag root = new CompoundTag();
            root.put("Data", data);
            NbtIo.writeCompressed(root, folder.resolve("level.dat"));
            if (i == 12) {
                NbtIo.writeCompressed(root, folder.resolve("level.dat_old"));
                Files.writeString(folder.resolve("level.dat"), "invalid primary; backup must be read");
            }
            if (i == 13) Files.writeString(folder.resolve("level.dat"), "invalid metadata");
            if (i == 0) {
                try (NativeImage icon = new NativeImage(64, 64, true)) {
                    icon.fillRect(0, 0, 64, 64, 0xFF3D782C);
                    icon.fillRect(20, 0, 12, 64, 0xFF9EADCF);
                    icon.writeToFile(folder.resolve("icon.png"));
                }
            }
            if (i == 1) Files.writeString(folder.resolve("icon.png"), "invalid thumbnail");
            fixtures.add(folder);
            try (var files = Files.list(folder)) {
                for (Path file : files.toList()) hashes.put(file, hash(file));
            }
        }
        var catalog = LocalWorldCatalog.scan(saves);
        require(!catalog.failed() && catalog.worlds().size() >= 14, "Fixture catalog scan failed");
        require(!LocalWorldCatalog.scan(saves.resolve("does-not-exist")).failed(), "Missing saves directory must be empty");
        require(catalog.worlds().stream().filter(world -> world.target().name().equals("Forêt des Brumes"))
                .map(world -> world.target().id()).distinct().count() == 2, "Same-name worlds must have different IDs");
        require(catalog.worlds().stream().filter(world -> world.directory().equals(fixtures.get(12)))
                .allMatch(LocalWorldCatalog.World::readable), "level.dat_old recovery failed");
        require(catalog.worlds().stream().filter(world -> world.directory().equals(fixtures.get(13)))
                .noneMatch(LocalWorldCatalog.World::readable), "Invalid metadata must remain a fallback row");
        home = new HomeScreen(client.gui.screen());
        home.selectTarget(EditorTarget.GLOBAL);
    }

    public static Screen worlds(Minecraft client, Screen title) {
        home = new HomeScreen(title);
        client.gui.setScreen(home);
        press(home, 0);
        picker = (WorldTargetSelectScreen) client.gui.screen();
        return picker;
    }

    public static boolean ready(Screen screen) {
        return !(screen instanceof WorldTargetSelectScreen) || (boolean) field(screen, "loaded");
    }

    public static void verifyWorldList() {
        require(list().children().size() >= 14, "World rows missing");
        require(list().maxScrollAmount() > 0, "Long world lists must scroll");
        int bottom = list().getY() + list().getHeight();
        require(bottom <= picker.height - 34, "List reaches footer");
        int visible = 0;
        for (Object child : list().children()) {
            var entry = (net.minecraft.client.gui.layouts.LayoutElement) child;
            if (entry.getY() >= bottom) break;
            require(entry.getY() + entry.getHeight() <= bottom, "Clipped row at rest");
            visible++;
        }
        require(visible >= 3, "Too few visible worlds");
        double before = list().scrollAmount();
        picker.mouseScrolled(list().getX() + 10, list().getY() + 20, 0, -4);
        require(list().scrollAmount() > before, "Wheel did not scroll the list");
        list().setScrollAmount(0);
        var search = search();
        require(!picker.mouseScrolled(search.getX() + 4, search.getY() + 4, 0, -4),
                "Scrolling the search field must not scroll the world list");
    }

    public static Screen filter(Minecraft client, Screen title) { return worlds(client, title); }

    public static void verifyFilter() {
        search().setValue("BRUMES");
        require(list().children().size() == 2, "Case-insensitive name filtering failed");
        search().setValue("cb-ui-00");
        require(list().children().size() == 1, "Folder filtering failed");
        search().setValue("BRUMES");
    }

    public static Screen selectWorld(Minecraft client) {
        var entry = (net.minecraft.client.gui.layouts.LayoutElement) list().children().getFirst();
        for (int button : new int[]{InputConstants.MOUSE_BUTTON_MIDDLE, InputConstants.MOUSE_BUTTON_RIGHT}) {
            picker.mouseClicked(new MouseButtonEvent(entry.getX() + 10, entry.getY() + 10,
                    new MouseButtonInfo(button, 0)), false);
            require(client.gui.screen() == picker, "Secondary click changed the target");
        }
        picker.mouseClicked(new MouseButtonEvent(entry.getX() + 10, entry.getY() + 10,
                new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
        require(client.gui.screen() == home, "Selecting a row must return to the same home");
        require(home.target().equals(EditorTarget.world(fixtures.getFirst(), "Forêt des Brumes")), "Wrong world selected");
        require(home.subtitle().getString().contains("cb-ui-00") && new HomeScreen(null).subtitle().getString().contains("cb-ui-00"), "Ambiguous target subtitle");
        require(new HomeScreen(null).target().equals(home.target()), "World preference did not survive reopening");
        try {
            var json = com.google.gson.JsonParser.parseString(Files.readString(client.gameDirectory.toPath()
                    .resolve("config/custombiomes-editor.json"))).getAsJsonObject();
            require(json.get("selected_world_id").getAsString().equals(home.target().id()), "Selected target not written to disk");
        } catch (IOException error) { throw new IllegalStateException(error); }
        return home;
    }

    public static Screen library(Minecraft client) {
        press(home, 1);
        require(client.gui.screen() instanceof BiomeLibraryScreen, "Library navigation failed");
        return client.gui.screen();
    }

    public static void verifyNoResults() {
        search().setValue("no-world-can-match-this-query");
        require(list().children().isEmpty(), "No-results search must have no rows");
    }

    public static Screen selectGlobal(Minecraft client) {
        press(picker, 0);
        require(home.target().isGlobal(), "Global library action failed");
        return home;
    }

    public static Screen settings(Minecraft client) {
        client.gui.setScreen(home);
        press(home, 9);
        require(client.gui.screen() instanceof EditorSettingsScreen, "Settings navigation failed");
        boolean original = EditorPreferences.get().automatic_gui_scale;
        press(client.gui.screen(), 0);
        require(EditorPreferences.get().automatic_gui_scale != original, "GUI-scale toggle failed");
        press(client.gui.screen(), 1);
        require(EditorPreferences.get().automatic_gui_scale, "Reset failed");
        return client.gui.screen();
    }

    public static Screen scale(Minecraft client, Screen title) {
        client.options.guiScale().set(4);
        client.resizeGui();
        return new HomeScreen(title);
    }

    public static void verifyScale(Minecraft client, int expected) {
        require(client.options.guiScale().get() == expected, "GUI scale should be " + expected);
    }

    public static void verifyKeyboardSelection(Minecraft client) {
        search().setValue("cb-ui-01");
        require(list().children().size() == 1, "Keyboard scenario must have one matching world");
        var entry = (net.minecraft.client.gui.components.events.GuiEventListener) list().children().getFirst();
        list().setFocused(entry);
        picker.setFocused(list());
        require(picker.keyPressed(new KeyEvent(InputConstants.KEY_RETURN, 0, 0)), "Enter must be handled");
        require(client.gui.screen() == home && home.target().equals(EditorTarget.world(fixtures.get(1), "Forêt des Brumes")),
                "Enter selected the wrong same-name world");
    }

    public static Screen compact(Minecraft client, Screen title) {
        EditorPreferences.get().automatic_gui_scale = false;
        client.options.guiScale().set(3);
        client.resizeGui();
        client.getWindow().setWindowed(960, 720);
        return new HomeScreen(title);
    }

    public static Screen resize(Minecraft client, Screen title, int w, int h, int scale) {
        EditorPreferences.get().automatic_gui_scale = scale == 0;
        if (scale > 0) {
            client.options.guiScale().set(scale);
            client.resizeGui();
        }
        client.getWindow().setWindowed(w, h);
        return new HomeScreen(title);
    }

    public static void verifyHome(Minecraft client, int width, int height, int scale) {
        Screen screen = client.gui.screen();
        verifyScale(client, scale);
        require(screen.width == width && screen.height == height,
                "Unexpected size " + screen.width + "x" + screen.height);
        var buttons = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
        require(buttons.size() == 10, "Home actions missing");
        for (int i = 0; i < buttons.size(); i++) {
            var a = buttons.get(i);
            if (i < 6) {
                int gap = height < 274 ? 3 : 8;
                int top = height / 2 - (168 + 5 * gap) / 2 - (height < 274 ? 6 : 0);
                require(a.getWidth() == 260 && a.getHeight() == 28 && a.getX() == width / 2 - 130
                        && a.getY() == top + i * (28 + gap), "Unexpected Recipes geometry for row " + i);
            }
            for (int j = 0; j < i; j++) {
                var b = buttons.get(j);
                require(a.getX() >= b.getRight() || b.getX() >= a.getRight()
                        || a.getY() >= b.getBottom() || b.getY() >= a.getBottom(), "Overlapping home controls");
            }
        }
    }

    public static Screen help(Minecraft client) {
        home = (HomeScreen) client.gui.screen();
        press(home, 8);
        require(client.gui.screen() instanceof BiomeHelpScreen, "Missing help");
        return client.gui.screen();
    }

    public static Screen helpLast(Minecraft client) {
        var help = client.gui.screen();
        press(help, 0);
        for (int i = 0; i < 3; i++) press(help, 1);
        press(help, 3);
        require(client.gui.screen() instanceof net.minecraft.client.gui.screens.ConfirmLinkScreen, "Unconfirmed link");
        require(client.gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0)), "Escape ignored");
        require(client.gui.screen() == help, "Confirmation lost help");
        return help;
    }

    public static Screen closeHelp(Minecraft client) {
        client.gui.screen().onClose();
        require(client.gui.screen() instanceof BiomeHelpScreen, "Article lost help");
        client.gui.screen().onClose();
        require(client.gui.screen() == home, "Help lost parent");
        return home;
    }

    public static boolean hasPlayableFixture(Minecraft client) {
        return Files.isRegularFile(client.getLevelSource().getBaseDir().resolve("cb-ui-playable/level.dat"));
    }

    public static void beginPauseCheck(Minecraft client, Screen title) {
        client.options.renderDistance().set(2);
        client.options.simulationDistance().set(5);
        client.createWorldOpenFlows().openWorld("cb-ui-playable", () -> client.gui.setScreen(title));
    }

    public static HomeScreen verifyPauseHome(Minecraft client) {
        Screen pause = new net.minecraft.client.gui.screens.PauseScreen(true);
        client.gui.setScreen(pause);
        verifyCustomMenuColumn(pause, false);
        Button open = pause.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button -> button.getX() == pause.width - 28 && button.getY() == EditorMenuButton.y(pause.height, false))
                .findFirst().orElseThrow(() -> new AssertionError("Pause-menu entry missing"));
        open.onPress(new InputWithModifiers() {
            @Override public int input() { return 0; }
            @Override public int modifiers() { return 0; }
        });
        HomeScreen current = (HomeScreen) client.gui.screen();
        require(current.targetLocked(), "Pause target must be locked");
        require(current.target().id().equals(EditorTarget.world(client.getLevelSource().getBaseDir().resolve("cb-ui-playable"), "").id()),
                "Pause must use the save folder ID, not its display name");
        require(!current.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList().getFirst().active,
                "Pause-menu target selector must be disabled");
        current.onClose();
        require(client.gui.screen() == pause, "Home must return to the same pause menu");
        return current;
    }

    public static void verifyCustomMenuColumn(Screen screen, boolean title) {
        var loader = net.fabricmc.loader.api.FabricLoader.getInstance();
        int rank = 0;
        for (String id : List.of("customrecipe", "customloottables", "custombiomes", "customdimensions")) {
            if (!loader.isModLoaded(id)) continue;
            int y = screen.height - (title ? 40 : 28) - rank * 24;
            long count = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(button -> button.getX() == screen.width - 28 && button.getY() == y
                            && button.getWidth() == 20 && button.getHeight() == 20).count();
            require(count == (title && loader.isModLoaded("modmenu") ? 0 : 1), "Wrong native Custom menu slot: " + id);
            rank++;
        }
    }

    public static void finish(Minecraft client, Screen title) throws Exception {
        worlds(client, title);
        EditorTarget before = home.target();
        picker.onClose();
        require(client.gui.screen() == home && home.target().equals(before), "Cancel changed the target or lost the parent");
        for (var entry : hashes.entrySet()) {
            require(entry.getValue().equals(hash(entry.getKey())), "World picker modified " + entry.getKey());
        }
        for (Path folder : fixtures) require(!Files.exists(folder.resolve("session.lock")), "Picker must not lock worlds");
    }

    private static AbstractSelectionList<?> list() {
        return picker.children().stream().filter(AbstractSelectionList.class::isInstance)
                .map(AbstractSelectionList.class::cast).findFirst().orElseThrow();
    }

    private static EditBox search() {
        return picker.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
    }

    private static void press(Screen screen, int index) {
        var button = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList().get(index);
        require(button.active, "Cannot press disabled button " + index);
        button.onPress(new InputWithModifiers() {
            @Override public int input() { return 0; }
            @Override public int modifiers() { return 0; }
        });
    }

    private static Object field(Object target, String name) {
        try {
            var field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }

    private static String hash(Path file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    }

    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private WorldUiChecks() {}
}
