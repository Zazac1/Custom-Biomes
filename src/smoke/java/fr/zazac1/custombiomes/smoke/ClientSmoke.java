package fr.zazac1.custombiomes.smoke;

import com.google.gson.GsonBuilder;
import fr.zazac1.custombiomes.client.HomeScreen;
import fr.zazac1.custombiomes.client.PreviewChecks;
import fr.zazac1.custombiomes.client.ClimateChecks;
import fr.zazac1.custombiomes.client.GuideChecks;
import fr.zazac1.custombiomes.client.tutorial.TutorialFixture;
import fr.zazac1.custombiomes.client.WorldUiChecks;
import fr.zazac1.custombiomes.client.BiomeEditorChecks;
import fr.zazac1.custombiomes.client.BiomeLibraryChecks;
import fr.zazac1.custombiomes.client.BiomeOverrideChecks;
import fr.zazac1.custombiomes.client.DatapackExportChecks;
import fr.zazac1.custombiomes.client.DiscoveryUiChecks;
import fr.zazac1.custombiomes.client.PartnerUiChecks;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.InputWithModifiers;

/** Drives our own isolated client. Does not use OS keyboard/mouse or personal profiles. */
public final class ClientSmoke implements ClientModInitializer {
    private final List<String> checks = new ArrayList<>();
    private final List<Scene> scenes = new ArrayList<>();
    private int ticks;
    private int sceneIndex;
    private int settle;
    private Screen title;
    private boolean opened;
    private boolean captureRequested;
    private volatile boolean captured;
    private boolean finished;
    private boolean verified;
    private int pauseState;
    private static final boolean CLIMATE = Boolean.getBoolean("custombiomes.climateValidation");
    private static final boolean PREVIEW = Boolean.getBoolean("custombiomes.previewValidation");
    private boolean biomeChecksFinished;

    @Override
    public void onInitializeClient() {
        try {
            Files.deleteIfExists(FabricLoader.getInstance().getGameDir().resolve("smoke-result.json"));
        } catch (java.io.IOException error) {
            throw new IllegalStateException(error);
        }
        GuideChecks.prepare();
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft client) {
        if (finished) return;
        if (++ticks > (CLIMATE ? 6000 : PREVIEW ? 5000 : Boolean.getBoolean("custombiomes.guideValidation") ? 3000 : 1800)) { finish(client, "Client smoke watchdog exceeded"); return; }
        try {
            if (title == null) {
                if (client.gui.overlay() != null || ticks < 100) return;
                if (Boolean.getBoolean("custombiomes.guideValidation")) {
                    title = GuideChecks.title(client);
                    if (title == null) return;
                } else {
                    if (!(client.gui.screen() instanceof TitleScreen)) return;
                    title = client.gui.screen();
                }
                client.options.guiScale().set(3);
                client.resizeGui();
                verifyTitleButton(client);
                if (Boolean.getBoolean("custombiomes.worldUiValidation")) WorldUiChecks.prepare(client);
                scenes.add(new Scene("01-title", () -> title));
                scenes.add(new Scene("02-custom-biomes-home", () -> new HomeScreen(title)));
                if (Boolean.getBoolean("custombiomes.worldgenValidation") && FabricLoader.getInstance().isModLoaded("customdimensions"))
                    scenes.add(new Scene("dimensions-global-return", () -> PartnerUiChecks.globalRoundtrip(client)));
                if (CLIMATE) {
                    scenes.add(new Scene("climate-01-editor", () -> BiomeEditorChecks.climate(client, title)));
                    scenes.add(new Scene("climate-02-saved", () -> checked(() -> BiomeEditorChecks.saveClimate(client))));
                    scenes.add(new Scene("climate-03-ranges", () -> ClimateChecks.open(client, title, 0)));
                    scenes.add(new Scene("climate-04-invalid", () -> ClimateChecks.invalid(client)));
                    scenes.add(new Scene("climate-05-threshold", ClimateChecks::penalty));
                    scenes.add(new Scene("climate-06-compact", ClimateChecks::compact));
                    scenes.add(new Scene("climate-07-help", () -> ClimateChecks.help(client)));
                    scenes.add(new Scene("climate-08-confirm", () -> ClimateChecks.confirm(client)));
                }
                if (PREVIEW) {
                    scenes.add(new Scene("preview-01-library", () -> checked(() -> PreviewChecks.library(client, title, false))));
                    scenes.add(new Scene("preview-02-form", () -> PreviewChecks.form(client)));
                    scenes.add(new Scene("preview-03-invalid", () -> PreviewChecks.invalid(client)));
                    scenes.add(new Scene("preview-04-compact", () -> PreviewChecks.check(client, false)));
                    scenes.add(new Scene("preview-04b-compact-library", () -> PreviewChecks.compactLibrary(client)));
                    scenes.add(new Scene("preview-05-guide", () -> PreviewChecks.help(client)));
                    scenes.add(new Scene("preview-06-confirm", () -> PreviewChecks.confirm(client)));
                }
                if (Boolean.getBoolean("custombiomes.tutorialToolsValidation")) {
                    var fixture = new TutorialFixture();
                    scenes.add(new Scene("tools-a", () -> fixture, fixture::checkFirst));
                    scenes.add(new Scene("tools-b", fixture::advance, fixture::checkSecond));
                    scenes.add(new Scene("tools-done", fixture::complete, fixture::checkDone));
                }
                if (Boolean.getBoolean("custombiomes.partnerValidation")) {
                    scenes.add(new Scene("partner-00-outside-editors", () -> title));
                    scenes.add(new Scene("partner-01-home", () -> checked(() -> PartnerUiChecks.home(client, title))));
                    scenes.add(new Scene("partner-02-open", () -> PartnerUiChecks.open(client)));
                    scenes.add(new Scene("partner-03-world-roundtrip", () -> checked(() -> PartnerUiChecks.world(client))));
                    scenes.add(new Scene("partner-04-compact-info", () -> PartnerUiChecks.compact(client)));
                    scenes.add(new Scene("partner-05-restored-scale", () -> PartnerUiChecks.leave(client), () -> PartnerUiChecks.verifyRestored(client)));
                }
                if (Boolean.getBoolean("custombiomes.biomeEditorValidation")) {
                    scenes.add(new Scene("biome-01-general", () -> BiomeEditorChecks.open(client, title), BiomeEditorChecks::verifyGeneral));
                    scenes.add(new Scene("biome-02-surface", () -> BiomeEditorChecks.tab(client, "SURFACE"), BiomeEditorChecks::verifySurface));
                    scenes.add(new Scene("biome-03-decoration", () -> BiomeEditorChecks.tab(client, "DECORATION"), BiomeEditorChecks::verifyDecorations));
                    scenes.add(new Scene("biome-04-appearance", () -> BiomeEditorChecks.tab(client, "APPEARANCE"), BiomeEditorChecks::verifyAppearance));
                    scenes.add(new Scene("biome-05-placement", () -> BiomeEditorChecks.tab(client, "PLACEMENT")));
                    scenes.add(new Scene("biome-06-discard-dialog", () -> BiomeEditorChecks.confirm(client)));
                    scenes.add(new Scene("biome-07-keep-draft", () -> BiomeEditorChecks.keep(client)));
                    scenes.add(new Scene("biome-07a-check", () -> checked(() -> BiomeEditorChecks.review(client))));
                    scenes.add(new Scene("biome-07b-json", () -> BiomeEditorChecks.raw(client)));
                    scenes.add(new Scene("biome-08-project-library", () -> checked(() -> BiomeEditorChecks.save(client))));
                    scenes.add(new Scene("biome-08b-export-created", () -> DatapackExportChecks.exportCreated(client)));
                    scenes.add(new Scene("biome-09-reopened-project", () -> checked(() -> BiomeEditorChecks.afterExport(client))));
                    scenes.add(new Scene("biome-10-compact-editor", () -> BiomeEditorChecks.compact(client)));
                    scenes.add(new Scene("biome-11-compact-block-picker", () -> BiomeEditorChecks.compactPicker(client)));
                    scenes.add(new Scene("library-01-search", () -> checked(() -> BiomeLibraryChecks.open(client, title))));
                    scenes.add(new Scene("library-02-copy", () -> checked(() -> BiomeLibraryChecks.duplicate(client))));
                    scenes.add(new Scene("library-02a-draft", () -> checked(() -> BiomeLibraryChecks.saveCopy(client))));
                    scenes.add(new Scene("library-03-saved-copy", () -> checked(() -> BiomeLibraryChecks.commitCopy(client))));
                    scenes.add(new Scene("library-04-delete-confirmation", () -> BiomeLibraryChecks.confirm(client)));
                    scenes.add(new Scene("library-05-delete-cancelled", () -> checked(() -> BiomeLibraryChecks.cancel(client))));
                    scenes.add(new Scene("library-06-deleted-and-empty-search", () -> checked(() -> BiomeLibraryChecks.remove(client))));
                    scenes.add(new Scene("library-06a-unsaved", () -> checked(() -> BiomeLibraryChecks.unsaved(client))));
                    scenes.add(new Scene("library-06b-undo-save", () -> checked(() -> BiomeLibraryChecks.resume(client))));
                    scenes.add(new Scene("library-06c-disk", () -> checked(() -> BiomeLibraryChecks.checkDisk(client))));
                    scenes.add(new Scene("library-07-compact", () -> BiomeLibraryChecks.compact(client), BiomeLibraryChecks::verifyCompact));
                    scenes.add(new Scene("override-01-edit-existing", () -> BiomeOverrideChecks.open(client, title)));
                    scenes.add(new Scene("override-02-reset-confirmation", () -> BiomeOverrideChecks.confirm(client)));
                    scenes.add(new Scene("override-03-reset-cancelled", () -> BiomeOverrideChecks.cancel(client)));
                    scenes.add(new Scene("override-04-original-restored", () -> BiomeOverrideChecks.restore(client)));
                    scenes.add(new Scene("override-05-saved-project", () -> checked(() -> BiomeOverrideChecks.save(client))));
                }
                if (Boolean.getBoolean("custombiomes.worldgenValidation")) {
                    scenes.add(new Scene("catalogue-01", () -> DiscoveryUiChecks.catalogue(client, title)));
                    scenes.add(new Scene("catalogue-02-clone", () -> DiscoveryUiChecks.cloneTemplate(client)));
                    scenes.add(new Scene("catalogue-03-picker", () -> DiscoveryUiChecks.picker(client)));
                    scenes.add(new Scene("catalogue-04-invalid", () -> DiscoveryUiChecks.selectBlock(client)));
                }
                if (Boolean.getBoolean("custombiomes.worldUiValidation")) {
                    scenes.add(new Scene("02a-help", () -> {
                        if (!(client.gui.screen() instanceof HomeScreen)) client.gui.setScreen(new HomeScreen(title));
                        return WorldUiChecks.help(client);
                    }));
                    scenes.add(new Scene("02b-help-world", () -> WorldUiChecks.helpLast(client)));
                    scenes.add(new Scene("02c-back-home", () -> WorldUiChecks.closeHelp(client),
                            () -> WorldUiChecks.verifyHome(client, 640, 360, 3)));
                    scenes.add(new Scene("03-world-selection", () -> WorldUiChecks.worlds(client, title), WorldUiChecks::verifyWorldList));
                    scenes.add(new Scene("04-filtered-worlds", () -> WorldUiChecks.filter(client, title), WorldUiChecks::verifyFilter));
                    scenes.add(new Scene("05-selected-world-home", () -> WorldUiChecks.selectWorld(client)));
                    scenes.add(new Scene("06-world-library", () -> WorldUiChecks.library(client)));
                    scenes.add(new Scene("07-no-world-results", () -> WorldUiChecks.worlds(client, title), WorldUiChecks::verifyNoResults));
                    scenes.add(new Scene("08-global-library-home", () -> WorldUiChecks.selectGlobal(client)));
                    scenes.add(new Scene("09-settings", () -> WorldUiChecks.settings(client)));
                    scenes.add(new Scene("09b-left-editor", () -> title));
                    scenes.add(new Scene("10-automatic-scale", () -> WorldUiChecks.scale(client, title), () -> WorldUiChecks.verifyScale(client, 3)));
                    scenes.add(new Scene("11-restored-scale", () -> title, () -> WorldUiChecks.verifyScale(client, 4)));
                    scenes.add(new Scene("12-keyboard-world-selection", () -> WorldUiChecks.worlds(client, title),
                            () -> WorldUiChecks.verifyKeyboardSelection(client)));
                    scenes.add(new Scene("12a-manual-four", () -> WorldUiChecks.resize(client, title, 1920, 1080, 4),
                            () -> WorldUiChecks.verifyHome(client, 480, 270, 4)));
                    scenes.add(new Scene("12b-manual-three", () -> WorldUiChecks.resize(client, title, 1440, 900, 3),
                            () -> WorldUiChecks.verifyHome(client, 480, 300, 3)));
                    scenes.add(new Scene("13-compact-home", () -> WorldUiChecks.compact(client, title),
                            () -> WorldUiChecks.verifyHome(client, 320, 240, 3)));
                    scenes.add(new Scene("13a-compact-help", () -> WorldUiChecks.help(client)));
                    scenes.add(new Scene("13b-compact-world", () -> WorldUiChecks.helpLast(client)));
                    scenes.add(new Scene("13c-compact-target", () -> WorldUiChecks.worlds(client, title), WorldUiChecks::verifyFilter));
                    scenes.add(new Scene("13d-compact-homonym", () -> WorldUiChecks.selectWorld(client)));
                    scenes.add(new Scene("14-compact-world-selection", () -> WorldUiChecks.worlds(client, title), WorldUiChecks::verifyWorldList));
                    scenes.add(new Scene("14a-auto-one", () -> WorldUiChecks.resize(client, title, 960, 720, 0),
                            () -> WorldUiChecks.verifyHome(client, 960, 720, 1)));
                    scenes.add(new Scene("14a1-reference-home", () -> {
                        WorldUiChecks.worlds(client, title);
                        WorldUiChecks.selectGlobal(client);
                        return WorldUiChecks.resize(client, title, 854, 480, 0);
                    }, () -> WorldUiChecks.verifyHome(client, 854, 480, 1)));
                    scenes.add(new Scene("14a2-reference-picker", () -> WorldUiChecks.worlds(client, title), WorldUiChecks::verifyWorldList));
                    scenes.add(new Scene("14a3-reference-settings", () -> WorldUiChecks.settings(client)));
                    scenes.add(new Scene("14b-auto-two", () -> WorldUiChecks.resize(client, title, 1280, 720, 0),
                            () -> WorldUiChecks.verifyHome(client, 640, 360, 2)));
                    scenes.add(new Scene("14c-auto-three", () -> WorldUiChecks.resize(client, title, 1920, 1080, 0),
                            () -> WorldUiChecks.verifyHome(client, 640, 360, 3)));
                }
                if (Boolean.getBoolean("custombiomes.betaExportValidation")) {
                    scenes.add(new Scene("beta-export-01-preview", () -> checked(() -> DatapackExportChecks.open(client, title))));
                    scenes.add(new Scene("beta-export-02-written", DatapackExportChecks::write, () -> DatapackExportChecks.verify(client)));
                    scenes.add(new Scene("transfer-03-json", DatapackExportChecks::exportProjects));
                    scenes.add(new Scene("transfer-04-preview", () -> checked(() -> DatapackExportChecks.preview(client))));
                    scenes.add(new Scene("transfer-05-import", () -> checked(() -> DatapackExportChecks.imported(client))));
                    scenes.add(new Scene("transfer-05b-undo", () -> checked(() -> DatapackExportChecks.undoImport(client))));
                    scenes.add(new Scene("transfer-06-conflict", () -> checked(() -> DatapackExportChecks.duplicate(client)), () -> DatapackExportChecks.conflict(client)));
                    scenes.add(new Scene("transfer-06b-reference", () -> checked(() -> DatapackExportChecks.missing(client)), () -> DatapackExportChecks.verifyMissing(client)));
                    scenes.add(new Scene("transfer-07-invalid", () -> checked(() -> DatapackExportChecks.invalid(client)), () -> DatapackExportChecks.refused(client)));
                }
                if (Boolean.getBoolean("custombiomes.guideValidation")) {
                    scenes.add(new Scene("guide-00-invite", () -> checked(() -> GuideChecks.invitation(client))));
                    scenes.add(new Scene("guide-01-target", () -> GuideChecks.start(client)));
                    scenes.add(new Scene("guide-02-global", () -> GuideChecks.advance(client, "global")));
                    scenes.add(new Scene("guide-03-create", () -> GuideChecks.advance(client, "create")));
                    scenes.add(new Scene("guide-04-template", () -> GuideChecks.advance(client, "base")));
                    scenes.add(new Scene("guide-05-water", () -> GuideChecks.advance(client, "water")));
                    scenes.add(new Scene("guide-help", () -> checked(() -> GuideChecks.pause(client, title))));
                    scenes.add(new Scene("guide-resume", () -> GuideChecks.resume(client)));
                    for (String id : List.of("check", "add", "save", "zip"))
                        scenes.add(new Scene("guide-" + id, () -> GuideChecks.advance(client, id)));
                    scenes.add(new Scene("guide-end", () -> checked(() -> GuideChecks.complete(client))));
                    scenes.add(new Scene("guide-replay-skip", () -> checked(() -> GuideChecks.replay(client, title))));
                }
                if (FabricLoader.getInstance().isModLoaded("customrecipe") || FabricLoader.getInstance().isModLoaded("customloottables")) {
                    scenes.add(new Scene("reference-fullsize-window", () -> {
                        client.getWindow().setWindowed(1920, 1080);
                        return title;
                    }));
                }
                if (FabricLoader.getInstance().isModLoaded("customrecipe")) {
                    scenes.add(new Scene("reference-recipe-home", () -> reference("fr.zazac1.customrecipe.client.ConfigScreen")));
                    scenes.add(new Scene("reference-recipe-builder", () -> referenceEditor(true)));
                }
                if (FabricLoader.getInstance().isModLoaded("customloottables")) {
                    scenes.add(new Scene("reference-loot-tables-home", () -> reference("fr.zazac1.customloottables.client.ConfigScreen")));
                    scenes.add(new Scene("reference-loot-tables-editor", () -> referenceEditor(false)));
                }
            }
            if (sceneIndex >= scenes.size()) {
                if (CLIMATE && pauseState < 6) {
                    if (pauseState % 2 == 0) {
                        ClimateChecks.start(client);
                        pauseState++;
                        return;
                    }
                    if (!ClimateChecks.play(client, title, pauseState / 2)) return;
                    if (++pauseState < 6) {
                        int run = pauseState / 2;
                        scenes.add(new Scene(run == 1 ? "climate-10-seed" : "climate-12-copy", () -> ClimateChecks.open(client, title, run)));
                        return;
                    }
                    checks.add("climate-persistence");
                }
                if (PREVIEW && pauseState < 4) {
                    if (pauseState == 0 || pauseState == 2) {
                        PreviewChecks.start(client);
                        pauseState++;
                        return;
                    }
                    if (!PreviewChecks.play(client, title, pauseState == 3)) return;
                    if (++pauseState == 2) {
                        scenes.add(new Scene("preview-07-revised", () -> checked(() -> PreviewChecks.library(client, title, true))));
                        scenes.add(new Scene("preview-08-copy", () -> PreviewChecks.check(client, true)));
                        return;
                    }
                    checks.add("preview-persistence");
                }
                if (Boolean.getBoolean("custombiomes.biomeEditorValidation") && !biomeChecksFinished) {
                    BiomeEditorChecks.finish(client);
                    checks.add("biome-project-roundtrip-target-isolation-and-failed-write-preservation");
                    biomeChecksFinished = true;
                }
                if ((Boolean.getBoolean("custombiomes.worldUiValidation") || Boolean.getBoolean("custombiomes.worldgenValidation")
                        || Boolean.getBoolean("custombiomes.partnerValidation")) && WorldUiChecks.hasPlayableFixture(client)) {
                    if (pauseState == 0) {
                        WorldUiChecks.beginPauseCheck(client, title);
                        pauseState = 1;
                        return;
                    }
                    if (pauseState == 1) {
                        if (client.player == null || client.level == null || client.gui.overlay() != null) return;
                        HomeScreen current = WorldUiChecks.verifyPauseHome(client);
                        scenes.add(new Scene("15-current-world-pause-home", () -> current));
                        if (Boolean.getBoolean("custombiomes.partnerValidation")) {
                            scenes.add(new Scene("partner-06-current-world", () -> checked(() -> PartnerUiChecks.loaded(client, current))));
                            scenes.add(new Scene("partner-07-current-world-return", () -> checked(() -> PartnerUiChecks.loadedReturn(client))));
                        }
                        if (Boolean.getBoolean("custombiomes.worldgenValidation")) {
                            client.getWindow().setWindowed(1920, 1080);
                            scenes.add(new Scene("discovery-01-loaded-biomes", () -> DiscoveryUiChecks.browser(client, current)));
                            scenes.add(new Scene("discovery-02-loaded-dimensions", () -> DiscoveryUiChecks.dimensions(client)));
                            scenes.add(new Scene("discovery-03-climate", () -> DiscoveryUiChecks.climate(client)));
                            scenes.add(new Scene("discovery-04-checkerboard", () -> DiscoveryUiChecks.checkerboard(client)));
                            scenes.add(new Scene("discovery-05-compact-climate", () -> DiscoveryUiChecks.compactClimate(client)));
                            scenes.add(new Scene("registry-01-match", () -> checked(() -> DiscoveryUiChecks.compare(client, false))));
                            scenes.add(new Scene("registry-02-diff", () -> checked(() -> DiscoveryUiChecks.compare(client, true))));
                            scenes.add(new Scene("registry-03-compact", () -> DiscoveryUiChecks.compactComparison(client)));
                            scenes.add(new Scene("registry-04-tooltip", () -> DiscoveryUiChecks.hoverComparison(client)));
                        }
                        pauseState = 2;
                        return;
                    }
                    if (pauseState == 2) {
                        client.disconnect(title, false);
                        pauseState = 3;
                        return;
                    }
                    if (pauseState == 3) {
                        if (client.player != null || client.getSingleplayerServer() != null) return;
                        if (Boolean.getBoolean("custombiomes.worldgenValidation")) DiscoveryUiChecks.disconnected();
                        checks.add("pause-entry-uses-exact-save-and-locks-target");
                        pauseState = 4;
                    }
                }
                if (Boolean.getBoolean("custombiomes.worldUiValidation")) {
                    WorldUiChecks.finish(client, title);
                    checks.add("cancel-and-read-only-save-metadata");
                }
                HomeScreen home = new HomeScreen(title);
                client.gui.setScreen(home);
                home.onClose();
                if (client.gui.screen() != title) throw new AssertionError("Close must restore the parent");
                checks.add("close-restores-parent");
                if (FabricLoader.getInstance().isModLoaded("modmenu")) {
                    Object integration = Class.forName("fr.zazac1.custombiomes.client.ModMenuIntegration").getConstructor().newInstance();
                    Object factory = integration.getClass().getMethod("getModConfigScreenFactory").invoke(integration);
                    if (factory == null) throw new AssertionError("Missing Mod Menu factory");
                    Object opened = Class.forName("com.terraformersmc.modmenu.api.ConfigScreenFactory")
                            .getMethod("create", Screen.class).invoke(factory, title);
                    if (!(opened instanceof HomeScreen)) throw new AssertionError("Wrong Mod Menu config screen");
                    client.gui.setScreen((Screen) opened);
                    ((HomeScreen) opened).onClose();
                    if (client.gui.screen() != title) throw new AssertionError("Mod Menu parent not restored");
                    checks.add("optional-modmenu-entrypoint");
                }
                finish(client, "");
                return;
            }
            Scene scene = scenes.get(sceneIndex);
            if (!opened) {
                Screen next = scene.open().get();
                if (client.gui.screen() != next) client.gui.setScreen(next);
                verifyBounds(client.gui.screen());
                opened = true;
                settle = Boolean.getBoolean("custombiomes.worldUiValidation") ? 12 : 10;
                return;
            }
            if (settle-- > 0) return;
            if (!WorldUiChecks.ready(client.gui.screen())) return;
            if (!DatapackExportChecks.ready(client.gui.screen())) return;
            if (!verified) {
                verifyBounds(client.gui.screen());
                scene.verify().run();
                verified = true;
                settle = 3;
                return;
            }
            if (!captureRequested) {
                captureRequested = true;
                captured = false;
                Path capture = client.gameDirectory.toPath().resolve("screenshots/" + scene.name() + ".png");
                Files.createDirectories(capture.getParent());
                Files.deleteIfExists(capture);
                Screenshot.grab(client.gameDirectory, scene.name() + ".png", client.gameRenderer.mainRenderTarget(), 1,
                        message -> captured = Files.isRegularFile(capture));
                return;
            }
            if (!captured) return;
            checks.add(scene.name());
            sceneIndex++;
            opened = false;
            captureRequested = false;
            verified = false;
        } catch (Throwable error) {
            finish(client, error.toString());
        }
    }

    private void verifyTitleButton(Minecraft client) {
        WorldUiChecks.verifyCustomMenuColumn(title, true);
        List<Button> ownButtons = title.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button -> button.getX() == title.width - 28 && button.getY() ==
                        fr.zazac1.custombiomes.client.EditorMenuButton.y(title.height, true)).toList();
        if (FabricLoader.getInstance().isModLoaded("modmenu")) {
            if (!ownButtons.isEmpty()) throw new AssertionError("Fallback title button must be absent with Mod Menu");
            checks.add("modmenu-replaces-title-fallback");
        } else {
            if (ownButtons.size() != 1) throw new AssertionError("Expected one fallback title button");
            if (FabricLoader.getInstance().isModLoaded("customrecipe")
                    && FabricLoader.getInstance().isModLoaded("customloottables")) {
                for (int offset : new int[]{40, 64, 88}) {
                    long count = title.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                            .filter(button -> button.getX() == title.width - 28 && button.getY() == title.height - offset).count();
                    if (count != 1) throw new AssertionError("Custom menu buttons overlap or are missing at " + offset);
                }
                checks.add("three-custom-title-buttons-distinct");
            }
            ownButtons.getFirst().onPress(new InputWithModifiers() {
                @Override public int input() { return 0; }
                @Override public int modifiers() { return 0; }
            });
            if (!(client.gui.screen() instanceof HomeScreen)) throw new AssertionError("Title button did not open HomeScreen");
            ((HomeScreen) client.gui.screen()).onClose();
            checks.add("title-button-opens-home-without-modmenu");
        }
    }

    private void verifyBounds(Screen screen) {
        for (var child : screen.children()) {
            if (child instanceof Button button && (button.getX() < 0 || button.getY() < 0
                    || button.getX() + button.getWidth() > screen.width || button.getY() + button.getHeight() > screen.height)) {
                throw new AssertionError("Button outside screen: " + screen.getClass().getSimpleName());
            }
        }
    }

    private Screen reference(String className) {
        try {
            return (Screen) Class.forName(className).getMethod("fromModMenu", Screen.class).invoke(null, title);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    private Screen referenceEditor(boolean recipe) {
        try {
            String pkg = recipe ? "fr.zazac1.customrecipe" : "fr.zazac1.customloottables";
            Screen home = reference(pkg + ".client.ConfigScreen");
            if (recipe) {
                var constructor = Class.forName(pkg + ".client.RecipeBuilderScreen")
                        .getDeclaredConstructor(home.getClass());
                constructor.setAccessible(true);
                return (Screen) constructor.newInstance(home);
            }
            var constructor = Class.forName(pkg + ".client.LootTableEditorScreen")
                    .getDeclaredConstructor(home.getClass(), Class.forName(pkg + ".LootTableDefinition"));
            constructor.setAccessible(true);
            return (Screen) constructor.newInstance(home, null);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    private void finish(Minecraft client, String error) {
        finished = true;
        var result = Map.of("status", error.isEmpty() ? "PASS" : "FAIL", "checks", checks, "error", error);
        try {
            Files.writeString(client.gameDirectory.toPath().resolve("smoke-result.json"),
                    new GsonBuilder().setPrettyPrinting().create().toJson(result));
        } catch (java.io.IOException failure) {
            throw new IllegalStateException(failure);
        }
        System.out.println("[CUSTOM BIOMES SMOKE] " + result);
        client.stop();
    }

    private record Scene(String name, Supplier<Screen> open, Runnable verify) {
        Scene(String name, Supplier<Screen> open) { this(name, open, () -> {}); }
    }
    private static Screen checked(CheckedScreen action) {
        try { return action.get(); } catch (Exception error) { throw new IllegalStateException(error); }
    }
    @FunctionalInterface private interface CheckedScreen { Screen get() throws Exception; }
}
