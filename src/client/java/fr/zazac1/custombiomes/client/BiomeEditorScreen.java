package fr.zazac1.custombiomes.client;

import fr.zazac1.custombiomes.BiomeProject;
import fr.zazac1.custombiomes.CustomBiomesMod;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Recipe-style palette + property editor. Saves local blueprints, never mutates a world. */
public final class BiomeEditorScreen extends Screen {
    enum Tab { GENERAL, SURFACE, DECORATION, APPEARANCE, PLACEMENT }
    enum Layer { TOP, UNDER, UNDERWATER }
    private static final String[] TAB_KEYS = {"custombiomes.editor.tab.general", "custombiomes.editor.tab.surface",
            "custombiomes.editor.tab.decoration", "custombiomes.editor.tab.appearance", "custombiomes.editor.tab.placement"};
    static final String[] STEP_KEYS = {"custombiomes.editor.step.raw", "custombiomes.editor.step.lakes",
            "custombiomes.editor.step.local", "custombiomes.editor.step.underground_structures", "custombiomes.editor.step.surface_structures",
            "custombiomes.editor.step.strongholds", "custombiomes.editor.step.ores", "custombiomes.editor.step.underground",
            "custombiomes.editor.step.springs", "custombiomes.editor.step.vegetation", "custombiomes.editor.step.top"};
    private final HomeScreen home;
    private final Screen parent;
    private final EditorTarget target;
    private BiomeProject draft;
    private final WorldgenCatalog catalog;
    private final String initial;
    private final Map<Tab, Double> scroll = new EnumMap<>(Tab.class);
    private final Map<BiomePalette.Kind, String> queries = new EnumMap<>(BiomePalette.Kind.class);
    private final Map<String, EditBox> fields = new HashMap<>();
    private Tab tab = Tab.GENERAL;
    private Layer activeLayer = Layer.TOP;
    private EditorFormList form;
    private Button save;
    private int featureStep = 9;
    private boolean wide;
    private int rightX;
    private int rightWidth;
    private String status = "";
    private String newBiomeId;
    private final boolean editing;

    public BiomeEditorScreen(HomeScreen home, Screen parent, BiomeProject existing) {
        this(home, parent, existing, false);
    }

    BiomeEditorScreen(HomeScreen home, Screen parent, BiomeProject existing, boolean unsavedCopy) {
        super(Component.translatable(existing == null || unsavedCopy ? "custombiomes.editor.create" : "custombiomes.editor.edit"));
        this.home = home;
        editing = existing != null && !unsavedCopy;
        this.parent = parent;
        this.target = home.target();
        catalog = new WorldgenCatalog(target);
        draft = existing == null ? new BiomeProject() : existing.copy();
        if (existing == null) {
            draft.name = Component.translatable("custombiomes.editor.default_name").getString();
            try { catalog.applyBase(draft, draft.baseBiome); }
            catch (RuntimeException error) { CustomBiomesMod.LOGGER.error("Cannot load the base biome", error); }
        }
        initial = unsavedCopy ? "" : draft.fingerprint();
        newBiomeId = draft.overridesExisting ? "custombiomes:biome_" + java.util.UUID.randomUUID().toString().substring(0, 8) : draft.id;
    }

    @Override protected void init() {
        double previousScroll = form == null ? scroll.getOrDefault(tab, 0D) : form.scrollAmount();
        previousError = null;
        preview = null;
        fields.clear();
        wide = width >= 540;
        int leftWidth = wide ? Math.min(228, (width - 36) * 36 / 100) : 0;
        rightX = wide ? leftWidth + 24 : 12;
        rightWidth = width - rightX - 12;
        addRenderableOnly((graphics, mouseX, mouseY, delta) -> {
            graphics.fill(0, 0, width, height, 0x990B1017);
            graphics.centeredText(font, fit(title.getString() + " · " + home.subtitle().getString(), width - 84),
                    width / 2, 10, 0xFFFFDD88);
            CustomBiomesSprites.draw(graphics, CustomBiomesSprites.BIOME, 12, 6, 16);
            ScreenStyle.panel(graphics, rightX, 32, rightWidth, height - 90);
            if (wide) ScreenStyle.panel(graphics, 12, 32, leftWidth, height - 90);
        });
        addRenderableWidget(Button.builder(Component.literal("?"), b -> minecraft.gui.setScreen(new BiomeHelpScreen(this)))
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("custombiomes.help.title")))
                .createNarration(n -> Component.translatable("custombiomes.help.title"))
                .bounds(width - 32, 4, 20, 20).build());
        if (wide && tab == Tab.APPEARANCE) {
            var samples = addRenderableWidget(new EditorFormList(minecraft, 14, 38, leftWidth - 4, height - 102));
            BiomeReviewScreen.colors(samples, this::colorPreview);
        } else if (wide) addPalette(leftWidth);
        int tabWidth = (rightWidth - 12) / 5;
        for (Tab value : Tab.values()) {
            Button button = addRenderableWidget(Button.builder(Component.translatable(TAB_KEYS[value.ordinal()]), ignored -> switchTab(value))
                    .bounds(rightX + 6 + value.ordinal() * tabWidth, 38, tabWidth - 2, 20).build());
            if (value == tab) {
                button.setMessage(Component.translatable(TAB_KEYS[value.ordinal()]).withStyle(net.minecraft.ChatFormatting.AQUA));
                int tabX = rightX + 6 + value.ordinal() * tabWidth;
                addRenderableOnly((graphics, mouseX, mouseY, delta) -> {
                    graphics.nextStratum();
                    graphics.outline(tabX, 38, tabWidth - 2, 20, 0xFF78C8FF);
                });
            }
        }
        form = addRenderableWidget(new EditorFormList(minecraft, rightX + 2, 64, rightWidth - 4, height - 124));
        switch (tab) {
            case GENERAL -> general();
            case SURFACE -> surface();
            case DECORATION -> decoration();
            case APPEARANCE -> appearance();
            case PLACEMENT -> placement();
        }
        form.setScrollAmount(previousScroll);
        int half = Math.min(202, (width - 20) / 2);
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.button.back"), button -> onClose())
                .bounds(width / 2 - half - 2, height - 26, half, 20).build());
        save = addRenderableWidget(Button.builder(Component.translatable("custombiomes.editor.check"), button -> review())
                .bounds(width / 2 + 2, height - 26, half, 20).build());
        addRenderableOnly((graphics, mouseX, mouseY, delta) -> {
            String error = validation();
            Component message = !status.isEmpty() ? Component.translatable(status) : !error.isEmpty()
                    ? Component.translatable(error) : Component.translatable("custombiomes.editor.local_only");
            graphics.centeredText(font, fit(message.getString(), width - 24), width / 2, height - 44,
                    !status.isEmpty() || !error.isEmpty() ? 0xFFFFAA77 : 0xFF88EE99);
        });
        refreshValidation();
    }

    private com.google.gson.JsonObject preview;
    private com.google.gson.JsonObject colorPreview() {
        if (preview == null) {
            if (draft.hasBase() && BiomeProject.finiteFloat(draft.temperature) && BiomeProject.finiteFloat(draft.downfall))
                preview = draft.biomeJson();
            else {
                preview = new com.google.gson.JsonObject();
                preview.add("attributes", new com.google.gson.JsonObject());
                preview.add("effects", new com.google.gson.JsonObject());
            }
        }
        return preview;
    }

    private void switchTab(Tab value) {
        scroll.put(tab, form.scrollAmount());
        tab = value;
        form = null;
        status = "";
        rebuildWidgets();
    }

    private BiomePalette.Kind kind() {
        return tab == Tab.SURFACE ? BiomePalette.Kind.BLOCKS : tab == Tab.DECORATION
                ? BiomePalette.Kind.FEATURES : BiomePalette.Kind.BIOMES;
    }

    private void addPalette(int leftWidth) {
        BiomePalette.Kind kind = kind();
        String titleKey = kind == BiomePalette.Kind.BLOCKS ? "custombiomes.editor.palette.blocks"
                : kind == BiomePalette.Kind.FEATURES ? "custombiomes.editor.palette.features" : "custombiomes.editor.palette.biomes";
        addRenderableOnly((graphics, x, y, delta) -> graphics.text(font, Component.translatable(titleKey), 18, 40, 0xFFE4CC72, true));
        BiomePalette palette = new BiomePalette(minecraft, 14, 88, leftWidth - 4, height - 150, kind, this::paletteSelected,
                catalog, tab == Tab.PLACEMENT ? catalog.dimensionBiomes(draft.dimension) : null);
        EditBox search = new EditBox(font, 18, 60, leftWidth - 12, 20, Component.translatable("custombiomes.editor.search"));
        search.setHint(Component.translatable("custombiomes.editor.search"));
        search.setValue(queries.getOrDefault(kind, ""));
        search.setResponder(value -> { queries.put(kind, value); palette.filter(value); });
        addRenderableWidget(search);
        if (tab == Tab.GENERAL) search.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                Component.translatable("custombiomes.editor.base_warning")));
        addRenderableWidget(palette);
        palette.filter(search.getValue());
    }

    private void paletteSelected(String id) {
        status = "";
        if (tab == Tab.SURFACE) {
            draft.customSurface = true;
            switch (activeLayer) {
                case TOP -> draft.topBlock = id;
                case UNDER -> draft.underBlock = id;
                case UNDERWATER -> draft.underwaterBlock = id;
            }
        } else if (tab == Tab.DECORATION) {
            if (draft.containsFeature(id)) { status = "custombiomes.editor.feature_duplicate"; return; }
            draft.addedFeatures.add(new BiomeProject.Feature(id, featureStep));
        } else if (tab == Tab.PLACEMENT) draft.replacementBiome = id;
        else {
            try { catalog.applyBase(draft, id); }
            catch (RuntimeException error) { status = "custombiomes.editor.error.base"; }
        }
        rebuildWidgets();
    }

    private void picker(BiomePalette.Kind kind, java.util.function.Consumer<String> selected) {
        minecraft.gui.setScreen(new BiomePaletteScreen(this, kind, id -> {
            try { status = ""; selected.accept(id); }
            catch (RuntimeException error) { status = "custombiomes.editor.error.base"; }
        }, catalog, tab == Tab.PLACEMENT && kind == BiomePalette.Kind.BIOMES ? catalog.dimensionBiomes(draft.dimension) : null));
    }

    private void field(String key, String value, java.util.function.Consumer<String> setter, String hint) {
        EditBox box = form.text(key, value, text -> { setter.accept(text); preview = null; status = ""; refreshValidation(); }, hint);
        fields.put(key, box);
    }

    private Component yesNo(boolean enabled) { return Component.translatable(enabled ? "options.on" : "options.off"); }

    private void general() {
        form.action("custombiomes.editor.operation", Component.translatable(draft.overridesExisting
                ? "custombiomes.editor.operation.replace" : "custombiomes.editor.operation.create"), this::toggleOperation,
                "custombiomes.editor.operation_hint");
        field("custombiomes.editor.name", draft.name, value -> draft.name = value, null);
        field("custombiomes.editor.id", draft.id, value -> draft.id = value, "custombiomes.editor.id_hint");
        fields.get("custombiomes.editor.id").setEditable(!draft.overridesExisting);
        form.action("custombiomes.editor.base", Component.literal(WorldgenCatalog.name(draft.baseBiome, false)),
                () -> picker(BiomePalette.Kind.BIOMES, id -> catalog.applyBase(draft, id)), "custombiomes.editor.base_hint");
        form.note(Component.translatable(catalog.statusKey(), catalog.biomes().size(), catalog.dimensions().size()));
        if (catalog.unreadable() > 0) form.note(Component.translatable("custombiomes.discovery.unreadable", catalog.unreadable()));
        field("custombiomes.editor.temperature", draft.temperature, value -> draft.temperature = value, "custombiomes.editor.temperature_hint");
        field("custombiomes.editor.downfall", draft.downfall, value -> draft.downfall = value, "custombiomes.editor.downfall_hint");
        form.action("custombiomes.editor.precipitation", yesNo(draft.precipitation), () -> {
            draft.precipitation = !draft.precipitation; rebuildWidgets();
        }, "custombiomes.editor.precipitation_hint");
        form.note(Component.translatable("custombiomes.editor.base_preserved"));
        form.action(null, Component.translatable("custombiomes.editor.restore_original"), () ->
                minecraft.gui.setScreen(new BiomeResetScreen(this, this::resetOriginal)), "custombiomes.editor.restore_hint");
    }

    private void toggleOperation() {
        if (!draft.overridesExisting) newBiomeId = draft.id;
        draft.overridesExisting = !draft.overridesExisting;
        draft.id = draft.overridesExisting ? draft.baseBiome : newBiomeId;
        status = "";
        rebuildWidgets();
    }

    private void resetOriginal() {
        try {
            // Work on a copy: an unavailable/ambiguous template must leave the current draft intact.
            BiomeProject restored = draft.copy();
            catalog.applyBase(restored, restored.baseBiome);
            restored.resetBiomeSettings();
            draft = restored;
            status = "custombiomes.editor.original_restored";
        } catch (RuntimeException error) {
            status = "custombiomes.editor.error.base";
            CustomBiomesMod.LOGGER.error("Cannot restore the detected biome definition into the draft", error);
        }
    }

    private void surface() {
        form.action("custombiomes.editor.custom_surface", yesNo(draft.customSurface), () -> {
            draft.customSurface = !draft.customSurface; rebuildWidgets();
        }, "custombiomes.editor.surface_hint");
        form.note(Component.translatable("custombiomes.editor.preview_schematic"));
        surfacePreview();
        blockField("custombiomes.editor.top_block", Layer.TOP, draft.topBlock);
        blockField("custombiomes.editor.under_block", Layer.UNDER, draft.underBlock);
        blockField("custombiomes.editor.underwater_block", Layer.UNDERWATER, draft.underwaterBlock);
        field("custombiomes.editor.soil_depth", draft.soilDepth, value -> draft.soilDepth = value, "custombiomes.editor.soil_depth_hint");
    }

    private void surfacePreview() {
        Map<String, net.minecraft.world.item.ItemStack> icons = new HashMap<>();
        for (String id : java.util.List.of(draft.topBlock, draft.underBlock, "minecraft:stone")) {
            var block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id));
            icons.put(id, ClientItemIcons.stack(BuiltInRegistries.ITEM.getKey(block.asItem())));
        }
        form.drawing(88, context -> {
            if (!draft.customSurface) {
                context.graphics().text(font, Component.translatable("custombiomes.editor.surface_inherited"),
                        context.x() + 2, context.y() + 8, ScreenStyle.MUTED, false);
                return;
            }
            for (int row = 0; row < 4; row++) {
                String blockId = row == 0 ? draft.topBlock : row < 3 ? draft.underBlock : "minecraft:stone";
                for (int col = 0; col < Math.min(12, context.width() / 18); col++) {
                    context.graphics().item(icons.get(blockId), context.x() + col * 18, context.y() + row * 18);
                }
            }
            context.graphics().text(font, Component.translatable("custombiomes.editor.preview_depth", draft.soilDepth),
                    context.x(), context.y() + 74, ScreenStyle.MUTED, false);
        });
    }

    private void blockField(String key, Layer layer, String id) {
        Component label = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id)).getName();
        if (activeLayer == layer) label = label.copy().withStyle(net.minecraft.ChatFormatting.AQUA);
        form.action(key, label, () -> {
            activeLayer = layer;
            picker(BiomePalette.Kind.BLOCKS, block -> {
                draft.customSurface = true;
                switch (layer) {
                    case TOP -> draft.topBlock = block;
                    case UNDER -> draft.underBlock = block;
                    case UNDERWATER -> draft.underwaterBlock = block;
                }
            });
        }, "custombiomes.editor.choose_block");
    }

    private void decoration() {
        form.action("custombiomes.editor.inherit_features", yesNo(draft.inheritFeatures), () -> {
            draft.inheritFeatures = !draft.inheritFeatures; rebuildWidgets();
        }, "custombiomes.editor.features_hint");
        form.action("custombiomes.editor.feature_step", Component.translatable(STEP_KEYS[featureStep]), () -> {
            featureStep = (featureStep + 1) % STEP_KEYS.length; rebuildWidgets();
        }, "custombiomes.editor.feature_step_hint");
        form.action(null, Component.translatable("custombiomes.editor.add_feature"),
                () -> picker(BiomePalette.Kind.FEATURES, this::paletteSelected), null);
        form.note(Component.translatable("custombiomes.editor.features_count", inheritedFeatureCount(), draft.addedFeatures.size()));
        for (BiomeProject.Feature feature : java.util.List.copyOf(draft.addedFeatures)) {
            form.action(null, Component.literal("× " + feature.id()), () -> {
                draft.addedFeatures.remove(feature); rebuildWidgets();
            }, "custombiomes.editor.remove_feature");
        }
        form.note(Component.translatable("custombiomes.editor.features_cost"));
    }

    private int inheritedFeatureCount() {
        if (!draft.hasBase() || !draft.inheritFeatures) return 0;
        int count = 0;
        for (var step : draft.baseData.getAsJsonArray("features")) count += step.getAsJsonArray().size();
        return count;
    }

    private void appearance() {
        field("custombiomes.editor.water_color", draft.waterColor, value -> draft.waterColor = value, "custombiomes.editor.color_hint");
        field("custombiomes.editor.sky_color", draft.skyColor, value -> draft.skyColor = value, "custombiomes.editor.optional_color_hint");
        field("custombiomes.editor.fog_color", draft.fogColor, value -> draft.fogColor = value, "custombiomes.editor.optional_color_hint");
        field("custombiomes.editor.grass_color", draft.grassColor, value -> draft.grassColor = value, "custombiomes.editor.optional_color_hint");
        field("custombiomes.editor.foliage_color", draft.foliageColor, value -> draft.foliageColor = value, "custombiomes.editor.optional_color_hint");
        form.drawing(28, context -> {
            String[] colors = {draft.waterColor, draft.skyColor, draft.fogColor, draft.grassColor, draft.foliageColor};
            for (int i = 0; i < colors.length; i++) {
                int color = BiomeProject.color(colors[i], false) ? 0xFF000000 | Integer.parseInt(colors[i].substring(1), 16) : 0xFF555555;
                context.graphics().fill(context.x() + i * 26, context.y() + 4, context.x() + i * 26 + 22, context.y() + 22, color);
            }
        });
        form.note(Component.translatable("custombiomes.editor.atmosphere_inherited"));
    }

    private void placement() {
        form.note(Component.translatable(catalog.statusKey(), catalog.biomes().size(), catalog.dimensions().size()));
        var dimensionButton = form.action("custombiomes.editor.dimension", Component.literal(draft.dimension), () -> {
            picker(BiomePalette.Kind.DIMENSIONS, id -> draft.dimension = id);
        }, null);
        var dimension = catalog.dimension(draft.dimension);
        if (dimension != null) {
            dimensionButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(
                    "custombiomes.discovery.source", dimension.generator(), dimension.source())));
            if (catalog.live() && !dimension.source().equals("unknown")) form.note(Component.translatable("custombiomes.discovery.possible", dimension.biomes().size()));
            if (dimension.source().equals("unknown")) form.note(Component.translatable("custombiomes.discovery.source_unavailable"));
        } else form.note(Component.translatable("custombiomes.discovery.unknown_dimension"));
        form.action("custombiomes.editor.placement_mode", Component.translatable("custombiomes.distribution.mode." + draft.placement), () -> {
            var modes = java.util.List.of("replace", "single", "climate", "checkerboard");
            draft.placement = modes.get((modes.indexOf(draft.placement) + 1) % modes.size()); rebuildWidgets();
        }, "custombiomes.editor.placement_hint");
        if (draft.placement.equals("replace") || draft.placement.equals("checkerboard")) form.action(draft.placement.equals("checkerboard")
                        ? "custombiomes.distribution.alternate" : "custombiomes.editor.replacement", Component.literal(
                        WorldgenCatalog.name(draft.replacementBiome, false)),
                () -> picker(BiomePalette.Kind.BIOMES, id -> draft.replacementBiome = id), null);
        form.note(Component.translatable("custombiomes.distribution.hint." + draft.placement));
        if (draft.placement.equals("replace") && catalog.live() && dimension != null && !dimension.source().equals("unknown") && !dimension.biomes().contains(draft.replacementBiome))
            form.note(Component.translatable("custombiomes.distribution.absent_biome"));
        if (draft.placement.equals("climate")) {
            if (dimension != null && !dimension.source().equals("minecraft:multi_noise"))
                form.note(Component.translatable("custombiomes.distribution.not_multi_noise"));
            for (int i = 0; i < fr.zazac1.custombiomes.BiomeDistribution.AXES.size(); i++) {
                final int axis = i;
                String key = "custombiomes.distribution." + fr.zazac1.custombiomes.BiomeDistribution.AXES.get(i);
                var range = form.range(key, draft.distribution.minimum.get(i), draft.distribution.maximum.get(i),
                        value -> { draft.distribution.minimum.set(axis, value); status = ""; refreshValidation(); },
                        value -> { draft.distribution.maximum.set(axis, value); status = ""; refreshValidation(); });
                fields.put(key + ".min", range.getFirst()); fields.put(key + ".max", range.getLast());
            }
            field("custombiomes.distribution.offset", draft.distribution.offset, value -> draft.distribution.offset = value, "custombiomes.distribution.offset_hint");
        } else if (draft.placement.equals("checkerboard")) {
            field("custombiomes.distribution.scale", draft.distribution.checkerboardScale, value -> draft.distribution.checkerboardScale = value, "custombiomes.distribution.scale_hint");
        }
        form.note(Component.translatable("custombiomes.editor.terrain_inherited"));
        form.note(Component.translatable("custombiomes.editor.new_chunks_only"));
    }

    private String validation() { return ProjectValidation.validate(draft, catalog); }

    private String previousError;
    private void refreshValidation() {
        if (save == null) return;
        String error = validation();
        form.invalid = error.equals("custombiomes.editor.error.id") || error.equals("custombiomes.editor.error.exists")
                || status.equals("custombiomes.library.duplicate_id") ? fields.get("custombiomes.editor.id") : null;
        save.active = error.isEmpty();
        if (!error.equals(previousError)) {
            previousError = error;
            save.setTooltip(error.isEmpty() ? null : net.minecraft.client.gui.components.Tooltip.create(Component.translatable(error)));
        }
    }
    @Override public void tick() { super.tick(); refreshValidation(); }

    private void review() {
        if (!validation().isEmpty()) return;
        try {
            if (home.library().projects().stream().anyMatch(p -> !p.projectKey.equals(draft.projectKey) && p.id.equals(draft.id))) {
                status = "custombiomes.library.duplicate_id";
                if (tab != Tab.GENERAL) {
                    switchTab(Tab.GENERAL);
                    status = "custombiomes.library.duplicate_id";
                }
                return;
            }
            minecraft.gui.setScreen(new BiomeReviewScreen(this, draft, draft.checkedDefinition(), editing, this::saveProject));
        } catch (java.io.IOException | RuntimeException e) {
            status = "custombiomes.editor.error.save";
            CustomBiomesMod.LOGGER.warn("Cannot inspect project", e);
        }
    }

    private void saveProject() {
        minecraft.gui.setScreen(this);
        if (!validation().isEmpty()) return;
        try {
            LibrarySession session = home.library();
            if (session.projects().stream().anyMatch(p -> !p.projectKey.equals(draft.projectKey) && p.id.equals(draft.id))) {
                status = "custombiomes.library.duplicate_id";
                return;
            }
            session.stage(draft);
            BiomeLibraryScreen library = parent instanceof BiomeLibraryScreen existing ? existing : new BiomeLibraryScreen(home);
            library.select(draft.projectKey);
            minecraft.gui.setScreen(library);
        } catch (java.io.IOException | RuntimeException error) {
            status = "custombiomes.editor.error.save";
            CustomBiomesMod.LOGGER.error("Cannot save local biome project; keeping the draft open", error);
        }
    }

    private String fit(String text, int limit) {
        return font.width(text) <= limit ? text : font.plainSubstrByWidth(text, Math.max(0, limit - font.width("…"))) + "…";
    }

    @Override public void onClose() {
        minecraft.gui.setScreen(draft.fingerprint().equals(initial) ? parent : new DraftDiscardScreen(this, parent));
    }
}
