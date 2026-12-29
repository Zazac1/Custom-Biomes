package fr.zazac1.custombiomes.client;

import fr.zazac1.custombiomes.BiomeDatapackExporter;
import fr.zazac1.custombiomes.BiomeProject;
import fr.zazac1.custombiomes.CustomBiomesMod;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/** Explicit export with visible beta limitations; no automatic world writes. */
final class DatapackExportScreen extends Screen {
    private final Screen parent;
    private final List<BiomeProject> projects;
    private final boolean failedRead;
    private boolean busy;
    private Path exported;
    private String status = "";

    static DatapackExportScreen library(HomeScreen home) {
        try { return new DatapackExportScreen(home, BiomeProjectStore.list(home.target()), false); }
        catch (java.io.IOException error) {
            CustomBiomesMod.LOGGER.error("Cannot read biome projects for export", error);
            return new DatapackExportScreen(home, List.of(), true);
        }
    }

    DatapackExportScreen(Screen parent, List<BiomeProject> projects, boolean failedRead) {
        super(Component.translatable("custombiomes.export.title"));
        this.parent = parent;
        this.projects = projects.stream().map(BiomeProject::copy).toList();
        this.failedRead = failedRead;
    }

    @Override protected void init() {
        int w = Math.min(484, width - 18), x = (width - w) / 2, third = (w - 8) / 3;
        addRenderableOnly((graphics, mouseX, mouseY, delta) -> {
            graphics.fill(0, 0, width, height, 0x990B1017);
            graphics.centeredText(font, title, width / 2, 10, 0xFFFFDD88);
            ScreenStyle.panel(graphics, x, 30, w, height - 70);
        });
        EditorFormList form = addRenderableWidget(new EditorFormList(minecraft, x + 2, 32, w - 4, height - 74));
        if (busy) form.note(Component.translatable("custombiomes.export.busy"));
        if (!status.isEmpty()) form.note(Component.translatable(status).withColor(exported == null ? 0xFFAA77 : 0x88EE99));
        if (exported != null) {
            form.action(null, Component.translatable("custombiomes.export.copy_path"), () -> {
                minecraft.keyboardHandler.setClipboard(exported.toString());
                status = "custombiomes.transfer.copied";
                rebuildWidgets();
            }, null);
            form.note(Component.literal(exported.getFileName().toString()));
        }
        if (failedRead) form.note(Component.translatable("custombiomes.editor.error.library"));
        else if (projects.isEmpty()) form.note(Component.translatable("custombiomes.editor.library_empty"));
        else {
            form.note(Component.translatable("custombiomes.export.summary", projects.size()));
            form.note(Component.translatable("custombiomes.transfer.json_note").withColor(0x91C9F0));
            form.note(Component.translatable("custombiomes.transfer.zip_note").withColor(0xFFDD88));
            form.note(Component.translatable("custombiomes.export.limits"));
            form.note(Component.translatable("custombiomes.export.install"));
            if (projects.stream().anyMatch(p -> p.overridesExisting))
                form.note(Component.translatable("custombiomes.export.risks"));
            for (BiomeProject p : projects) form.note(Component.literal(p.name + " · " + p.id));
        }
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.button.back"), button -> onClose())
                .bounds(x, height - 28, third, 20).build());
        for (int i = 1; i <= 2; i++) {
            boolean json = i == 1;
            Button export = addRenderableWidget(Button.builder(Component.translatable(json
                            ? "custombiomes.transfer.json" : "custombiomes.export.write"), button -> export(json))
                    .tooltip(Tooltip.create(Component.translatable("custombiomes.export.location")))
                    .bounds(x + i * (third + 4), height - 28, third, 20).build());
            export.active = !busy && !failedRead && !projects.isEmpty();
        }
    }

    private void export(boolean json) {
        if (busy || failedRead || projects.isEmpty()) return;
        busy = true; status = ""; exported = null;
        Path directory = minecraft.gameDirectory.toPath().resolve("custombiomes/exports");
        CompletableFuture.supplyAsync(() -> {
            try { return json ? fr.zazac1.custombiomes.BiomeTransfer.export(directory, projects)
                    : BiomeDatapackExporter.export(directory, projects); }
            catch (Exception error) { throw new java.util.concurrent.CompletionException(error); }
        }, Util.ioPool()).whenComplete((file, error) -> minecraft.execute(() -> {
            busy = false;
            if (error == null) { exported = file; status = json ? "custombiomes.transfer.written" : "custombiomes.export.success"; }
            else {
                status = "custombiomes.export.failed";
                CustomBiomesMod.LOGGER.error("Cannot export biome definitions; no world was modified", error);
            }
            if (minecraft.gui.screen() == this) rebuildWidgets();
        }));
        rebuildWidgets();
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }
}
