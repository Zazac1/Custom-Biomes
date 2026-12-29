package fr.zazac1.custombiomes.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import fr.zazac1.custombiomes.mixin.client.MinecraftServerAccessor;

/** Custom Recipe-style home. The target stays local even when a companion is installed. */
public final class HomeScreen extends Screen {
    private final Screen parent;
    private final boolean targetLocked;
    private EditorTarget target;
    private boolean preferenceSaveFailed;
    private boolean ambiguous;
    private LibrarySession library;
    LibrarySession library() throws java.io.IOException {
        if (library == null) library = new LibrarySession(target);
        return library;
    }
    boolean dirty() { return library != null && library.dirty(); }
    private void guard(Runnable leave) {
        if (dirty()) minecraft.gui.setScreen(new SaveChangesScreen(this, library, leave));
        else leave.run();
    }

    public HomeScreen(Screen parent) {
        this(parent, EditorPreferences.get().selectedTarget(), false);
    }

    private HomeScreen(Screen parent, EditorTarget target, boolean targetLocked) {
        super(Component.translatable("custombiomes.title"));
        this.parent = parent;
        this.target = target;
        this.targetLocked = targetLocked;
        var prefs = EditorPreferences.get();
        ambiguous = prefs.selected_world_ambiguous && prefs.selected_world_id.equals(target.id());
    }

    static HomeScreen demoBackdrop(Screen parent) {
        return new HomeScreen(parent, EditorTarget.GLOBAL, false);
    }

    public static HomeScreen fromPauseMenu(Screen parent) {
        var client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (server == null) throw new IllegalStateException("No local world is loaded");
        String levelId = ((MinecraftServerAccessor) server).custombiomes$storageSource().getLevelId();
        return new HomeScreen(parent, EditorTarget.world(client.getLevelSource().getLevelPath(levelId),
                server.getWorldData().getLevelName()), true);
    }

    public EditorTarget target() { return target; }
    public boolean targetLocked() { return targetLocked; }

    public static HomeScreen fromPartner(Screen parent, EditorTarget target, boolean locked) {
        return new HomeScreen(parent, target.forLink(locked), locked);
    }

    void selectTarget(EditorTarget selected) { selectTarget(selected, false); }

    void selectTarget(EditorTarget selected, boolean duplicateName) {
        if (targetLocked) return;
        if (!target.id().equals(selected.id())) {
            if (dirty()) throw new IllegalStateException("Unsaved target change");
            library = null;
        }
        ambiguous = duplicateName;
        target = selected;
        preferenceSaveFailed = !EditorPreferences.get().select(selected, ambiguous);
        minecraft.gui.setScreen(this);
    }

    @Override public void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor graphics,
                                             int mouseX, int mouseY, float delta) {
        graphics.fillGradient(0, 0, width, height, 0xC0101010, 0xD0101010);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    Component subtitle() {
        return target.isGlobal() ? Component.translatable("custombiomes.home.global")
                : ambiguous ? target.description() : target.displayName();
    }

    @Override protected void init() {
        int buttonWidth = Math.min(260, width - 32);
        boolean compact = height < 274;
        int step = 28 + (compact ? 3 : 8);
        int top = height / 2 - (28 + 5 * step) / 2 - (compact ? 6 : 0);
        int x = width / 2 - buttonWidth / 2;
        addRenderableOnly((graphics, mouseX, mouseY, delta) ->
                graphics.centeredText(font, title, width / 2, top - (compact ? 16 : 27), 0xFFFFFFFF));

        Component name = subtitle();
        Button select = homeButton(x, top, buttonWidth, Component.translatable(targetLocked ? "custombiomes.home.current" : "custombiomes.home.select_world"),
                preferenceSaveFailed ? Component.translatable("custombiomes.error.preferences_save")
                        : Component.literal("(").append(name).append(")"), CustomBiomesSprites.GLOBE,
                () -> guard(() -> minecraft.gui.setScreen(new WorldTargetSelectScreen(this))));
        select.active = !targetLocked;
        select.setTooltip(Tooltip.create(target.description().copy().append("\n").append(Component.translatable(targetLocked
                ? "custombiomes.home.current_world_locked" : "custombiomes.home.select_world_hint"))));
        homeButton(x, top + step, buttonWidth, Component.translatable("custombiomes.home.library"),
                null, CustomBiomesSprites.LIBRARY, () -> minecraft.gui.setScreen(new BiomeLibraryScreen(this)));
        boolean available = fr.zazac1.custombiomes.client.integration.PartnerLink.available();
        homeButton(x, top + 2 * step, buttonWidth, Component.translatable(available
                        ? "custombiomes.partner.dimensions" : "custombiomes.home.discover"),
                available ? Component.translatable("custombiomes.home.partner") : null, Identifier.withDefaultNamespace("ender_eye"),
                () -> fr.zazac1.custombiomes.client.integration.PartnerLink.openOrExplain(this))
                .setTooltip(Tooltip.create(Component.translatable("custombiomes.partner.recommended")));
        homeButton(x, top + 3 * step, buttonWidth, Component.translatable("custombiomes.home.create"),
                null, CustomBiomesSprites.CREATE, () -> minecraft.gui.setScreen(new BiomeEditorScreen(this, this, null)));
        homeButton(x, top + 4 * step, buttonWidth, Component.translatable("custombiomes.home.default_biomes"),
                null, CustomBiomesSprites.BIOME, () -> minecraft.gui.setScreen(new WorldgenBrowserScreen(this)));
        int saveY = top + 5 * step;
        String message = library == null ? "" : library.message();
        Button save = homeButton(x, saveY, buttonWidth, Component.translatable("custombiomes.home.save"),
                message.isEmpty() ? (dirty() ? Component.translatable("custombiomes.library.draft") : null)
                        : Component.translatable("custombiomes." + message),
                CustomBiomesSprites.SAVE, () -> { library.save(); rebuildWidgets(); });
        save.active = dirty();
        save.setTooltip(Tooltip.create(Component.translatable("custombiomes.library.scope")));
        int fileWidth = Math.min(100, (buttonWidth - 8) / 2);
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.button.export"),
                        button -> guard(() -> minecraft.gui.setScreen(DatapackExportScreen.library(this))))
                .bounds(width / 2 - fileWidth - 4, saveY + 32, fileWidth, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.button.import"),
                button -> minecraft.gui.setScreen(new ProjectImportScreen(this)))
                .bounds(width / 2 + 4, saveY + 32, fileWidth, 20).build());
        addRenderableWidget(Button.builder(Component.literal("?"), button -> minecraft.gui.setScreen(new BiomeHelpScreen(this)))
                .createNarration(defaultNarration -> Component.translatable("custombiomes.help.title"))
                .tooltip(Tooltip.create(Component.translatable("custombiomes.help.title")))
                .bounds(width - 52, height - 28, 20, 20).build());
        addRenderableWidget(Button.builder(Component.empty(), button -> minecraft.gui.setScreen(new EditorSettingsScreen(this)))
                .createNarration(defaultNarration -> Component.translatable("custombiomes.settings.title"))
                .tooltip(Tooltip.create(Component.translatable("custombiomes.settings.title")))
                .bounds(width - 28, height - 28, 20, 20).build());
        addRenderableOnly((graphics, mouseX, mouseY, delta) -> {
            graphics.nextStratum();
            CustomBiomesSprites.draw(graphics, CustomBiomesSprites.SETTINGS, width - 26, height - 26, 16);
        });
    }

    private Button homeButton(int x, int y, int buttonWidth, Component label,
                              Component subtitle, Identifier icon, Runnable action) {
        Button button = addRenderableWidget(Button.builder(Component.empty(), ignored -> action.run())
                .createNarration(defaultNarration -> subtitle == null ? label.copy() : label.copy().append(". ").append(subtitle))
                .bounds(x, y, buttonWidth, 28).build());
        addRenderableOnly((graphics, mouseX, mouseY, delta) -> {
            graphics.nextStratum();
            int color = button.active ? ScreenStyle.TEXT : icon.equals(CustomBiomesSprites.GLOBE) ? 0xFFBBBBBB : 0xFF777777;
            int labelY = subtitle == null ? y + 10 : y + 4;
            graphics.centeredText(font, fit(label.getString(), buttonWidth - 64), width / 2, labelY, color);
            if (subtitle != null) graphics.centeredText(font,
                    fit(subtitle.getString(), buttonWidth - 64), width / 2, y + 15,
                    preferenceSaveFailed && icon.equals(CustomBiomesSprites.GLOBE) ? 0xFFFF7777 : button.active ? 0xFFB8B8B8 : 0xFFE0E0E0);
            CustomBiomesSprites.draw(graphics, icon, x + (icon.equals(CustomBiomesSprites.GLOBE) ? 11 : 12), y + 6, 16);
        });
        return button;
    }

    private String fit(String text, int limit) {
        return font.width(text) <= limit ? text : font.plainSubstrByWidth(text, limit - font.width("…")) + "…";
    }

    @Override public void onClose() { guard(() -> minecraft.gui.setScreen(parent)); }
}
