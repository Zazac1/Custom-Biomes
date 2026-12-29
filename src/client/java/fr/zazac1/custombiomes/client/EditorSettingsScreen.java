package fr.zazac1.custombiomes.client;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class EditorSettingsScreen extends Screen {
    private static final String[] RESET = {
            "   ######  #", "  ##########", " ##     ####", "##     #####",
            "##          ", "##        ##", "##        ##", "##        ##",
            " ##      ## ", " ###    ### ", "  ########  ", "    ####    "
    };
    private final HomeScreen parent;
    private boolean saveFailed;

    EditorSettingsScreen(HomeScreen parent) {
        super(Component.translatable("custombiomes.settings.title"));
        this.parent = parent;
    }

    @Override protected void init() {
        int w = Math.min(344, width - 20);
        int x = (width - w) / 2;
        int y = height / 2 - 36;
        Component hint = Component.translatable("custombiomes.settings.gui_scale_hint");
        addRenderableOnly((graphics, mouseX, mouseY, delta) -> {
            graphics.fillGradient(0, 0, width, height, 0xC0101010, 0xD0101010);
            graphics.centeredText(font, title, width / 2, y - 32, ScreenStyle.TEXT);
            int top = y + 32;
            for (var line : font.split(hint, w - 12)) {
                graphics.centeredText(font, line, width / 2, top, ScreenStyle.MUTED);
                top += 11;
            }
            graphics.centeredText(font, Component.translatable(saveFailed ? "custombiomes.error.preferences_save"
                    : "custombiomes.settings.immediate"), width / 2, y + 72, saveFailed ? 0xFFFF5555 : 0xFF91C9F0);
        });
        Button option = addRenderableWidget(Button.builder(scaleLabel(), button -> {
            updateScale(!EditorPreferences.get().automatic_gui_scale, button);
        }).tooltip(Tooltip.create(hint)).bounds(x, y, w - 24, 20).build());
        addRenderableWidget(Button.builder(Component.empty(), button -> updateScale(true, option))
                .createNarration(n -> Component.translatable("custombiomes.settings.reset"))
                .tooltip(Tooltip.create(Component.translatable("custombiomes.settings.reset")))
                .bounds(x + w - 20, y, 20, 20).build());
        addRenderableOnly((g, mx, my, delta) -> {
            g.nextStratum();
            int left = x + w - 16;
            int top = y + 4;
            // Small reset arrow at native pixel scale, independent of the selected font.
            for (int i = 0; i < RESET.length; i++) {
                for (int j = 0; j < RESET[i].length(); j++) {
                    if (RESET[i].charAt(j) == '#') g.fill(left + j, top + i, left + j + 1, top + i + 1, 0xFFFFFFFF);
                }
            }
        });
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.button.back"), button -> onClose())
                .bounds(width / 2 - 100, y + 90, 200, 22).build());
    }

    private void updateScale(boolean enabled, Button button) {
        var preferences = EditorPreferences.get();
        preferences.automatic_gui_scale = enabled;
        saveFailed = !preferences.save();
        button.setMessage(scaleLabel());
    }

    private Component scaleLabel() {
        boolean enabled = EditorPreferences.get().automatic_gui_scale;
        return Component.translatable("custombiomes.settings.gui_scale",
                Component.translatable(enabled ? "gui.yes" : "gui.no").withStyle(enabled
                        ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.RED));
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }
}
