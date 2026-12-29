package fr.zazac1.custombiomes.client;

import com.mojang.blaze3d.platform.NativeImage;
import fr.zazac1.custombiomes.CustomBiomesMod;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

/** Custom Recipe-style world picker using native scrolling, focus and narration. */
public final class WorldTargetSelectScreen extends Screen {
    private final HomeScreen parent;
    private CompletableFuture<LocalWorldCatalog.Result> scan;
    private List<LocalWorldCatalog.World> worlds = List.of();
    private final Map<String, Identifier> icons = new HashMap<>();
    private final Set<String> attemptedIcons = new HashSet<>();
    private EditBox search;
    private WorldList list;
    private boolean loaded;
    private boolean failed;
    private String query = "";

    public WorldTargetSelectScreen(HomeScreen parent) {
        super(Component.translatable("custombiomes.worlds.title"));
        if (parent.targetLocked()) throw new IllegalArgumentException("The active world target is locked");
        this.parent = parent;
    }

    @Override protected void init() {
        int listWidth = Math.min(336, width - 16);
        int left = (width - listWidth) / 2;
        double scroll = list == null ? 0 : list.scrollAmount();
        addRenderableOnly((graphics, mouseX, mouseY, delta) ->
                graphics.centeredText(font, title, width / 2, 8, ScreenStyle.TEXT));
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.target.global"),
                        button -> parent.selectTarget(EditorTarget.GLOBAL))
                .tooltip(Tooltip.create(Component.translatable("custombiomes.target.global_hint")))
                .bounds(width / 2 - 110, 26, 220, 20).build());
        int searchWidth = Math.min(200, width - 144);
        search = new EditBox(font, (width - searchWidth) / 2, 52, searchWidth, 18,
                Component.translatable("custombiomes.worlds.search"));
        search.setHint(Component.translatable("custombiomes.worlds.search"));
        search.setMaxLength(128);
        search.setValue(query);
        search.setResponder(value -> { query = value; filterWorlds(); });
        addRenderableWidget(search);
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.worlds.refresh"),
                        button -> startScan())
                .createNarration(n -> Component.translatable("custombiomes.worlds.refresh"))
                .tooltip(Tooltip.create(Component.translatable("custombiomes.worlds.refresh")))
                .bounds(search.getRight() + 4, 52, 64, 18).build());
        // Native entry content starts at +4, the selected outline at +2. Clip before
        // the next outline and leave at least six pixels above the Back button.
        int rows = Math.max(1, (height - 78 - 34 - 2) / 42);
        list = addRenderableWidget(new WorldList(minecraft, listWidth, rows * 42 + 2, 78));
        list.setX(left);
        filterWorlds();
        list.setScrollAmount(scroll);
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.button.back"), button -> onClose())
                .bounds(width / 2 - 55, height - 28, 110, 20).build());
        if (scan == null) startScan();
    }

    private void select(EditorTarget target) {
        parent.selectTarget(target, worlds.stream().map(LocalWorldCatalog.World::target)
                .anyMatch(other -> !other.id().equals(target.id()) && other.name().equalsIgnoreCase(target.name())));
    }

    private void startScan() {
        if (scan != null && !scan.isDone()) scan.cancel(true);
        loaded = false;
        failed = false;
        worlds = List.of();
        filterWorlds();
        var saves = minecraft.getLevelSource().getBaseDir();
        scan = CompletableFuture.supplyAsync(() -> LocalWorldCatalog.scan(saves), Util.ioPool());
    }

    @Override public void tick() {
        super.tick();
        if (loaded || scan == null || !scan.isDone()) return;
        try {
            var result = scan.join();
            worlds = result.worlds();
            failed = result.failed();
        } catch (RuntimeException error) {
            failed = true;
            CustomBiomesMod.LOGGER.warn("Cannot finish local world scan", error);
        }
        loaded = true;
        filterWorlds();
    }

    private void filterWorlds() {
        if (list == null) return;
        String filter = query.strip().toLowerCase(Locale.ROOT);
        list.replaceEntries(worlds.stream().filter(world ->
                world.target().name().toLowerCase(Locale.ROOT).contains(filter)
                        || world.directory().getFileName().toString().toLowerCase(Locale.ROOT).contains(filter))
                .map(WorldEntry::new).toList());
        list.setScrollAmount(0);
        for (WorldEntry entry : list.children()) {
            if (entry.world.target().id().equals(parent.target().id())) {
                list.setSelected(entry);
                break;
            }
        }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fillGradient(0, 0, width, height, 0xC0101010, 0xD0101010);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        if (list.children().isEmpty()) {
            String key = !loaded ? "custombiomes.worlds.loading" : failed ? "custombiomes.worlds.load_failed"
                    : query.isBlank() ? "custombiomes.worlds.empty" : "custombiomes.worlds.no_results";
            graphics.centeredText(font, Component.translatable(key), width / 2, 90,
                    failed ? 0xFFFF5555 : ScreenStyle.MUTED);
        }
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }

    @Override public void removed() {
        if (scan != null && !scan.isDone()) {
            scan.cancel(true);
            scan = null;
        }
        for (Identifier icon : icons.values()) minecraft.getTextureManager().release(icon);
        icons.clear();
        attemptedIcons.clear();
        super.removed();
    }

    private Identifier icon(LocalWorldCatalog.World world) {
        String id = world.target().id();
        if (!attemptedIcons.add(id)) return icons.getOrDefault(id, CustomBiomesSprites.GLOBE);
        var file = world.directory().resolve("icon.png");
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > 1024 * 1024) return CustomBiomesSprites.GLOBE;
            try (var input = Files.newInputStream(file)) {
                NativeImage image = NativeImage.read(input);
                if (image.getWidth() != 64 || image.getHeight() != 64) {
                    image.close();
                    return CustomBiomesSprites.GLOBE;
                }
                Identifier texture = CustomBiomesMod.id("dynamic/worlds/" + id);
                minecraft.getTextureManager().register(texture, new DynamicTexture(() -> "Custom Biomes world icon", image));
                icons.put(id, texture);
                return texture;
            }
        } catch (IOException | RuntimeException ignored) {
            return CustomBiomesSprites.GLOBE;
        }
    }

    private String fit(String text, int limit) {
        return font.width(text) <= limit ? text : font.plainSubstrByWidth(text, Math.max(0, limit - font.width("…"))) + "…";
    }

    private final class WorldList extends ObjectSelectionList<WorldEntry> {
        WorldList(Minecraft client, int listWidth, int listHeight, int top) {
            super(client, listWidth, listHeight, top, 42);
            centerListVertically = false;
        }

        @Override public int getRowWidth() { return getWidth() - 12; }
        @Override protected int scrollBarX() { return getRight() - 6; }
        @Override protected void extractListBackground(GuiGraphicsExtractor graphics) {
            if (!children().isEmpty()) ScreenStyle.panel(graphics, getX(), getY(), getWidth(), getHeight());
        }
        @Override protected void extractListSeparators(GuiGraphicsExtractor graphics) {}
        @Override public boolean keyPressed(KeyEvent event) {
            if (event.isConfirmation() && getSelected() != null) {
                select(getSelected().world.target());
                return true;
            }
            return super.keyPressed(event);
        }
    }

    private final class WorldEntry extends ObjectSelectionList.Entry<WorldEntry> {
        private final LocalWorldCatalog.World world;
        private final String details;
        private final String folderAndDate;

        WorldEntry(LocalWorldCatalog.World world) {
            this.world = world;
            String date = "";
            if (world.lastPlayed() > 0) {
                var locale = Locale.forLanguageTag(minecraft.options.languageCode.replace('_', '-'));
                date = " · " + DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale)
                        .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(world.lastPlayed()));
            }
            folderAndDate = world.directory().getFileName() + date;
            String mode = switch (world.gameType()) {
                case 1 -> "custombiomes.world.mode.creative";
                case 2 -> "custombiomes.world.mode.adventure";
                case 3 -> "custombiomes.world.mode.spectator";
                default -> "custombiomes.world.mode.survival";
            };
            details = !world.readable() ? Component.translatable("custombiomes.worlds.unreadable").getString()
                    : Component.translatable(world.hardcore() ? "custombiomes.world.mode.hardcore" : mode).getString()
                    + (world.commands() ? " · " + Component.translatable("custombiomes.world.commands").getString() : "")
                    + " · " + (world.version().isEmpty()
                    ? Component.translatable("custombiomes.world.unknown_version").getString() : world.version());
        }

        @Override public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float delta) {
            int x = getContentX();
            int y = getContentY();
            int w = getContentWidth();
            graphics.fill(x, y, x + w, y + 38, hovered ? 0x77335A42 : 0x66101010);
            graphics.outline(x, y, w, 38, hovered || list.getSelected() == this ? 0xFFFFFFFF : 0xFF505050);
            Identifier texture = icon(world);
            if (texture.equals(CustomBiomesSprites.GLOBE)) {
                CustomBiomesSprites.draw(graphics, CustomBiomesSprites.BIOME, x + 11, y + 11, 16);
            } else CustomBiomesSprites.draw(graphics, texture, x + 3, y + 3, 32);
            graphics.text(font, fit(world.target().name(), w - 46), x + 42, y + 2, ScreenStyle.TEXT, true);
            graphics.text(font, fit(folderAndDate, w - 46), x + 42, y + 14, ScreenStyle.MUTED, false);
            graphics.text(font, fit(details, w - 46), x + 42, y + 26, ScreenStyle.MUTED, false);
            if ((hovered || (list.isFocused() && list.getSelected() == this))
                    && (font.width(world.target().name()) > w - 46 || font.width(folderAndDate) > w - 46
                    || font.width(details) > w - 46)) {
                graphics.setTooltipForNextFrame(font.split(getNarration(), Math.min(280, width - 32)),
                        hovered ? mouseX : x + 42, hovered ? mouseY : y + 16);
            }
        }

        @Override public Component getNarration() {
            return Component.literal(world.target().name() + ". " + folderAndDate + ". " + details);
        }

        @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return false;
            select(world.target());
            return true;
        }
    }
}
