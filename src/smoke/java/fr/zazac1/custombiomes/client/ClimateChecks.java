package fr.zazac1.custombiomes.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.zazac1.custombiomes.TerrainPack;
import fr.zazac1.custombiomes.WorldgenDiscovery;
import fr.zazac1.custombiomes.smoke.TerrainLab;
import java.nio.file.Files;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;

public final class ClimateChecks {
    private static final String[] NAMES = {"Alpine", "Frost", "Echo"};
    private static final long[] SEEDS = {58321, -90731, -90731};
    private static final JsonArray reports = new JsonArray();
    private static Screen preview;
    private static CompletableFuture<JsonObject> observed;
    private static volatile boolean captured;
    private static boolean backedUp;
    private static int frames;
    private static void require(boolean valid, String why) { if (!valid) throw new AssertionError(why); }
    private static Button button(Screen screen, int i) {
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList().get(i);
    }
    private static void click(Button b) {
        require(b.active, "Inactive " + b.getMessage().getString());
        b.onPress(new KeyEvent(257, 0, 0));
    }
    private static void field(int index, String value) {
        preview.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).toList().get(index).setValue(value);
    }
    public static Screen open(Minecraft client, Screen title, int run) {
        require(client.gameDirectory.getName().matches("run-smoke-core-climate-[a-z_]+-[0-9a-f]{8}"), "Isolated profiles only");
        var home = new HomeScreen(title);
        client.gui.setScreen(home);
        click(button(home, 1));
        require(client.gui.screen() instanceof BiomeLibraryScreen, "Library missing");
        click(client.gui.screen().children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getMessage().equals(Component.translatable("custombiomes.preview.action"))).findFirst().orElseThrow());
        preview = client.gui.screen();
        require(preview instanceof PreviewScreen, "Preview missing");
        field(0, NAMES[run]);
        if (run == 2) {
            require(!button(preview, 1).active, "Wrong seed accepted for copy");
            field(1, Long.toString(SEEDS[run]));
            click(button(preview, 0));
            require(!button(preview, 1).active, "Wrong threshold accepted for copy");
            for (int i = 0; i < 4; i++) click(button(preview, 0));
            click(button(preview, 1));
        } else field(1, Long.toString(SEEDS[run]));
        if (run > 0) click(button(preview, 3));
        return preview;
    }
    public static Screen invalid(Minecraft client) {
        EditorPreferences.get().automatic_gui_scale = false;
        client.getWindow().setWindowed(960, 720);
        client.options.guiScale().set(3);
        client.resizeGui();
        for (String value : java.util.List.of("", "12.5", "-", "9223372036854775808")) {
            field(1, value);
            require(!button(preview, 3).active, "Invalid seed accepted");
        }
        return preview;
    }
    public static Screen penalty() {
        require(preview.width == 320 && preview.height == 240, "Compact layout");
        field(1, Long.toString(SEEDS[0]));
        for (int i = 0; i < 4; i++) click(button(preview, 0));
        require(!button(preview, 3).active, "Unreachable project accepted");
        return preview;
    }
    public static Screen compact() {
        click(button(preview, 0));
        click(button(preview, 3));
        return preview;
    }
    public static Screen help(Minecraft client) {
        preview.onClose();
        require(client.gui.screen() == preview, "Back skipped form");
        client.gui.setScreen(new BiomeHelpScreen(preview));
        click(button(client.gui.screen(), 4));
        return client.gui.screen();
    }
    public static Screen confirm(Minecraft client) {
        client.gui.screen().onClose();
        client.gui.screen().onClose();
        client.getWindow().setWindowed(1920, 1080);
        click(button(preview, 3));
        return preview;
    }
    public static void start(Minecraft client) {
        require(preview.width == 640 && preview.height == 360, "Reference size");
        require(!button(preview, 0).active, "Missing confirmation");
        require(!Files.exists(client.getLevelSource().getLevelPath("CB-" + NAMES[reports.size()])), "Early write");
        click(button(preview, 3));
        frames = 0;
        captured = false;
        observed = null;
    }
    public static boolean play(Minecraft client, Screen title, int run) throws Exception {
        var screen = client.gui.screen();
        if (run == 2 && !backedUp && screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen
                && screen.getTitle().getString().equals(Component.translatable("selectWorld.backupQuestion.experimental").getString())) {
            var root = client.gameDirectory.toPath().toRealPath();
            require(root.getFileName().toString().matches("run-smoke-core-climate-[a-z_]+-[0-9a-f]{8}")
                    && Files.isRegularFile(root.resolve("saves/CB-Echo/custombiomes-preview.id"))
                    && Files.isRegularFile(root.resolve("saves/CB-Echo/datapacks/" + TerrainPack.FILE)), "Unknown copy");
            var backup = button(screen, 0);
            require(backup.getMessage().getString().equals(Component.translatable("selectWorld.backupJoinConfirmButton").getString()), "Backup");
            backedUp = true;
            click(backup);
            return false;
        }
        if (screen == preview && button(preview, 2).active) throw new AssertionError("Launch failed");
        if (client.player == null || client.level == null || screen != null || client.gui.overlay() != null) return false;
        var server = client.getSingleplayerServer();
        if (observed == null) {
            require(server.getWorldData().getLevelName().equals("CB-" + NAMES[run]), "Wrong world");
            observed = server.submit(() -> measure(server.overworld(), run));
        }
        if (!observed.isDone()) return false;
        var report = observed.join();
        if (++frames < 40) return false;
        if (frames == 40) {
            String shot = "climate-" + (9 + 2 * run) + "-" + NAMES[run] + ".png";
            Screenshot.grab(client.gameDirectory, shot, client.gameRenderer.mainRenderTarget(), 1, msg ->
                    captured = Files.isRegularFile(client.gameDirectory.toPath().resolve("screenshots").resolve(shot)));
            return false;
        }
        if (!captured) return false;
        client.disconnect(title, false);
        require(client.getSingleplayerServer() == null, "Still running");
        reports.add(report);
        Files.writeString(client.gameDirectory.toPath().resolve("climate.json"), new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(reports));
        if (run == 1) require(!report.get("samples").equals(reports.get(0).getAsJsonObject().get("samples")), "No seed effect");
        if (run == 2) require(backedUp && reports.get(1).equals(report), "Changed after reopen");
        return true;
    }

    private static JsonObject measure(ServerLevel level, int run) {
        var record = new JsonObject();
        require(level.getSeed() == SEEDS[run], "Wrong seed");
        record.addProperty("seed", level.getSeed());
        var dim = WorldgenDiscovery.loaded().dimensions().get("minecraft:overworld");
        require(dim.source().equals("minecraft:multi_noise")
                && dim.biomes().equals(java.util.Set.of(TerrainLab.BIOME, "minecraft:plains")), "Wrong biome source");
        var json = JsonParser.parseString(dim.sourceJson()).getAsJsonObject();
        record.add("source", json);
        var entries = json.getAsJsonArray("biomes");
        require(entries.size() == 2, "Wrong count");
        var params = entries.get(0).getAsJsonObject().getAsJsonObject("parameters");
        require(params.get("offset").getAsFloat() == 0.125f && params.getAsJsonArray("temperature").get(1).getAsFloat() == 0.2f
                && params.getAsJsonArray("depth").get(0).getAsFloat() == -0.08f
                && entries.get(1).getAsJsonObject().getAsJsonObject("parameters").get("offset").getAsFloat() == 0.25f, "Wrong parameters " + json);
        var provider = level.getChunkSource();
        var resolver = provider.getGenerator().getBiomeSource().createUncachedResolver(provider.randomState());
        var samples = new JsonObject();
        var project = Identifier.parse(TerrainLab.BIOME);
        record.add("samples", samples);
        for (int y : new int[]{-32, 64, 160}) {
            int count = 0;
            for (int x = -8; x < 8; x++) for (int z = -8; z < 8; z++)
                if (resolver.getNoiseBiome(x * 64, y / 4, z * 64).is(project)) count++;
            samples.addProperty(Integer.toString(y), count);
        }
        require(samples.get("64").getAsInt() > 0 && samples.get("64").getAsInt() < 256
                && !samples.get("64").equals(samples.get("160")), "No vertical effect " + samples);
        var chunks = new JsonArray();
        record.add("chunks", chunks);
        // Keep two controls near the origin. Also materialize two distinct, positive Y=64 sites.
        var sites = new java.util.ArrayList<int[]>();
        sites.add(new int[]{0, 0});
        sites.add(new int[]{1, 1});
        for (int r = 1; r <= 8 && sites.size() < 4; r++)
            for (int x = -r; x <= r && sites.size() < 4; x++) for (int z = -r; z <= r && sites.size() < 4; z++)
                if (Math.max(Math.abs(x), Math.abs(z)) == r && resolver.getNoiseBiome(x * 64, 16, z * 64).is(project))
                    sites.add(new int[]{x * 16, z * 16});
        require(sites.size() == 4, "Expected two positive sites");
        int mixed = 0;
        for (var site : sites) {
            int cx = site[0], cz = site[1];
            var chunk = level.getChunk(cx, cz);
            var bits = new java.util.BitSet();
            int i = 0;
            for (int x = cx * 4; x < cx * 4 + 4; x++) for (int z = cz * 4; z < cz * 4 + 4; z++)
                for (int y = -16; y < 80; y++, i++) {
                    var biome = chunk.getNoiseBiome(x, y, z);
                    require(biome.value() == resolver.getNoiseBiome(x, y, z).value(), "Chunk mismatch " + x + " " + y + " " + z);
                    if (biome.is(project)) bits.set(i);
                }
            var item = new JsonObject();
            item.addProperty("x", cx);
            item.addProperty("z", cz);
            if (bits.cardinality() > 0 && bits.cardinality() < i) mixed++;
            int markers = 0;
            var pos = new net.minecraft.core.BlockPos.MutableBlockPos();
            for (int x = cx * 16; x < cx * 16 + 16; x++) for (int z = cz * 16; z < cz * 16 + 16; z++)
                for (int y = -64; y < 320; y++) {
                    var block = chunk.getBlockState(pos.set(x, y, z)).getBlock();
                    if (block == net.minecraft.world.level.block.Blocks.CONCRETE.red()
                            || block == net.minecraft.world.level.block.Blocks.CONCRETE.orange()) markers++;
                }
            item.addProperty("surface_markers", markers);
            item.addProperty("cells", i);
            item.addProperty("project", bits.cardinality());
            item.addProperty("mask", java.util.HexFormat.of().formatHex(bits.toByteArray()));
            chunks.add(item);
        }
        require(mixed >= 2, "Custom biome absent from targeted chunks");
        System.out.println("CLIMATE WORLD " + level.getSeed() + " " + samples + " chunks " + chunks);
        return record;
    }
}
