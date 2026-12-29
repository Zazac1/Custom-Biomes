package fr.zazac1.custombiomes.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Panel colors shared with the Custom Loot Tables editor. */
final class ScreenStyle {
    static final int TEXT = 0xFFFFFFFF;
    static final int MUTED = 0xFFAAAAAA;

    static void panel(GuiGraphicsExtractor graphics, int left, int top, int width, int height) {
        graphics.fill(left, top, left + width, top + height, 0xB0141A24);
        graphics.outline(left, top, width, height, 0xFF5B5A45);
    }

    private ScreenStyle() {}
}
