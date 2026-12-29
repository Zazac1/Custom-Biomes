package fr.zazac1.custombiomes.client;

import fr.zazac1.custombiomes.BiomeProject;
import fr.zazac1.custombiomes.BiomeDistribution;
import fr.zazac1.custombiomes.PreviewClimate;
import fr.zazac1.custombiomes.CustomBiomesMod;
import fr.zazac1.custombiomes.TerrainPack;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Confirmation only. The saved library project and the selected target are never changed. */
final class PreviewScreen extends Screen {
    private final Screen parent;
    private final BiomeProject plan;
    private final Component problem;
    private String name = "";
    private boolean copy, confirmed, busy;
    private final boolean climate;
    private String seed = Long.toString(PreviewWorld.SEED);
    private int limitIndex;
    private Button mode;
    private Component status;
    private int x, w, top;
    private Button start;

    PreviewScreen(Screen parent, BiomeProject project) {
        super(tr("title"));
        this.parent = parent;
        plan = project.copy();
        climate = plan.placement.equals("climate");
        if (climate) {
            plan.replacementBiome = PreviewClimate.CONTROL;
        } else if (!plan.placement.equals("checkerboard")) {
            plan.placement = "checkerboard";
            plan.replacementBiome = "minecraft:plains";
            plan.distribution.checkerboardScale = "2";
        }
        plan.dimension = "minecraft:overworld";
        problem = validate();
    }

    private Component validate() {
        if (plan.overridesExisting || plan.id.startsWith("minecraft:")) return tr("new_only");
        if (!plan.customSurface) return tr("surface");
        for (String id : List.of(plan.topBlock, plan.underBlock, plan.underwaterBlock))
            if (!TerrainPack.soil(id)) return tr("block", id);
        var issue = ProjectValidation.validate(plan, new WorldgenCatalog(EditorTarget.GLOBAL));
        if (!issue.isEmpty()) return Component.translatable(issue);
        try { plan.checkedDefinition(); }
        catch (IOException | RuntimeException e) { return tr("invalid"); }
        return null;
    }

    private static Component tr(String id, Object... args) {
        return Component.translatable("custombiomes.preview." + id, args);
    }
    private int scale() { return Integer.parseInt(plan.distribution.checkerboardScale); }
    private String limit() { return PreviewClimate.LIMITS.get(limitIndex); }
    private Component grid() { return climate ? tr("limit", limit()) : tr("size", scale(), 16 << scale()); }
    private Component climateIssue() {
        if (!climate) return null;
        if (!PreviewClimate.selectable(plan.distribution, limit())) return tr("penalty", plan.distribution.offset);
        try { Long.parseLong(seed); }
        catch (NumberFormatException e) { return tr("invalid_seed"); }
        return null;
    }
    private PreviewWorld previous() { return PreviewWorld.previous(plan, Long.parseLong(seed), limit()); }
    private void refresh() {
        boolean valid = problem == null && climateIssue() == null;
        mode.active = valid && !confirmed && !busy && previous() != null;
        start.active = valid && validName() && !busy;
    }
    private Component range(int i) {
        return Component.translatable(switch (i) {
                    case 0 -> "custombiomes.editor.temperature";
                    case 1 -> "custombiomes.editor.downfall";
                    default -> "custombiomes.distribution." + BiomeDistribution.AXES.get(i);
                })
                .append(" " + plan.distribution.minimum.get(i) + " … " + plan.distribution.maximum.get(i));
    }
    private String folder() { return "CB-" + name; }

    @Override public Component getNarrationMessage() {
        var context = title.copy();
        if (climate) {
            context.append(". ").append(tr("comparison", plan.distribution.offset, limit())).append(". ").append(tr("seed")).append(" " + seed);
            for (int i = 0; i < 6; i++) context.append(". ").append(range(i));
        }
        if (!name.isEmpty()) context.append(". ").append(copy ? tr("route", previous().folder, folder()) : tr("path", folder()));
        return context.append(". ").append(plan.id).append(". ").append(grid()).append(". ")
                .append(plan.replacementBiome).append(". ").append(layers()).append(". ")
                .append(notice()).append(". ").append(status == null ? "" : status.getString());
    }
    private Component layers() { return tr("layers", plan.topBlock, plan.underBlock, plan.soilDepth, plan.underwaterBlock); }
    private Component notice() {
        if (problem != null) return problem;
        if (climateIssue() != null) return climateIssue();
        if (climate && !copy) return confirmed ? tr("confirm_climate", seed) : tr("explain");
        return copy ? tr("copy_warning") : tr("warning", PreviewWorld.SEED);
    }

    @Override protected void init() {
        top = (height - 240) / 2;
        w = Math.min(412, width - 16);
        x = (width - w) / 2;
        boolean change = !confirmed && !busy;
        addRenderableOnly(this::draw);
        var size = addRenderableWidget(Button.builder(grid(), b -> {
            if (climate) limitIndex = (limitIndex + 1) % PreviewClimate.LIMITS.size();
            else plan.distribution.checkerboardScale = Integer.toString((scale() + 1) % 13);
            copy = false;
            status = null;
            rebuildWidgets();
        }).bounds(x, top + 92, w / 2 - 2, 20).build());
        size.active = change && problem == null;
        size.setTooltip(Tooltip.create(tr(climate ? "limit_hint" : "grid")));
        mode = addRenderableWidget(Button.builder(tr(copy ? "copy" : "fresh"), b -> {
            copy = !copy;
            status = null;
            rebuildWidgets();
        }).bounds(x + w / 2 + 2, top + 92, w / 2 - 2, 20).build());
        mode.setTooltip(Tooltip.create(tr(climate ? "climate_copy" : "mode_hint")));
        var input = new EditBox(font, x + 3, top + 129, climate ? w / 2 - 7 : w - 6, 18, tr("folder"));
        input.setHint(tr("name"));
        input.setMaxLength(32);
        input.setValue(name);
        input.setTooltip(Tooltip.create(tr("format")));
        input.setEditable(change && problem == null);
        addRenderableWidget(input);
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.button.back"), b -> onClose())
                .bounds(x, top + 214, w / 2 - 2, 20).build()).active = !busy;
        start = addRenderableWidget(Button.builder(tr(confirmed ? (copy ? "play_copy" : "play") : "check"), b -> proceed())
                .bounds(x + w / 2 + 2, top + 214, w / 2 - 2, 20).build());
        input.setResponder(value -> {
            name = value;
            status = validName() || value.isEmpty() ? null : tr("format");
            refresh();
        });
        if (climate) {
            var field = new EditBox(font, x + w / 2 + 4, top + 129, w / 2 - 7, 18, tr("seed"));
            field.setMaxLength(64);
            field.setHint(tr("seed"));
            field.setValue(seed);
            field.setEditable(change && !copy && problem == null);
            field.setTooltip(Tooltip.create(tr("invalid_seed")));
            field.setResponder(value -> { seed = value; status = validName() || name.isEmpty() ? null : tr("format"); refresh(); });
            addRenderableWidget(field);
        }
        refresh();
    }

    private boolean validName() { return name.matches("[A-Za-z0-9_-]{1,32}"); }

    private void proceed() {
        if (busy || problem != null || climateIssue() != null || !validName() || minecraft.level != null
                || minecraft.hasSingleplayerServer() || minecraft.isDemo()) return;
        var storage = minecraft.getLevelSource();
        if (!Files.notExists(storage.getLevelPath(folder()), LinkOption.NOFOLLOW_LINKS)) {
            status = tr("exists");
            confirmed = false;
            rebuildWidgets();
            return;
        }
        if (!confirmed) {
            confirmed = true;
            status = tr("ready");
            rebuildWidgets();
            return;
        }
        var preview = new PreviewWorld(name, plan, copy, Long.parseLong(seed), limit());
        String description = title.getString();
        busy = true;
        status = tr("busy");
        rebuildWidgets();
        CompletableFuture.runAsync(() -> {
            try { preview.prepare(storage, description); }
            catch (IOException e) { throw new UncheckedIOException(e); }
        }).whenCompleteAsync((unused, failure) -> {
            busy = confirmed = false;
            status = tr(failure == null ? "load_failed" : "failed");
            if (failure != null) CustomBiomesMod.LOGGER.error("Preview staging failed", failure);
            if (minecraft.gui.screen() != this) return;
            if (failure != null || minecraft.level != null || minecraft.hasSingleplayerServer()) rebuildWidgets();
            else preview.open(minecraft, this);
        }, minecraft);
    }

    private void draw(GuiGraphicsExtractor g, int mx, int my, float delta) {
        g.fill(0, 0, width, height, 0xA0101010);
        g.centeredText(font, title, width / 2, top + 6, 0xFFFFDD88);
        g.fill(x, top + 20, x + w, top + 88, 0xCC141A24);
        g.outline(x, top + 20, w, 68, 0xFF676F80);
        line(g, plan.id, x + 6, 25, w - 12, 0xFFFFFFFF, mx, my);
        var comparison = climate ? tr("comparison", plan.distribution.offset, limit()) : tr("alternate", plan.replacementBiome);
        line(g, comparison.getString(), x + 6, 39, w - 12, 0xFF91C9F0, mx, my);
        if (climate && !confirmed) {
            for (int i = 0; i < 6; i++) {
                line(g, range(i).getString(), x + 6 + (i % 2) * (w / 2), 51 + 12 * (i / 2), w / 2 - 10,
                        0xFFEEEEEE, mx, my);
            }
        } else drawLayers(g, mx, my);
        Component destination = copy ? tr("route", previous().folder, folder()) : tr("path", folder());
        line(g, climate ? tr("name").getString() : destination.getString(), x + 2, 117, climate ? w / 2 - 5 : w - 4, 0xFFFFFFFF, mx, my);
        if (climate) line(g, tr("seed").getString(), x + w / 2 + 4, 117, w / 2 - 6, 0xFFFFFFFF, mx, my);
        int y = top + 153;
        for (var line : font.split(notice(), w - 6)) {
            if (y > top + 187) {
                if (mx >= x && mx <= x + w && my >= top + 150 && my <= top + 197)
                    g.setTooltipForNextFrame(font.split(notice(), w - 24), mx, my);
                break;
            }
            g.text(font, line, x + 3, y, problem != null || climateIssue() != null ? 0xFFFFAA77 : 0xFFFFDD99, true);
            y += 11;
        }
        if (climate && confirmed && !busy) line(g, destination.getString(), x + 3, 200, w - 6, 0xFF99EEAA, mx, my);
        else if (climate && status == null) line(g, destination.getString(), x + 3, 200, w - 6, 0xFFDDDDDD, mx, my);
        else if (status != null) line(g, status.getString(), x + 3, 200, w - 6,
                confirmed ? 0xFF99EEAA : 0xFFFFAA77, mx, my);
    }

    private void drawLayers(GuiGraphicsExtractor g, int mx, int my) {
        var ids = List.of(plan.topBlock, plan.underBlock, plan.underwaterBlock);
        for (int i = 0; i < 3; i++) {
            int left = x + 5 + i * (w - 8) / 3;
            var id = Identifier.parse(ids.get(i));
            g.item(ClientItemIcons.stack(id), left, top + 61);
            var text = tr("layer" + i, plan.soilDepth);
            g.text(font, text, left + 18, top + 55, 0xFFBBBBBB, false);
            Component label = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(id)
                    .map(h -> (Component) h.value().getName()).orElse(Component.literal(id.toString()));
            int limit = (w - 8) / 3 - 22;
            String value = label.getString();
            g.text(font, font.width(value) <= limit ? value : font.plainSubstrByWidth(value, limit - font.width("…")) + "…",
                    left + 18, top + 70, 0xFFFFFFFF, true);
            if (mx >= left && mx < left + (w - 8) / 3 && my >= top + 53 && my < top + 84)
                g.setTooltipForNextFrame(font.split(label.copy().append("\n").append(id.toString()), w - 18), mx, my);
        }
    }

    private void line(GuiGraphicsExtractor g, String value, int left, int dy, int max, int color, int mx, int my) {
        boolean cut = font.width(value) > max;
        g.text(font, cut ? font.plainSubstrByWidth(value, max - font.width("…")) + "…" : value, left, top + dy, color, true);
        if (cut && mx >= left && mx < left + max && my >= top + dy && my < top + dy + 11)
            g.setTooltipForNextFrame(font.split(Component.literal(value), w - 16), mx, my);
    }

    @Override public boolean shouldCloseOnEsc() { return !busy; }
    @Override public void onClose() {
        if (busy) return;
        if (confirmed) { confirmed = false; status = null; rebuildWidgets(); }
        else minecraft.gui.setScreen(parent);
    }
}
