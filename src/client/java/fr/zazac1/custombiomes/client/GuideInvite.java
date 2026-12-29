package fr.zazac1.custombiomes.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

/** Wait for an uninterrupted title, including the end of startup overlays. */
final class GuideInvite extends Screen {
    private static Screen candidate;
    private static int stable;
    private static boolean offered;
    private final Screen parent;
    private boolean failed;

    static void tickTitle(Minecraft client) {
        if (offered) return;
        Screen current = client.gui.screen();
        if (!(current instanceof TitleScreen) || client.gui.overlay() != null || client.level != null) {
            candidate = null;
            stable = 0;
            return;
        }
        if (candidate != current) { candidate = current; stable = 0; }
        if (++stable < 40) return;
        offered = true;
        candidate = null;
        var preferences = EditorPreferences.get();
        if (!preferences.guide_dismissed && preferences.guide_progress == null)
            client.gui.setScreen(new GuideInvite(current));
    }

    static Component tr(String key, Object... args) {
        return Component.translatable("custombiomes.guide." + key, args);
    }

    GuideInvite(Screen parent) {
        super(tr("title"));
        this.parent = parent;
    }

    @Override public Component getNarrationMessage() { return title.copy().append(". ").append(tr("intro")); }

    @Override protected void init() {
        int w = Math.min(344, width - 18), x = (width - w) / 2;
        var lines = font.split(tr("intro"), w - 24);
        int h = 88 + lines.size() * 11, y = (height - h) / 2;
        addRenderableOnly((g, mx, my, delta) -> {
            g.fill(0, 0, width, height, 0xC0101216);
            g.fill(x, y, x + w, y + h, 0xFF202632);
            g.outline(x, y, w, h, 0xFF8995A9);
            CustomBiomesSprites.draw(g, CustomBiomesSprites.BIOME, x + 10, y + 8, 16);
            g.centeredText(font, title, width / 2, y + 12, 0xFFFFDD88);
            int textY = y + 33;
            for (var line : lines) {
                g.text(font, line, x + 12, textY, 0xFFFFFFFF, true);
                textY += 11;
            }
            if (failed) g.centeredText(font, tr("failed"), width / 2, textY + 4, 0xFFFFAA77);
        });
        int bw = (w - 24) / 3, by = y + h - 30;
        addRenderableWidget(Button.builder(tr("begin"), b -> minecraft.gui.setScreen(new BiomeGuideScreen(parent, false)))
                .bounds(x + 8, by, bw, 20).build());
        addRenderableWidget(Button.builder(tr("later"), b -> onClose())
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(tr("later_hint"))).bounds(x + 12 + bw, by, bw, 20).build());
        addRenderableWidget(Button.builder(tr("skip"), b -> {
            EditorPreferences.get().guide_dismissed = true;
            failed = !EditorPreferences.get().save();
            if (!failed) onClose();
        }).tooltip(net.minecraft.client.gui.components.Tooltip.create(tr("skip_hint"))).bounds(x + 16 + 2 * bw, by, bw, 20).build());
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }
}
