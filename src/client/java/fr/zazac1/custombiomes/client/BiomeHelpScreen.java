package fr.zazac1.custombiomes.client;

import java.net.URI;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Help belongs to its caller, including a partially edited project. */
final class BiomeHelpScreen extends Screen {
    private static final String[] TOPICS = {"target", "model", "export", "world", "preview"};
    private static final String[] ICONS = {"map", "oak_sapling", "chest", "grass_block", "compass"};
    private final Screen parent;
    private int page = -1;
    private static Screen confirmation;

    static boolean ownsConfirmation(Screen screen) {
        if (screen != confirmation) confirmation = null;
        return confirmation != null;
    }

    BiomeHelpScreen(Screen parent) {
        super(Component.translatable("custombiomes.help.title"));
        this.parent = parent;
    }

    private Component topic(String suffix) {
        return Component.translatable("custombiomes.help." + TOPICS[page] + suffix);
    }

    @Override public Component getNarrationMessage() {
        if (page < 0) return title;
        return title.copy().append(". ").append(topic("")).append(". ").append(topic(".body"));
    }

    @Override protected void init() {
        int w = Math.min(412, width - 16);
        int x = (width - w) / 2;
        addRenderableOnly((g, mx, my, delta) -> g.fill(0, 0, width, height, 0x990B1017));
        if (page < 0) index(x, w);
        else article(x, w);
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.button.back"), b -> onClose())
                .bounds(x, height - 26, w / 2 - 2, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.help.discord"), b -> {
                    ConfirmLinkScreen.confirmLinkNow(this, URI.create("https://discord.gg/fw6J3wuNUC"), false);
                    confirmation = minecraft.gui.screen();
                })
                .bounds(x + w / 2 + 2, height - 26, w / 2 - 2, 20).build());
    }

    private void index(int x, int w) {
        addRenderableOnly((g, mx, my, delta) -> g.centeredText(font, title, width / 2, 9, 0xFFFFDD88));
        int columns = w < 360 ? 1 : 2;
        for (int i = 0; i < TOPICS.length; i++) {
            int topic = i;
            int left = x + (i % columns) * (w / 2 + 2);
            int y = 55 + i / columns * 24;
            addRenderableOnly((g, mx, my, delta) -> CustomBiomesSprites.draw(g,
                    Identifier.withDefaultNamespace(ICONS[topic]), left, y + 2, 16));
            addRenderableWidget(Button.builder(Component.translatable("custombiomes.help." + TOPICS[i]),
                    b -> show(topic)).bounds(left + 20, y, w / columns - 23, 20).build());
        }
        var checkpoint = EditorPreferences.get().guide_progress;
        addRenderableWidget(Button.builder(BiomeGuideScreen.helpAction(checkpoint), b ->
                minecraft.gui.setScreen(new BiomeGuideScreen(this, true)))
                .bounds(x, 55 + Math.ceilDiv(TOPICS.length, columns) * 24 + 6, w, 20).build());
    }

    private void article(int x, int w) {
        int bottom = height - 58;
        addRenderableOnly((g, mx, my, delta) -> {
            g.centeredText(font, topic(""), width / 2, 14, 0xFFFFDD88);
            int left = width / 2 - 12;
            g.fill(left, 32, left + 24, 56, 0xB0141A24);
            g.outline(left, 32, 24, 24, 0xFF676F80);
            CustomBiomesSprites.draw(g, Identifier.withDefaultNamespace(ICONS[page]), left + 4, 36, 16);
            g.fill(x, 65, x + w, bottom, 0xB0141A24);
            g.outline(x, 65, w, bottom - 65, 0xFF676F80);
            int lineY = 73;
            for (var line : font.split(topic(".body"), w - 24)) {
                g.text(font, line, x + 12, lineY, 0xFFFFFFFF, true);
                lineY += 12;
            }
            g.centeredText(font, (page + 1) + " / " + TOPICS.length, width / 2, bottom + 10, 0xFF91C9F0);
        });
        addRenderableWidget(Button.builder(Component.literal("<"), b -> show(page - 1))
                .createNarration(n -> Component.translatable("custombiomes.help.previous"))
                .bounds(x, bottom + 5, 24, 20).build()).active = page > 0;
        addRenderableWidget(Button.builder(Component.literal(">"), b -> show(page + 1))
                .createNarration(n -> Component.translatable("custombiomes.help.next"))
                .bounds(x + w - 24, bottom + 5, 24, 20).build()).active = page + 1 < TOPICS.length;
    }

    private void show(int selection) {
        page = selection;
        rebuildWidgets();
    }

    @Override public void onClose() {
        if (page >= 0) show(-1);
        else minecraft.gui.setScreen(parent);
    }
}
