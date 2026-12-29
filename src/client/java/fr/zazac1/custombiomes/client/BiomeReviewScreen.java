package fr.zazac1.custombiomes.client;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import fr.zazac1.custombiomes.BiomeProject;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Display exactly the definition checked by the shared serializer, before staging. */
final class BiomeReviewScreen extends Screen {
    private final BiomeEditorScreen parent;
    private final BiomeProject project;
    private final JsonObject definition;
    private final String json;
    private final boolean editing;
    private final Runnable accept;
    private boolean raw;
    private EditorFormList form;

    BiomeReviewScreen(BiomeEditorScreen parent, BiomeProject project, JsonObject definition, boolean editing, Runnable accept) {
        super(tr("review"));
        this.parent = parent;
        this.project = project.copy();
        this.definition = definition;
        this.editing = editing;
        this.accept = accept;
        json = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(definition);
    }

    private static Component tr(String key, Object... args) { return Component.translatable("custombiomes.editor." + key, args); }

    static void colors(EditorFormList list, Supplier<JsonObject> data) {
        list.note(tr("colors"));
        list.drawing(105, context -> {
            JsonObject def = data.get();
            var effects = def.getAsJsonObject("effects");
            var attributes = def.getAsJsonObject("attributes");
            int i = 0;
            for (String key : new String[]{"water","sky","fog","grass","leaves"}) {
                boolean attr = key.equals("sky") || key.equals("fog");
                String field = (attr ? "minecraft:visual/" : "") + (key.equals("leaves") ? "foliage" : key) + "_color";
                var value = (attr ? attributes : effects).get(field);
                String hex = value != null && value.isJsonPrimitive() ? value.getAsString() : "";
                int x = context.x() + 3, y = context.y() + 20 * i++;
                if (y < list.getY() || y + 16 > list.getBottom()) continue;
                var g = context.graphics();
                boolean valid = BiomeProject.color(hex, false);
                g.fill(x, y, x + 17, y + 16, valid ? 0xFF000000 | Integer.parseInt(hex.substring(1), 16) : 0xFF30343A);
                g.outline(x, y, 17, 16, 0xFFBBBBBB);
                g.text(net.minecraft.client.Minecraft.getInstance().font, tr(key).copy().append("  ")
                        .append(valid ? Component.literal(hex) : tr("inherited")), x + 22, y + 4, 0xFFFFFFFF, true);
            }
        });
    }

    @Override public Component getNarrationMessage() {
        return title.copy().append(". " + project.name + " · " + project.id + ". ").append(tr("project_note"));
    }

    @Override protected void init() {
        double scroll = form == null ? 0 : form.scrollAmount();
        int w = Math.min(484, width - 18), x = (width - w) / 2, half = (w - 4) / 2;
        addRenderableOnly((g, mx, my, delta) -> {
            g.fill(0, 0, width, height, 0x990B1017);
            g.centeredText(font, title, width / 2, 10, 0xFFFFDD88);
            ScreenStyle.panel(g, x, 50, w, height - 99);
            g.centeredText(font, tr("local_only"), width / 2, height - 42, 0xFF91C9F0);
        });
        addRenderableWidget(Button.builder(tr(raw ? "summary" : "view_json"), b -> {
            raw = !raw; form = null; rebuildWidgets();
        }).bounds(x, 26, half, 18).build());
        addRenderableWidget(Button.builder(tr("copy_json"), b -> {
            minecraft.keyboardHandler.setClipboard(json);
            b.setMessage(tr("copied"));
        }).bounds(x + half + 4, 26, half, 18).build());
        form = addRenderableWidget(new EditorFormList(minecraft, x + 2, 52, w - 4, height - 103));
        if (raw) {
            for (String line : json.split("\n")) form.note(Component.literal(line));
        } else {
            form.note(Component.literal(project.name + " · " + project.id));
            form.note(project.overridesExisting ? tr("replace_target", project.id) : tr("operation.create"));
            form.note(tr("based_on", project.baseBiome));
            form.note(tr("short_climate", definition.get("temperature").getAsString(), definition.get("downfall").getAsString())
                    .copy().append(" · ").append(tr("precipitation")).append(" ")
                    .append(Component.translatable(project.precipitation ? "gui.yes" : "gui.no")));
            form.note(tr("project_note"));
            colors(form, () -> definition);
            form.note(Component.literal(project.dimension + " · ").append(Component.translatable("custombiomes.distribution.mode." + project.placement)));
            if (project.placement.equals("replace")) form.note(tr("replacement").copy().append(" · " + project.replacementBiome));
            for (var f : project.addedFeatures) form.note(Component.translatable(BiomeEditorScreen.STEP_KEYS[f.step()]).append(" · " + f.id()));
        }
        form.setScrollAmount(scroll);
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.button.back"), b -> onClose())
                .bounds(x, height - 26, half, 20).build());
        addRenderableWidget(Button.builder(tr(editing ? "change" : "save_project"), b -> accept.run())
                .bounds(x + half + 4, height - 26, half, 20).build());
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }
}
