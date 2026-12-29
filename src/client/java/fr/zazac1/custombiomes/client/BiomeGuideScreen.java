package fr.zazac1.custombiomes.client;

import static fr.zazac1.custombiomes.client.GuideInvite.tr;

import fr.zazac1.custombiomes.BiomeProject;
import fr.zazac1.custombiomes.client.tutorial.TutorialFlow;
import fr.zazac1.custombiomes.client.tutorial.TutorialOverlay.Box;
import java.io.IOException;
import java.util.Arrays;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Isolated rehearsal. No HomeScreen, library store, world handle or exporter can be dispatched. */
final class BiomeGuideScreen extends Screen {
    private static final String[] STEPS = {"target", "global", "create", "base", "water", "check", "add", "save", "zip"};
    private final TutorialFlow<String> flow = new TutorialFlow<>("biome_demo", 1, Arrays.stream(STEPS)
            .map(key -> new TutorialFlow.Step<String>(key, key, key::equals)).toList());
    private final Screen parent;
    private final BiomeProject demo = new BiomeProject();
    private BiomeProject staged, saved;
    private boolean failed;
    private boolean unavailable;

    BiomeGuideScreen(Screen parent, boolean resume) {
        super(tr("title"));
        this.parent = parent;
        demo.name = tr("forest").getString();
        demo.id = "demo:mist_forest";
        var prefs = EditorPreferences.get();
        if (resume && prefs.guide_progress != null && !prefs.guide_progress.finished())
            flow.restore(prefs.guide_progress);
        restore(flow.completed());
        remember();
    }

    static Component helpAction(TutorialFlow.Checkpoint progress) {
        if (progress != null && progress.flowId() != null && progress.flowId().equals("biome_demo") && progress.revision() == 1) {
            int index = Arrays.asList(STEPS).indexOf(progress.stepId());
            if (index >= 0) return progress.finished() ? tr("replay")
                    : tr("resume").copy().append(" (" + (index + 1) + "/" + STEPS.length + ")");
        }
        return tr("start");
    }

    private void remember() {
        var prefs = EditorPreferences.get();
        prefs.guide_dismissed = true;
        prefs.guide_progress = flow.checkpoint();
        failed = !prefs.save();
    }

    private boolean apply(String key) {
        try {
            switch (key) {
                case "base" -> VanillaWorldgenCatalog.applyBase(demo, "minecraft:forest");
                case "water" -> demo.waterColor = "#55aacc";
                case "check" -> demo.checkedDefinition();
                case "add" -> staged = demo.copy();
                case "save" -> saved = staged.copy();
                case "zip" -> saved.checkedDefinition();
            }
            return flow.confirm(key, key);
        } catch (IOException | RuntimeException error) {
            unavailable = true;
            return false;
        }
    }

    private void restore(int count) {
        flow.restart();
        unavailable = false;
        staged = saved = null;
        for (int i = 0; i < count; i++) if (!apply(STEPS[i])) break;
    }

    private void advance(String key) {
        if (flow.finished() || !flow.current().orElseThrow().id().equals(key)) return;
        if (apply(key)) remember();
        rebuildWidgets();
    }

    private static Component label(String key) { return Component.translatable("custombiomes." + key); }
    private Component hint() {
        return unavailable ? tr("unavailable") : tr(flow.finished() ? "done" : flow.current().orElseThrow().id());
    }
    @Override public Component getNarrationMessage() { return title.copy().append(". ").append(hint()); }

    @Override protected void init() {
        boolean compact = width < 610 || height < 310;
        int w = Math.min(344, width - 16), x = (width - w) / 2;
        var lines = font.split(hint(), w - 20);
        int h = 56 + lines.size() * 11;
        int step = flow.completed();
        String key = flow.finished() ? "" : STEPS[step];
        int targetY = compact ? Math.min(75, height - h - 52) : Math.min(height / 2 + 4, height - h - 48);
        int left = width / 2 - 130;
        if (step == 0) targetY = compact ? targetY : Math.max(43, targetY - 108);
        final int top = flow.finished() ? (height - h) / 2 : targetY + 38;
        final int anchorY = targetY;
        addRenderableOnly((g, mx, my, delta) -> {
            g.fill(0, 0, width, height, 0x990B1017);
            if (compact || (step != 0 && step != 2)) g.centeredText(font, label("title"), width / 2, compact ? 9 : 22, 0xFFFFFFFF);
        });
        if (!flow.finished()) {
            boolean home = key.equals("target") || key.equals("create");
            Component action = switch (key) {
                case "target" -> label("home.select_world");
                case "global" -> label("target.global");
                case "create" -> label("home.create");
                case "base" -> Component.translatable("biome.minecraft.forest");
                case "water" -> label("editor.water_color").copy().append(" · #55aacc");
                case "check" -> label("editor.check");
                case "add" -> label("editor.save_project");
                case "save" -> label("home.save");
                default -> label("export.write");
            };
            Identifier icon = switch (key) {
                case "target", "global" -> CustomBiomesSprites.GLOBE;
                case "create" -> CustomBiomesSprites.CREATE;
                case "water" -> Identifier.withDefaultNamespace("water_bucket");
                case "save" -> CustomBiomesSprites.SAVE;
                case "add" -> CustomBiomesSprites.LIBRARY;
                case "zip" -> Identifier.withDefaultNamespace("chest");
                default -> CustomBiomesSprites.BIOME;
            };
            Component state = step < 3 ? label("home.select_world") : step == 3 ? label("editor.base")
                    : step == 8 ? tr("saved") : Component.literal(demo.id).append(" · ").append(label("library.draft"));
            if (home && !compact) {
                // Render only. The backdrop is never registered for input or shown via setScreen.
                var backdrop = HomeScreen.demoBackdrop(this);
                backdrop.init(width, height);
                addRenderableOnly((g, mx, my, delta) -> {
                    backdrop.extractRenderState(g, -10000, -10000, delta);
                    g.nextStratum();
                });
            } else addRenderableOnly((g, mx, my, delta) -> ScreenStyle.panel(g, left - 8, anchorY - 29, 276, 66));
            var control = addRenderableWidget(Button.builder(action, b -> advance(key)).bounds(left, anchorY, 260, 28).build());
            control.active = !unavailable;
            setInitialFocus(control);
            addRenderableOnly((g, mx, my, delta) -> {
                g.nextStratum();
                CustomBiomesSprites.draw(g, icon, left + 12, anchorY + 6, 16);
                var a = Box.of(control);
                int l = a.x() - 2, r = a.x() + a.width() + 2, t = a.y() - 2, b = a.y() + a.height() + 2;
                int shade = 0xC0101216;
                g.fill(0, 0, width, t, shade);
                g.fill(0, t, l, b, shade);
                g.fill(r, t, width, b, shade);
                g.fill(0, b, width, height, shade);
                g.outline(l, t, r - l, b - t, 0xFFFFDD88);
                if (!home || compact) g.centeredText(font, state, width / 2, anchorY - 20, step == 8 ? 0xFF88EE99 : 0xFFE2ECFF);
                if (step >= 4 && step <= 7) {
                    int color = Integer.parseInt((step == 4 ? "#55aacc" : demo.waterColor).substring(1), 16);
                    g.fill(r - 26, t + 9, r - 12, t + 23, 0xFF000000 | color);
                    g.outline(r - 26, t + 9, 14, 14, 0xFFCCCCCC);
                }
                g.fill(width / 2, b, width / 2 + 2, top, 0xFFFFDD88);
            });
        }
        addRenderableOnly((g, mx, my, delta) -> {
            g.nextStratum();
            g.fill(x, top, x + w, top + h, 0xFF202632);
            g.outline(x, top, w, h, 0xFF8995A9);
            g.centeredText(font, flow.finished() ? tr("complete") : tr("step", step + 1, flow.total()), width / 2, top + 8, 0xFFFFDD88);
            int textY = top + 22;
            for (var line : lines) {
                g.text(font, line, x + 10, textY, 0xFFFFFFFF, true);
                textY += 11;
            }
            if (failed) g.centeredText(font, tr("failed"), width / 2, top + h + 2, 0xFFFFAA77);
        });
        int bw = (w - 24) / 3, by = top + h - 27;
        addRenderableWidget(Button.builder(tr("previous"), b -> {
            restore(step - 1); remember(); rebuildWidgets();
        }).bounds(x + 8, by, bw, 20).build()).active = step > 0;
        addRenderableWidget(Button.builder(tr(flow.finished() ? "again" : "next"), b -> {
            if (flow.finished()) { restore(0); remember(); rebuildWidgets(); }
            else advance(key);
        }).bounds(x + 12 + bw, by, bw, 20).build()).active = !unavailable;
        addRenderableWidget(Button.builder(tr(flow.finished() ? "finish" : "quit"), b -> onClose())
                .bounds(x + 16 + 2 * bw, by, bw, 20).build());
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }
}
