package fr.zazac1.custombiomes.client;

import com.mojang.blaze3d.platform.InputConstants;
import fr.zazac1.custombiomes.BiomeProject;
import fr.zazac1.custombiomes.CustomBiomesMod;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Selection, search and scroll belong to the view. Drafts belong to the target session. */
final class BiomeLibraryScreen extends Screen {
    private final HomeScreen parent;
    private List<BiomeProject> projects = List.of();
    private LibrarySession session;
    private ProjectList list;
    private String query = "", selected = "", error = "";
    private int shown, filter;
    private WorldgenCatalog loaded;
    private final java.util.Map<String, String> comparisons = new java.util.HashMap<>();
    private Button edit, duplicate, delete, export, preview;
    private int top, bottom;
    private boolean narrow;

    BiomeLibraryScreen(HomeScreen parent) {
        super(tr("home.library"));
        this.parent = parent;
    }

    private static Component tr(String key) { return Component.translatable("custombiomes." + key); }
    void select(String key) { selected = key; }
    private String fit(String text, int limit) {
        return font.width(text) <= limit ? text : font.plainSubstrByWidth(text, Math.max(0, limit - font.width("…"))) + "…";
    }
    private Button button(String key, int x, int y, int w, int h, Runnable action) {
        return addRenderableWidget(Button.builder(tr(key), b -> action.run()).bounds(x, y, w, h).build());
    }

    @Override protected void init() {
        double scroll = list == null ? 0 : list.scrollAmount();
        try {
            session = parent.library();
            projects = session.projects();
        } catch (IOException e) {
            error = "editor.error.library";
            CustomBiomesMod.LOGGER.error("Cannot open biome library", e);
        }
        comparisons.clear();
        loaded = null;
        if (fr.zazac1.custombiomes.WorldgenDiscovery.loaded() != null && !parent.target().isGlobal()) {
            var catalog = new WorldgenCatalog(parent.target());
            if (catalog.live()) loaded = catalog;
        }
        narrow = width < 386;
        top = width < 540 ? 52 : 28;
        bottom = height - 90;
        int bar = top - 24;
        int left = width < 540 ? 8 : width - 318;
        int filterX = width - 122;
        addRenderableOnly(this::table);
        EditBox search = new EditBox(font, left, bar + 1, filterX - left - 5, 18, tr("library.search"));
        search.setMaxLength(200);
        search.setHint(tr("library.search_short"));
        search.setTooltip(Tooltip.create(tr("library.search")));
        search.setValue(query);
        search.setResponder(value -> { query = value; refresh(); });
        addRenderableWidget(search);
        button("library.filter" + filter, filterX, bar, 114, 20, () -> {
            filter = (filter + 1) % 3;
            rebuildWidgets();
            list.setScrollAmount(0);
        });
        list = addRenderableWidget(new ProjectList());
        int w = Math.min(98, (width - 28) / 4), x = width / 2 - 2 * w - 6;
        edit = button("library.edit", x, bottom + 19, w, 18, this::edit);
        duplicate = button("library.duplicate", x + w + 4, bottom + 19, w, 18, this::duplicate);
        duplicate.setTooltip(Tooltip.create(tr("library.duplicate_hint")));
        export = button("button.export", x + 2 * (w + 4), bottom + 19, w, 18,
                () -> minecraft.gui.setScreen(new DatapackExportScreen(this, List.of(current()), false)));
        delete = button("library.delete", x + 3 * (w + 4), bottom + 19, w, 18, this::confirmDelete);
        int half = Math.min(200, (width - 20) / 2);
        int third = (half * 2 - 4) / 3;
        var undo = button(width < 392 ? "preview.undo" : "library.undo", width / 2 - half - 2, height - 49, third, 18, () -> {
            session.undo(); error = ""; rebuildWidgets();
        });
        undo.active = session != null && session.canUndo();
        undo.setTooltip(Tooltip.create(tr("library.undo")));
        preview = button("preview.action", width / 2 - half + third + 2, height - 49, 2 * half - 4 - 2 * third, 18,
                () -> minecraft.gui.setScreen(new PreviewScreen(this, current())));
        button("home.create", width / 2 + half + 2 - third, height - 49, third, 18,
                () -> minecraft.gui.setScreen(new BiomeEditorScreen(parent, this, null))).active = session != null;
        button("button.back", width / 2 - half - 2, height - 27, half, 22, this::onClose);
        Button save = button("home.save", width / 2 + 2, height - 27, half, 22, () -> {
            session.save(); error = ""; rebuildWidgets();
        });
        save.active = parent.dirty();
        save.setTooltip(Tooltip.create(tr("library.scope")));
        addRenderableOnly((g, mx, my, delta) -> {
            g.nextStratum();
            CustomBiomesSprites.draw(g, CustomBiomesSprites.SAVE, width / 2 + 9, height - 24, 16);
        });
        refresh();
        list.setScrollAmount(scroll);
        if (list.getSelected() != null && !list.isVisible(list.getSelected())) list.reveal();
    }

    private void table(GuiGraphicsExtractor g, int mx, int my, float delta) {
        g.fill(0, 0, width, height, 0x88101010);
        g.fill(8, 2, 34, 28, 0xFF505050);
        CustomBiomesSprites.draw(g, CustomBiomesSprites.GLOBE, 13, 7, 16);
        String target = parent.target().description().getString();
        g.text(font, fit(target, width - (top == 28 ? 364 : 48)), 40, 11, 0xFFFFFFFF, true);
        if (mx > 8 && mx < 36 && my < 28) tooltip(g, Component.literal(target), mx, my);
        g.fill(8, top, width - 8, bottom, 0x88101010);
        g.fill(8, top, width - 8, top + 16, 0xDD252B2A);
        g.outline(8, top, width - 16, bottom - top, 0xFF505050);
        for (int x : narrow ? new int[]{36, width - 100} : new int[]{36, width / 2, width - 100})
            g.fill(x, top + 1, x + 1, bottom - 1, 0xFF394341);
        g.text(font, tr("library.biome"), 41, top + 4, 0xFFBBC8C5, false);
        if (!narrow) g.text(font, tr("library.base"), width / 2 + 5, top + 4, 0xFFBBC8C5, false);
        g.text(font, tr("library.state"), width - 95, top + 4, 0xFFBBC8C5, false);
        if (shown == 0) {
            var empty = tr(session == null ? error : projects.isEmpty() ? "editor.library_empty" : "library.no_results");
            int y = top + 26;
            for (var line : font.split(empty, width - 48)) {
                g.centeredText(font, line, width / 2, y, session == null ? 0xFFFFAA77 : 0xFFBBBBBB);
                y += 11;
            }
        }
        String status = !error.isEmpty() ? error : session == null ? "" : session.message();
        var project = current();
        String detail = !status.isEmpty() ? tr(status).getString() : project == null
                ? tr(parent.dirty() ? "library.draft" : "library.notice").getString()
                : loaded == null ? project.id + " · " + WorldgenCatalog.name(project.baseBiome, false)
                : tr(comparison(project)).getString() + " · " + project.id;
        String count = shown + " / " + projects.size();
        g.text(font, fit(detail, width - font.width(count) - 35), 10, bottom + 5,
                status.contains("conflict") || !error.isEmpty() ? 0xFFFFAA77 : 0xFF91C9F0, true);
        g.text(font, count, width - 10 - font.width(count), bottom + 5, 0xFFBBBBBB, true);
        if (my >= bottom && my < bottom + 18) {
            var info = Component.literal(detail);
            if (loaded != null && project != null && status.isEmpty()) info.append("\n").append(tr("registry.note"));
            tooltip(g, info, mx, my);
        }
    }

    private String comparison(BiomeProject project) {
        return comparisons.computeIfAbsent(project.projectKey, ignored -> loaded.comparison(project));
    }

    private void tooltip(GuiGraphicsExtractor g, Component text, int x, int y) {
        g.setTooltipForNextFrame(font.split(text, Math.min(280, width - 32)), x, y);
    }

    private void refresh() {
        String q = query.strip().toLowerCase(Locale.ROOT);
        var rows = projects.stream().filter(p -> filter == 0 || p.overridesExisting == (filter == 2))
                .filter(p -> (p.name + " " + p.id + " " + p.baseBiome + " " + WorldgenCatalog.name(p.baseBiome, false))
                        .toLowerCase(Locale.ROOT).contains(q)).map(ProjectRow::new).toList();
        shown = rows.size();
        list.replaceEntries(rows);
        list.setSelected(rows.stream().filter(row -> row.p.projectKey.equals(selected)).findFirst()
                .orElse(rows.isEmpty() ? null : rows.getFirst()));
        list.setScrollAmount(0);
    }

    private BiomeProject current() { return list.getSelected() == null ? null : list.getSelected().p; }
    private void edit() {
        if (current() != null) minecraft.gui.setScreen(new BiomeEditorScreen(parent, this, current()));
    }
    private void duplicate() {
        BiomeProject copy = current().duplicate();
        copy.name = Component.translatable("custombiomes.library.copy_name", current().name).getString();
        if (copy.name.length() > 200) copy.name = copy.name.substring(0, 200);
        minecraft.gui.setScreen(new BiomeEditorScreen(parent, this, copy, true));
    }
    private void confirmDelete() {
        BiomeProject project = current();
        minecraft.gui.setScreen(new ProjectDeleteScreen(this, project, parent.target(), () -> {
            try { session.remove(project); error = ""; }
            catch (IOException e) { error = "library.conflict"; }
        }));
    }

    private final class ProjectList extends ObjectSelectionList<ProjectRow> {
        ProjectList() {
            super(BiomeLibraryScreen.this.minecraft, BiomeLibraryScreen.this.width - 18, bottom - top - 17, top + 16, 22);
            setX(9);
            centerListVertically = false;
        }
        boolean isVisible(ProjectRow row) {
            int y = children().indexOf(row) * 22 + 4 - (int) scrollAmount();
            return y >= 0 && y + 18 <= getHeight();
        }
        void reveal() { centerScrollOn(getSelected()); }
        @Override public int getRowWidth() { return getWidth() - 10; }
        @Override protected int scrollBarX() { return getRight() - 6; }
        @Override protected void extractListBackground(GuiGraphicsExtractor g) {}
        @Override protected void extractListSeparators(GuiGraphicsExtractor g) {}
        @Override public void setSelected(ProjectRow row) {
            super.setSelected(row);
            if (row != null) selected = row.p.projectKey;
            if (edit != null) {
                edit.active = duplicate.active = delete.active = row != null;
                export.active = row != null && !parent.dirty();
                boolean local = minecraft.level == null && !minecraft.hasSingleplayerServer() && !minecraft.isDemo();
                preview.active = export.active && local;
                preview.setTooltip(Tooltip.create(tr(!local ? "preview.title_only" :
                        parent.dirty() ? "library.first_save" : "preview.hint")));
                export.setTooltip(parent.dirty() ? Tooltip.create(tr("library.first_save")) : null);
            }
        }
        @Override public boolean keyPressed(KeyEvent key) {
            if (key.isConfirmation() && current() != null) { edit(); return true; }
            return super.keyPressed(key);
        }
    }

    private final class ProjectRow extends ObjectSelectionList.Entry<ProjectRow> {
        final BiomeProject p;
        final boolean modified;
        ProjectRow(BiomeProject project) { p = project; modified = session.modified(project); }
        @Override public Component getNarration() {
            var text = Component.literal(p.name + " · " + p.id + " · " + p.baseBiome + " · ")
                    .append(tr(modified ? "library.draft" : "library.local"));
            if (loaded != null) text.append(" · ").append(tr(comparison(p))).append("\n").append(tr("registry.note"));
            return text;
        }
        @Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
            if (e.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
            list.setSelected(this);
            if (twice) edit();
            return true;
        }
        @Override public void extractContent(GuiGraphicsExtractor g, int mx, int my, boolean hovered, float delta) {
            int y = getContentY();
            int right = BiomeLibraryScreen.this.width;
            g.fill(11, y, right - 18, y + 18, hovered ? 0x66335A42 : 0x441A3729);
            var icon = p.customSurface ? ClientItemIcons.stack(Identifier.parse(p.topBlock)) : net.minecraft.world.item.ItemStack.EMPTY;
            g.item(icon.isEmpty() ? ClientItemIcons.stack(CustomBiomesSprites.BIOME) : icon, 17, y + 1);
            g.text(font, fit((p.overridesExisting ? "↻ " : "") + p.name, (narrow ? right - 100 : right / 2) - 46),
                    41, y + 5, 0xFFFFFFFF, true);
            if (!narrow) g.text(font, fit(WorldgenCatalog.name(p.baseBiome, false), right / 2 - 110),
                    right / 2 + 5, y + 5, 0xFFBBBBBB, true);
            g.text(font, tr(modified ? "library.draft" : "library.local"), right - 95, y + 5,
                    modified ? 0xFFFFDD88 : 0xFF88EE99, true);
            if (hovered) tooltip(g, getNarration(), mx, my);
        }
    }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
}
