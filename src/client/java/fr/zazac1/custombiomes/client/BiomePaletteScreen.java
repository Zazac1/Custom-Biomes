package fr.zazac1.custombiomes.client;

import java.util.function.Consumer;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Full-width picker for compact windows; the editor draft stays in the parent instance. */
final class BiomePaletteScreen extends Screen {
    private final Screen parent;
    private final BiomePalette.Kind kind;
    private final Consumer<String> selected;
    private final WorldgenCatalog catalog;
    private final java.util.List<String> subset;
    private String query = "";
    private int page;

    BiomePaletteScreen(Screen parent, BiomePalette.Kind kind, Consumer<String> selected) {
        this(parent, kind, selected, new WorldgenCatalog(EditorTarget.GLOBAL), null);
    }

    BiomePaletteScreen(Screen parent, BiomePalette.Kind kind, Consumer<String> selected,
                       WorldgenCatalog catalog, java.util.List<String> subset) {
        super(Component.translatable(kind == BiomePalette.Kind.BLOCKS ? "custombiomes.editor.palette.blocks"
                : kind == BiomePalette.Kind.FEATURES ? "custombiomes.editor.palette.features"
                : kind == BiomePalette.Kind.DIMENSIONS ? "custombiomes.discovery.dimensions" : "custombiomes.editor.palette.biomes"));
        this.parent = parent;
        this.kind = kind;
        this.selected = selected;
        this.catalog = catalog;
        this.subset = subset;
    }

    @Override protected void init() {
        int w = Math.min(380, width - 18), x0 = (width - w) / 2;
        addRenderableOnly((g, mx, my, delta) -> g.fill(0, 0, width, height, 0x990B1017));
        addRenderableOnly((graphics, x, y, delta) -> graphics.centeredText(font, title, width / 2, 9, 0xFFFFDD88));
        BiomePalette palette = new BiomePalette(minecraft, x0, 44, w, height - 84, kind, id -> {
            selected.accept(id);
            minecraft.gui.setScreen(parent);
        }, catalog, subset);
        EditBox search = new EditBox(font, x0, 26, w, 16, Component.translatable("custombiomes.editor.search"));
        search.setHint(Component.translatable("custombiomes.editor.search"));
        search.setValue(query);
        search.setResponder(value -> { query = value; palette.filter(value); });
        addRenderableWidget(search);
        addRenderableWidget(palette);
        Button previous = addRenderableWidget(Button.builder(Component.literal("<"), b -> palette.page(palette.page() - 1))
                .createNarration(n -> Component.translatable("custombiomes.help.previous"))
                .bounds(x0, height - 28, 22, 20).build());
        Button next = addRenderableWidget(Button.builder(Component.literal(">"), b -> palette.page(palette.page() + 1))
                .createNarration(n -> Component.translatable("custombiomes.help.next"))
                .bounds(x0 + w - 22, height - 28, 22, 20).build());
        int saved = page;
        palette.paginate(() -> {
            page = palette.page();
            previous.active = page > 0;
            next.active = page + 1 < palette.pages();
        });
        palette.filter(query);
        palette.page(saved);
        search.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("custombiomes.editor.search")));
        setInitialFocus(search);
        addRenderableOnly((g, mx, my, delta) -> {
            int n = palette.total();
            g.centeredText(font, (page + 1) + " / " + palette.pages(), x0 + (w - 110) / 4 + 8, height - 22, 0xFF91C9F0);
            g.centeredText(font, Integer.toString(n), x0 + w - (w - 110) / 4 - 8, height - 22, 0xFFBBBBBB);
            if (n == 0) g.centeredText(font, Component.translatable("custombiomes.editor.search_empty"), width / 2, 62, 0xFFBBBBBB);
        });
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.button.back"), button -> onClose())
                .bounds(width / 2 - 55, height - 28, 110, 20).build());
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }
}
