package fr.zazac1.custombiomes.client;

import com.google.gson.JsonObject;
import fr.zazac1.custombiomes.BiomeProject;
import fr.zazac1.custombiomes.TerrainPack;
import fr.zazac1.custombiomes.smoke.TerrainChecks;
import fr.zazac1.custombiomes.smoke.TerrainLab;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;

public final class PreviewChecks {
    private static Screen preview;
    private static CompletableFuture<JsonObject> observed;
    private static JsonObject before;
    private static volatile boolean captured;
    private static boolean backedUp;
    private static int frames;
    private static String lastScreen;
    private static byte[] original;
    private static void require(boolean valid, String why) { if (!valid) throw new AssertionError(why); }
    private static Button button(Screen screen, int i) {
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList().get(i);
    }
    private static void click(Button b) {
        require(b.active, "Inactive " + b.getMessage().getString());
        b.onPress(new KeyEvent(257, 0, 0));
    }
    private static void name(String text) {
        preview.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow().setValue(text);
    }
    public static Screen library(Minecraft client, Screen title, boolean copy) throws Exception {
        require(client.gameDirectory.toPath().toRealPath().getFileName().toString().matches("run-smoke-core-preview-[a-z_]+-[0-9a-f]{8}"), "Fixture profile required");
        var home = new HomeScreen(title);
        var p = copy ? home.library().projects().getFirst() : new BiomeProject();
        if (!copy) {
            new WorldgenCatalog(EditorTarget.GLOBAL).applyBase(p, "minecraft:plains");
            p.id = TerrainLab.BIOME;
            p.name = "Jardin de corail";
            p.inheritFeatures = false;
            p.customSurface = true;
            p.soilDepth = "4";
            p.underBlock = "minecraft:purple_concrete";
            p.placement = "checkerboard";
            p.topBlock = "minecraft:water";
            client.gui.setScreen(new PreviewScreen(home, p));
            preview = client.gui.screen();
            name("invalid");
            require(!button(client.gui.screen(), 3).active, "Fluid accepted");
        }
        p.topBlock = copy ? "minecraft:lime_concrete" : "minecraft:red_concrete";
        p.underwaterBlock = copy ? "minecraft:cyan_concrete" : "minecraft:orange_concrete";
        home.library().stage(p);
        require(home.library().save(), "Library save");
        client.gui.setScreen(new HomeScreen(title));
        click(button(client.gui.screen(), 1));
        require(client.gui.screen() instanceof BiomeLibraryScreen, "Library not open");
        return client.gui.screen();
    }
    public static Screen form(Minecraft client) {
        click(client.gui.screen().children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getMessage().equals(Component.translatable("custombiomes.preview.action"))).findFirst().orElseThrow());
        preview = client.gui.screen();
        require(preview instanceof PreviewScreen, "Preview not open");
        name("../bad");
        require(!button(preview, 3).active, "Traversal accepted");
        click(button(preview, 0));
        for (int i = 0; i < 12; i++) click(button(preview, 0));
        name("Coral");
        return preview;
    }
    public static Screen invalid(Minecraft client) {
        EditorPreferences.get().automatic_gui_scale = false;
        client.getWindow().setWindowed(960, 720);
        client.options.guiScale().set(3);
        client.resizeGui();
        name("A/B");
        return preview;
    }
    public static Screen check(Minecraft client, boolean copy) {
        if (copy) {
            form(client);
            click(button(preview, 3));
            require(button(preview, 3).getMessage().equals(Component.translatable("custombiomes.preview.check")), "Existing path accepted");
            click(button(preview, 1));
        }
        name(copy ? "Lagoon" : "Coral");
        click(button(preview, 3));
        require(!button(preview, 0).active && !Files.exists(client.getLevelSource().getLevelPath(copy ? "CB-Lagoon" : "CB-Coral")), "Write before consent");
        return preview;
    }
    public static Screen compactLibrary(Minecraft client) {
        preview.onClose();
        require(client.gui.screen() == preview, "Back skipped form");
        preview.onClose();
        require(client.gui.screen() instanceof BiomeLibraryScreen, "Lost library");
        return client.gui.screen();
    }

    public static Screen help(Minecraft client) {
        form(client);
        require(preview.width == 320 && preview.height == 240, "Compact layout");
        client.gui.setScreen(new BiomeHelpScreen(preview));
        click(button(client.gui.screen(), 4));
        return client.gui.screen();
    }
    public static Screen confirm(Minecraft client) {
        client.gui.screen().onClose();
        client.gui.screen().onClose();
        require(client.gui.screen() == preview, "Help lost parent");
        client.getWindow().setWindowed(1920, 1080);
        click(button(preview, 3));
        return preview;
    }
    public static void start(Minecraft client) {
        require(preview.width == 640 && preview.height == 360, "Reference size");
        click(button(preview, 3));
        frames = 0;
        captured = false;
        observed = null;
    }

    public static boolean play(Minecraft client, Screen title, boolean copy) throws Exception {
        var screen = client.gui.screen();
        String kind = screen == null ? "game" : screen.getClass().getName() + " " + screen.getTitle().getString();
        if (!kind.equals(lastScreen)) {
            System.out.println("PREVIEW " + kind);
            lastScreen = kind;
            if (screen != null) for (var child : screen.children())
                if (child instanceof Button b) System.out.println("PREVIEW BUTTON " + b.getMessage().getString());
        }
        if (copy && !backedUp && screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen
                && screen.getTitle().getString().equals(Component.translatable("selectWorld.backupQuestion.experimental").getString())) {
            Path root = client.gameDirectory.toPath().toRealPath();
            require(root.getFileName().toString().matches("run-smoke-core-preview-[a-z_]+-[0-9a-f]{8}")
                    && Files.isRegularFile(root.resolve("saves/CB-Lagoon/custombiomes-preview.id"))
                    && Files.isRegularFile(root.resolve("saves/CB-Lagoon/datapacks/" + TerrainPack.FILE)), "Unknown copy");
            var backup = button(screen, 0);
            require(backup.getMessage().getString().equals(Component.translatable("selectWorld.backupJoinConfirmButton").getString()),
                    "Not the backup action");
            backedUp = true;
            click(backup);
            return false;
        }
        if (screen == preview && button(preview, 2).active) throw new AssertionError("Launch failed");
        if (client.player == null || client.level == null || screen != null || client.gui.overlay() != null) return false;
        if (copy) require(backedUp, "Did not exercise Minecraft backup confirmation");
        var server = client.getSingleplayerServer();
        if (observed == null) {
            observed = server.submit(() -> {
                try {
                    var level = server.overworld();
                    var generator = (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
                    require(generator.generatorSettings().is(net.minecraft.resources.Identifier.parse(TerrainPack.SETTINGS)), "Missing noise settings");
                    require(server.getPackRepository().getSelectedIds().contains("file/" + TerrainPack.FILE), "Pack not selected");
                    require(server.getWorldData().getLevelName().equals(copy ? "CB-Lagoon" : "CB-Coral"), "Wrong level");
                    if (copy) climateProbe(level);
                    var record = new JsonObject();
                    record.add("original", TerrainChecks.measure(level, 1, 1, 1));
                    record.add("control", TerrainChecks.measure(level, 5, 1, 0));
                    var hash = java.security.MessageDigest.getInstance("SHA-256");
                    var pos = new net.minecraft.core.BlockPos.MutableBlockPos();
                    for (int x = 16; x < 32; x++) for (int z = 16; z < 32; z++) for (int y = -64; y < 320; y++) {
                        int id = net.minecraft.world.level.block.Block.getId(level.getBlockState(pos.set(x, y, z)));
                        hash.update(java.nio.ByteBuffer.allocate(4).putInt(id).array());
                    }
                    record.addProperty("block_states_sha256", java.util.HexFormat.of().formatHex(hash.digest()));
                    if (copy) {
                        require(before.equals(record), "Old chunk changed " + record);
                        record.add("new", TerrainChecks.measure(level, 65, 1, 2));
                        record.add("other", TerrainChecks.measure(level, 69, 1, 0));
                    }
                    return record;
                } catch (Exception failure) { throw new IllegalStateException(failure); }
            });
        }
        if (!observed.isDone()) return false;
        var report = observed.join();
        if (++frames < 55) return false;
        if (frames == 55) {
            String shot = copy ? "preview-09-reopened.png" : "preview-06b-playable.png";
            Screenshot.grab(client.gameDirectory, shot, client.gameRenderer.mainRenderTarget(), 1, msg ->
                    captured = Files.isRegularFile(client.gameDirectory.toPath().resolve("screenshots").resolve(shot)));
            return false;
        }
        if (!captured) return false;
        client.disconnect(title, false);
        require(client.getSingleplayerServer() == null, "Still running");
        var saves = client.getLevelSource();
        Path pack = saves.getLevelPath("CB-Coral").resolve("datapacks").resolve(TerrainPack.FILE);
        Files.writeString(client.gameDirectory.toPath().resolve(copy ? "copy.json" : "first.json"), report.toString());
        if (!copy) {
            original = Files.readAllBytes(pack);
            before = report;
        } else {
            require(java.util.Arrays.equals(original, Files.readAllBytes(pack)), "Source pack modified");
            try (var backups = Files.list(saves.getBackupPath())) {
                require(backups.anyMatch(path -> path.getFileName().toString().endsWith("CB-Coral.zip")), "No backup");
            }
        }
        return true;
    }

    /** Read-only counterfactual. No replacement of the actual checkerboard generator. */
    private static void climateProbe(net.minecraft.server.level.ServerLevel level) {
        var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, level.registryAccess());
        var cool = new fr.zazac1.custombiomes.BiomeDistribution();
        var warm = new fr.zazac1.custombiomes.BiomeDistribution();
        cool.maximum.set(0, "-0.01");
        warm.minimum.set(0, "0.01");
        int previously = 257;
        for (String offset : java.util.List.of("0", "0.6")) {
            cool.offset = offset;
            var entries = new com.google.gson.JsonArray();
            entries.add(cool.climateEntry(TerrainLab.BIOME));
            entries.add(warm.climateEntry("minecraft:plains"));
            var data = new JsonObject();
            data.addProperty("type", "minecraft:multi_noise");
            data.add("biomes", entries);
            var source = net.minecraft.world.level.biome.BiomeSource.CODEC.parse(ops, data).getOrThrow();
            require(source.possibleBiomes().size() == 2, "Two climate entries required");
            var resolver = source.createUncachedResolver(level.getChunkSource().randomState());
            int count = 0;
            for (int x = -8; x < 8; x++) for (int z = -8; z < 8; z++) {
                var cell = resolver.getNoiseBiome(x * 64, 16, z * 64);
                if (cell.is(net.minecraft.resources.Identifier.parse(TerrainLab.BIOME))) count++;
                else require(cell.is(net.minecraft.resources.Identifier.parse("minecraft:plains")), "Unexpected climate choice");
            }
            require(count <= previously, "Increased penalty improved selection");
            previously = count;
            System.out.println("CLIMATE PROBE 256 samples y=64 stride=256 blocks offset=" + offset + " selected=" + count);
        }
    }
}
