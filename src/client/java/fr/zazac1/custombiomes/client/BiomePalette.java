package fr.zazac1.custombiomes.client;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Target-aware worldgen catalogs and the local game's block registry. */
final class BiomePalette extends ObjectSelectionList<BiomePalette.Entry> {
    enum Kind { BIOMES, BLOCKS, FEATURES, DIMENSIONS }
    private final Consumer<String> selected;
    private final Kind kind;
    private final List<String> ids;

    BiomePalette(Minecraft client, int x, int y, int width, int height, Kind kind, Consumer<String> selected) {
        this(client, x, y, width, height, kind, selected, new WorldgenCatalog(EditorTarget.GLOBAL), null);
    }

    BiomePalette(Minecraft client, int x, int y, int width, int height, Kind kind, Consumer<String> selected,
                 WorldgenCatalog catalog, List<String> subset) {
        super(client, width, Math.max(1, (height - 2) / 22) * 22 + 2, y, 22);
        setX(x);
        centerListVertically = false;
        this.kind = kind;
        this.selected = selected;
        ids = subset != null ? List.copyOf(subset) : switch (kind) {
            case BIOMES -> catalog.biomes();
            case FEATURES -> catalog.features();
            case DIMENSIONS -> catalog.dimensions();
            case BLOCKS -> BuiltInRegistries.BLOCK.keySet().stream().map(Identifier::toString).sorted().toList();
        };
        filter("");
    }

    private List<String> matches = List.of();
    private int page, totalPages = 1;
    private Runnable pageChanged;
    int page() { return page; }
    int pages() { return totalPages; }
    int total() { return matches.size(); }
    void paginate(Runnable changed) { pageChanged = changed; }

    void page(int index) {
        int count = pageChanged == null ? Math.max(matches.size(), 1) : Math.max(1, (getHeight() - 2) / 22);
        totalPages = Math.max(1, Math.ceilDiv(matches.size(), count));
        page = Math.clamp(index, 0, totalPages - 1);
        replaceEntries(matches.stream().skip((long) page * count).limit(count).map(Entry::new).toList());
        setSelected(null);
        setScrollAmount(0);
        if (pageChanged != null) pageChanged.run();
    }

    @Override public int maxScrollAmount() { return pageChanged == null ? super.maxScrollAmount() : 0; }

    void mark(String id, boolean center) {
        for (Entry entry : children()) if (entry.id.equals(id)) {
            setSelected(entry);
            if (center) centerScrollOn(entry);
            break;
        }
    }

    void filter(String value) {
        String query = value.strip().toLowerCase(Locale.ROOT);
        matches = ids.stream().filter(id -> id.contains(query) || name(id).toLowerCase(Locale.ROOT).contains(query)).toList();
        page(0);
    }

    private String name(String id) {
        return switch (kind) {
            case BIOMES -> WorldgenCatalog.name(id, false);
            case DIMENSIONS -> WorldgenCatalog.name(id, true);
            case FEATURES -> id.substring(id.indexOf(':') + 1);
            case BLOCKS -> BuiltInRegistries.BLOCK.getValue(Identifier.parse(id)).getName().getString();
        };
    }

    @Override public int getRowWidth() { return getWidth() - 12; }
    @Override protected int scrollBarX() { return getRight() - 6; }
    @Override protected void extractListBackground(GuiGraphicsExtractor graphics) {}
    @Override protected void extractListSeparators(GuiGraphicsExtractor graphics) {}
    @Override public boolean keyPressed(KeyEvent event) {
        if (event.isConfirmation() && getSelected() != null) { selected.accept(getSelected().id); return true; }
        return super.keyPressed(event);
    }

    final class Entry extends ObjectSelectionList.Entry<Entry> {
        private final String id;
        private final String name;
        Entry(String id) { this.id = id; this.name = name(id); }

        @Override public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float delta) {
            int x = getContentX();
            int y = getContentY();
            int width = getContentWidth();
            boolean active = getSelected() == this;
            graphics.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,
                    Identifier.withDefaultNamespace(hovered || active ? "widget/button_highlighted" : "widget/button"),
                    x + 21, y, width - 21, 18);
            if (active) graphics.outline(x + 21, y, width - 21, 18, 0xFFFFDD88);
            if (kind == Kind.BLOCKS) {
                var block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id));
                Identifier item = BuiltInRegistries.ITEM.getKey(block.asItem());
                if (!item.equals(Identifier.withDefaultNamespace("air"))) graphics.item(ClientItemIcons.stack(item), x + 3, y + 1);
            } else CustomBiomesSprites.draw(graphics, CustomBiomesSprites.GLOBE, x + 3, y + 1, 16);
            String text = width > 260 ? name + " · " + id : name;
            boolean cut = minecraft.font.width(text) > width - 28;
            graphics.text(minecraft.font, cut ? minecraft.font.plainSubstrByWidth(text, width - 36) + "…" : text,
                    x + 24, y + 5, ScreenStyle.TEXT, true);
            if ((hovered || (isFocused() && getSelected() == this)) && (cut || width <= 260))
                graphics.setTooltipForNextFrame(minecraft.font.split(getNarration(), Math.min(250, BiomePalette.this.getWidth() + 42)),
                        hovered ? mouseX : x + 20, hovered ? mouseY : y + 12);
        }

        @Override public Component getNarration() { return Component.literal(name + ". " + id); }
        @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return false;
            selected.accept(id);
            return true;
        }
    }
}
