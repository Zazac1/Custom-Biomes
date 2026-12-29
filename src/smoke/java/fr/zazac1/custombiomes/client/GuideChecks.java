package fr.zazac1.custombiomes.client;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import com.mojang.blaze3d.platform.InputConstants;

public final class GuideChecks {
    private static Path file;
    private static byte[] before;
    private static Screen help;
    private static Screen invite;

    public static void prepare() {
        if (!Boolean.getBoolean("custombiomes.guideValidation")) EditorPreferences.get().guide_dismissed = true;
    }

    public static Screen title(Minecraft client) {
        if (!(client.gui.screen() instanceof GuideInvite)) return null;
        invite = client.gui.screen();
        press(invite, 1);
        require(!EditorPreferences.get().guide_dismissed, "Later dismissed permanently");
        return client.gui.screen();
    }

    public static Screen invitation(Minecraft client) throws Exception {
        require(client.gameDirectory.getName().startsWith("run-smoke-"), "Not isolated");
        file = client.gameDirectory.toPath().resolve("config/custombiomes-projects.json");
        before = Files.exists(file) ? Files.readAllBytes(file) : null;
        EditorPreferences.get().automatic_gui_scale = true;
        client.getWindow().setWindowed(1920, 1080);
        return invite;
    }

    public static Screen start(Minecraft client) {
        press(client.gui.screen(), 0);
        return check(client, "target");
    }

    public static Screen advance(Minecraft client, String key) {
        press(client.gui.screen(), 0);
        return check(client, key);
    }

    public static Screen pause(Minecraft client, Screen title) throws Exception {
        require(client.gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0)), "Escape ignored");
        require(client.gui.screen() == title, "Guide lost parent");
        var prefs = new com.google.gson.Gson().fromJson(Files.readString(file.resolveSibling("custombiomes-editor.json")), EditorPreferences.class);
        require(prefs.guide_progress.stepId().equals("water"), "Wrong checkpoint on disk");
        client.gui.setScreen(new HomeScreen(title));
        press(client.gui.screen(), 8);
        help = client.gui.screen();
        require(help instanceof BiomeHelpScreen, "Lost help");
        return help;
    }

    public static Screen resume(Minecraft client) {
        require(help.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .anyMatch(b -> b.getMessage().getString().contains("5/9")), "Resume progress missing");
        press(help, 5);
        check(client, "water");
        press(client.gui.screen(), 1);
        check(client, "base");
        press(client.gui.screen(), 2);
        EditorPreferences.get().automatic_gui_scale = false;
        client.getWindow().setWindowed(960, 720);
        client.options.guiScale().set(3);
        client.resizeGui();
        return check(client, "water");
    }

    public static Screen complete(Minecraft client) throws Exception {
        press(client.gui.screen(), 0);
        require(EditorPreferences.get().guide_progress.finished(), "Not finished");
        require(Arrays.equals(before, Files.exists(file) ? Files.readAllBytes(file) : null), "Guide modified library");
        return client.gui.screen();
    }

    public static Screen replay(Minecraft client, Screen title) throws Exception {
        press(client.gui.screen(), 2);
        require(client.gui.screen() == help, "Lost help after finish");
        press(help, 5);
        check(client, "target");
        client.gui.screen().onClose();
        client.gui.setScreen(new GuideInvite(title));
        press(client.gui.screen(), 2);
        require(client.gui.screen() == title && EditorPreferences.get().guide_dismissed, "Skip failed");
        require(Arrays.equals(before, Files.exists(file) ? Files.readAllBytes(file) : null), "Replay altered projects");
        EditorPreferences.get().automatic_gui_scale = true;
        return title;
    }

    private static Screen check(Minecraft client, String key) {
        var saved = EditorPreferences.get().guide_progress;
        require(client.gui.screen() instanceof BiomeGuideScreen && !saved.finished() && saved.stepId().equals(key), "Wrong step " + key);
        return client.gui.screen();
    }

    private static void press(Screen screen, int i) {
        List<Button> list = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
        var button = list.get(i);
        require(button.active, "Disabled " + button.getMessage().getString());
        button.onPress(new KeyEvent(257, 0, 0));
    }
    private static void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
}
