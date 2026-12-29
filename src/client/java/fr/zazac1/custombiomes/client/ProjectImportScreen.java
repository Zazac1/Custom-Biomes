package fr.zazac1.custombiomes.client;

import fr.zazac1.custombiomes.BiomeProject;
import fr.zazac1.custombiomes.BiomeTransfer;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/** Inspect an immutable selection before adding the entire batch to the undoable draft. */
final class ProjectImportScreen extends Screen {
    private final HomeScreen home;
    private String path = "";
    private Component status = tr("hint");
    private EditBox field;
    private Button accept;
    private boolean busy;
    private List<BiomeProject> incoming = List.of();
    private EditorFormList form;

    ProjectImportScreen(HomeScreen home) {
        super(tr("title"));
        this.home = home;
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("custombiomes.transfer." + key, args);
    }

    @Override protected void init() {
        int w = Math.min(484, width - 18), x = (width - w) / 2, half = (w - 4) / 2;
        addRenderableOnly((g, mx, my, delta) -> {
            g.fill(0, 0, width, height, 0x990B1017);
            g.centeredText(font, title, width / 2, 8, 0xFFFFDD88);
            g.centeredText(font, font.plainSubstrByWidth(home.target().description().getString(), w), width / 2, 23, 0xFF91C9F0);
            ScreenStyle.panel(g, x, 66, w, height - 102);
        });
        field = addRenderableWidget(new EditBox(font, x + 1, 39, w - 84, 20, tr("path")) {
            @Override public int getInnerWidth() { return Math.max(1, super.getInnerWidth() - 7); }
        });
        field.setMaxLength(4096);
        field.setHint(tr("path"));
        field.setValue(path);
        field.setEditable(!busy);
        field.setResponder(value -> { path = value; reset(tr("hint")); });
        addRenderableWidget(Button.builder(tr("read"), b -> inspect()).bounds(x + w - 78, 39, 78, 20).build()).active = !busy;
        form = addRenderableWidget(new EditorFormList(minecraft, x + 2, 68, w - 4, height - 106));
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.button.back"), b -> onClose())
                .bounds(x, height - 28, half, 20).build());
        accept = addRenderableWidget(Button.builder(tr("add"), b -> stage()).bounds(x + half + 4, height - 28, half, 20).build());
        refresh();
        if (!busy && incoming.isEmpty()) setInitialFocus(field);
    }

    private void reset(Component message) {
        status = message;
        incoming = List.of();
        refresh();
    }
    private void refresh() {
        form.clearRows();
        boolean notice = status.equals(tr("hint")) || busy;
        form.note(status.copy().withColor(notice ? 0xD5DEEB : incoming.isEmpty() ? 0xFFAA77 : 0x88EE99));
        for (BiomeProject p : incoming) {
            form.note(Component.literal(p.name + " · " + p.id).append(" · ").append(Component.translatable(
                    "custombiomes.editor.operation." + (p.overridesExisting ? "replace" : "create")).withColor(p.overridesExisting ? 0xFFAA77 : 0x91C9F0)));
        }
        form.setScrollAmount(0);
        accept.active = !incoming.isEmpty() && !busy;
    }

    @Override public void onFilesDrop(List<Path> files) {
        if (busy) return;
        if (files.size() != 1) { reset(tr("invalid")); return; }
        field.setValue(files.getFirst().toString());
        inspect();
    }

    private void inspect() {
        if (busy) return;
        Path file;
        try {
            String name = path.strip();
            if (name.length() > 1 && name.startsWith("\"") && name.endsWith("\"")) name = name.substring(1, name.length() - 1);
            file = Path.of(name);
            if (!file.isAbsolute() || !name.toLowerCase(java.util.Locale.ROOT).endsWith(".json"))
                throw new IllegalArgumentException();
        } catch (IllegalArgumentException error) { reset(tr("invalid")); return; }
        busy = true;
        reset(tr("busy"));
        rebuildWidgets();
        CompletableFuture.supplyAsync(() -> {
            try { return BiomeTransfer.read(file); }
            catch (IOException error) { throw new java.util.concurrent.CompletionException(error); }
        }, Util.ioPool()).whenComplete((values, failure) -> minecraft.execute(() -> {
            busy = false;
            if (minecraft.gui.screen() != this) return;
            if (failure != null) status = tr("invalid");
            else {
                try { validate(values); }
                catch (IOException error) { status = Component.translatable("custombiomes.editor.error.library"); }
            }
            rebuildWidgets();
        }));
    }

    private void validate(List<BiomeProject> values) throws IOException {
        var existing = home.library().projects();
        var catalog = new WorldgenCatalog(home.target());
        for (var p : values) {
            if (existing.stream().anyMatch(old -> old.id.equals(p.id) || old.projectKey.equals(p.projectKey))) {
                status = tr("conflict", p.id); return;
            }
            var missing = ProjectValidation.missing(p, catalog);
            if (missing != null) {
                status = tr("missing", p.id, Component.translatable("custombiomes.editor." + missing.type()), missing.id());
                return;
            }
            String error = ProjectValidation.validate(p, catalog);
            if (!error.isEmpty()) {
                status = Component.literal(p.id + " · ").append(Component.translatable(error)); return;
            }
        }
        status = tr("preview", values.size());
        incoming = values;
    }

    private void stage() {
        if (incoming.isEmpty() || busy) return;
        try {
            home.library().stageImport(incoming);
            var screen = new BiomeLibraryScreen(home);
            screen.select(incoming.getFirst().projectKey);
            minecraft.gui.setScreen(screen);
        } catch (IOException error) { reset(tr("failed")); }
    }

    @Override public void onClose() { minecraft.gui.setScreen(home); }
}
