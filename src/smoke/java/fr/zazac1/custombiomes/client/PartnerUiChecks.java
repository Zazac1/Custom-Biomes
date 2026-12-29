package fr.zazac1.custombiomes.client;

import fr.zazac1.custombiomes.client.integration.CustomBiomesClientApiV1;
import fr.zazac1.custombiomes.client.integration.PartnerLink;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** Native optional-companion checks, with production APIs and real world context; no stub companion. */
public final class PartnerUiChecks {
    private static HomeScreen home;
    private static Screen title;
    private static byte[] preferences;
    private static byte[] dimensionsPreferences;
    private static int originalScale;

    public static Screen home(Minecraft client, Screen parent) throws Exception {
        title = parent;
        require(client.gameDirectory.getName().startsWith("run-smoke-"), "An isolated profile is required");
        originalScale = 4; client.options.guiScale().set(originalScale); client.resizeGui();
        home = HomeScreen.fromPartner(parent, EditorTarget.GLOBAL, false);
        preferences = bytes(client, "custombiomes-editor.json");
        dimensionsPreferences = bytes(client, "customdimensions-editor.json");
        boolean installed = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("customdimensions");
        require(!installed || PartnerLink.available(), "Installed production companion API is unavailable");
        require(PartnerScreen.modrinthUrl().isEmpty(), "No unverified Modrinth URL may be configured");
        expectInvalid(Map.of("version", "2", "target_kind", "global", "save_path", "", "display_name", "", "target_locked", "false"));
        expectInvalid(Map.of("version", "1", "target_kind", "global", "save_path", "", "display_name", "", "target_locked", "true"));
        expectInvalid(Map.of("version", "1", "target_kind", "world", "save_path", "../outside", "display_name", "World", "target_locked", "false"));
        var target = EditorTarget.world(client.getLevelSource().getBaseDir().resolve("cb-ui-00"), "Forêt des Brumes");
        var legacy = new EditorTarget(target.id(), target.name()).forLink(false);
        require(legacy.id().equals(target.id()) && !legacy.savePath().isBlank(), "Legacy preference hash lost its world identity");
        return home;
    }

    public static Screen globalRoundtrip(Minecraft client) {
        home = (HomeScreen) client.gui.screen();
        require(home.target().isGlobal(), "Expected global library");
        pressLink(home);
        verifyDestination(client.gui.screen(), home);
        roundtrip(client);
        return home;
    }

    public static Screen open(Minecraft client) {
        client.gui.setScreen(home); pressLink(home);
        Screen next = client.gui.screen();
        verifyDestination(next, home);
        return next;
    }

    public static Screen world(Minecraft client) throws Exception {
        roundtrip(client);
        var target = EditorTarget.world(client.getLevelSource().getBaseDir().resolve("cb-ui-01"), "Forêt des Brumes");
        home = HomeScreen.fromPartner(title, target, false);
        client.gui.setScreen(home); pressLink(home);
        verifyDestination(client.gui.screen(), home);
        roundtrip(client);
        unchanged(client);
        return home;
    }

    public static Screen compact(Minecraft client) {
        client.getWindow().setWindowed(960, 720);
        return new PartnerScreen(home, PartnerLink.installed());
    }

    public static Screen leave(Minecraft client) {
        client.getWindow().setWindowed(1920, 1080);
        return title;
    }
    public static void verifyRestored(Minecraft client) {
        require(client.options.guiScale().get() == originalScale, "Cross-mod journey did not restore the original GUI scale");
    }

    public static Screen loaded(Minecraft client, HomeScreen current) throws Exception {
        preferences = bytes(client, "custombiomes-editor.json");
        dimensionsPreferences = bytes(client, "customdimensions-editor.json");
        home = current;
        require(current.targetLocked(), "The current world must be locked");
        pressLink(home); verifyDestination(client.gui.screen(), home);
        return client.gui.screen();
    }
    public static Screen loadedReturn(Minecraft client) throws Exception {
        roundtrip(client);
        require(home.targetLocked(), "Roundtrip unlocked the current world");
        require(!buttons(home).getFirst().active, "Target selection became enabled for the current world");
        unchanged(client);
        return home;
    }

    private static void roundtrip(Minecraft client) {
        Screen destination = client.gui.screen();
        if (PartnerLink.installed()) {
            // Press the actual reciprocal home action, then return through both real screens.
            buttons(destination).get(4).onPress(input());
            require(client.gui.screen() instanceof HomeScreen, "Dimensions link did not open Biomes");
            HomeScreen incoming = (HomeScreen) client.gui.screen();
            require(incoming.target().id().equals(home.target().id()) && incoming.targetLocked() == home.targetLocked(), "Reciprocal link lost context");
            incoming.onClose(); require(client.gui.screen() == destination, "Reciprocal Back lost its caller");
        }
        destination.onClose(); require(client.gui.screen() == home, "Partner Back did not return to the exact Biomes caller");
    }
    private static void verifyDestination(Screen screen, HomeScreen source) {
        require(Minecraft.getInstance().options.guiScale().get() == 3, "Companion transition changed GUI scale");
        if (!PartnerLink.installed()) {
            require(screen instanceof PartnerScreen, "Missing partner must open its information screen");
            require(buttons(screen).stream().anyMatch(button -> !button.active && button.getMessage().getString().contains("Modrinth")), "Unpublished Modrinth action must be disabled");
            return;
        }
        require(screen.getClass().getName().equals("fr.zazac1.customdimensions.client.HomeScreen"), "Wrong companion screen");
        try {
            Object target = screen.getClass().getMethod("target").invoke(screen);
            require(target.getClass().getMethod("id").invoke(target).equals(source.target().id()), "Companion changed the target identifier");
            require(screen.getClass().getMethod("targetLocked").invoke(screen).equals(source.targetLocked()), "Companion changed the lock flag");
        } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    private static void unchanged(Minecraft client) throws Exception {
        require(java.util.Arrays.equals(preferences, bytes(client, "custombiomes-editor.json")), "Cross-mod opening wrote Biomes target preferences");
        require(java.util.Arrays.equals(dimensionsPreferences, bytes(client, "customdimensions-editor.json")), "Cross-mod opening wrote Dimensions target preferences");
    }
    private static byte[] bytes(Minecraft client, String name) throws Exception {
        Path path = client.gameDirectory.toPath().resolve("config").resolve(name);
        return Files.exists(path) ? Files.readAllBytes(path) : null;
    }
    private static void expectInvalid(Map<String, String> context) {
        try { CustomBiomesClientApiV1.createHome(title, context); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Invalid integration context accepted: " + context);
    }
    private static java.util.List<Button> buttons(Screen screen) { return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList(); }
    private static void pressLink(HomeScreen screen) {
        buttons(screen).get(2).onPress(input());
    }
    private static InputWithModifiers input() { return new InputWithModifiers() { public int input() { return 0; } public int modifiers() { return 0; } }; }
    private static void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
}
