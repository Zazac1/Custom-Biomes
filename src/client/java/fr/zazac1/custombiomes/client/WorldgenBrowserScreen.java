package fr.zazac1.custombiomes.client;

import java.util.List;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Read-only registry/dimension inspector, using the same palette and form as the biome editor. */
final class WorldgenBrowserScreen extends Screen {
    private final HomeScreen home;
    private final WorldgenCatalog catalog;
    private BiomePalette.Kind kind = BiomePalette.Kind.BIOMES;
    private String selected = "minecraft:plains";
    private String query = "";
    private BiomePalette palette;

    WorldgenBrowserScreen(HomeScreen home) {
        super(Component.translatable("custombiomes.discovery.title"));
        this.home = home;
        catalog = new WorldgenCatalog(home.target());
    }

    @Override protected void init() {
        int leftWidth = width >= 540 ? Math.min(228, (width - 36) * 40 / 100) : (width - 32) / 2;
        int rightX = leftWidth + 24;
        addRenderableOnly((graphics, x, y, delta) -> {
            graphics.fill(0, 0, width, height, 0x88101010);
            CustomBiomesSprites.draw(graphics, CustomBiomesSprites.GLOBE, 10, 5, 16);
            graphics.text(font, font.plainSubstrByWidth((home.target().isGlobal() ? home.target().displayName() : home.subtitle()).getString(), width - 46), 33, 10, ScreenStyle.TEXT, true);
            ScreenStyle.panel(graphics, 12, 74, leftWidth, height - 112);
            ScreenStyle.panel(graphics, rightX, 54, width - rightX - 12, height - 92);
        });
        var kinds = List.of(BiomePalette.Kind.BIOMES, BiomePalette.Kind.DIMENSIONS, BiomePalette.Kind.FEATURES);
        int tabWidth = (width - 24) / kinds.size();
        for (int i = 0; i < kinds.size(); i++) {
            var value = kinds.get(i);
            Button tab = addRenderableWidget(Button.builder(Component.translatable("custombiomes.discovery.tab." + value.name().toLowerCase(java.util.Locale.ROOT)), button -> {
                kind = value; palette = null; query = ""; selected = entries().stream().findFirst().orElse(""); rebuildWidgets();
            }).bounds(12 + i * tabWidth, 30, tabWidth - 2, 18).build());
            if (value == kind) tab.setMessage(tab.getMessage().copy().withStyle(net.minecraft.ChatFormatting.AQUA));
        }
        double scroll = palette == null ? 0 : palette.scrollAmount();
        palette = new BiomePalette(minecraft, 14, 74, leftWidth - 4, height - 114, kind, id -> {
            selected = id; rebuildWidgets();
        }, catalog, null);
        EditBox search = addRenderableWidget(new EditBox(font, 12, 52, leftWidth, 18, Component.translatable("custombiomes.editor.search")));
        search.setHint(Component.translatable("custombiomes.editor.search")); search.setValue(query);
        search.setResponder(value -> { query = value; palette.filter(value); palette.mark(selected, true); });
        addRenderableWidget(palette); palette.filter(query); palette.setScrollAmount(scroll);
        palette.mark(selected, scroll == 0);
        var form = addRenderableWidget(new EditorFormList(minecraft, rightX + 2, 56, width - rightX - 16, height - 98));
        fr.zazac1.custombiomes.BiomeProject template = new fr.zazac1.custombiomes.BiomeProject();
        boolean complete = false;
        if (kind == BiomePalette.Kind.BIOMES && !selected.isEmpty()) {
            try {
                catalog.applyBase(template, selected);
                complete = true;
                template.name = WorldgenCatalog.name(selected, false);
                form.note(Component.literal(template.name + " · " + selected));
                form.note(Component.translatable("custombiomes.editor.short_climate", template.temperature, template.downfall));
                var definition = template.biomeJson();
                BiomeReviewScreen.colors(form, () -> definition);
            } catch (RuntimeException ignored) { complete = false; }
        }
        form.note(Component.translatable(catalog.statusKey(), catalog.biomes().size(), catalog.dimensions().size()));
        if (catalog.unreadable() > 0) form.note(Component.translatable("custombiomes.discovery.unreadable", catalog.unreadable()));
        if (!selected.isEmpty()) {
            if (!complete) form.note(Component.literal(selected));
            form.note(Component.translatable("custombiomes.discovery.namespace", selected.substring(0, selected.indexOf(':'))));
            if (kind == BiomePalette.Kind.DIMENSIONS) {
                var dimension = catalog.dimension(selected);
                if (dimension != null) {
                    form.note(Component.translatable("custombiomes.discovery.source", dimension.generator(), dimension.source()));
                    if (dimension.source().equals("unknown")) form.note(Component.translatable("custombiomes.discovery.source_unavailable"));
                    if (catalog.live() && !dimension.source().equals("unknown")) {
                        form.note(Component.translatable("custombiomes.discovery.possible", dimension.biomes().size()));
                        form.action(null, Component.translatable("custombiomes.discovery.show_biomes"), () -> minecraft.gui.setScreen(
                                new BiomePaletteScreen(this, BiomePalette.Kind.BIOMES, id -> {}, catalog, catalog.dimensionBiomes(selected))), null);
                    }
                }
            } else if (kind == BiomePalette.Kind.BIOMES) {
                form.note(Component.translatable(complete ? "custombiomes.discovery.template_available" : "custombiomes.discovery.template_missing"));
                if (catalog.live()) {
                    var used = catalog.dimensions().stream().filter(id -> catalog.dimension(id).biomes().contains(selected)).toList();
                    form.note(Component.translatable("custombiomes.discovery.used_in", used.isEmpty() ? "—" : String.join(", ", used)));
                }
            }
        }
        if (!complete) form.note(Component.translatable("custombiomes.discovery.read_only"));
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.button.back"), button -> onClose())
                .bounds(width / 2 - Math.min(202, width / 2 - 6), height - 28, Math.min(200, width / 2 - 8), 20).build());
        if (kind == BiomePalette.Kind.BIOMES) addRenderableWidget(Button.builder(Component.translatable("custombiomes.editor.from"),
                b -> minecraft.gui.setScreen(new BiomeEditorScreen(home, this, template, true)))
                .bounds(width / 2 + 2, height - 28, Math.min(200, width / 2 - 8), 20).build()).active = complete;
    }

    private List<String> entries() {
        return kind == BiomePalette.Kind.DIMENSIONS ? catalog.dimensions() : kind == BiomePalette.Kind.FEATURES ? catalog.features() : catalog.biomes();
    }
    @Override public void onClose() { minecraft.gui.setScreen(home); }
}
