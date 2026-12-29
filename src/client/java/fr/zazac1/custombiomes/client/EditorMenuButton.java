package fr.zazac1.custombiomes.client;

import fr.zazac1.custombiomes.CustomBiomesMod;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.resources.Identifier;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Reserve the next slot above Recipe and Loot Tables without changing either mod. */
public final class EditorMenuButton {
    public static final Identifier ICON = CustomBiomesMod.id("textures/gui/pause_button.png");

    public static int y(int screenHeight, boolean titleScreen) {
        return MenuButtonLayout.y(CustomBiomesMod.MOD_ID, screenHeight, titleScreen,
                id -> FabricLoader.getInstance().isModLoaded(id));
    }

    public static void draw(GuiGraphicsExtractor graphics, int x, int y) {
        graphics.nextStratum();
        graphics.blit(ICON, x + MenuButtonLayout.ICON_INSET, y + MenuButtonLayout.ICON_INSET,
                x + MenuButtonLayout.ICON_INSET + MenuButtonLayout.ICON_SIZE,
                y + MenuButtonLayout.ICON_INSET + MenuButtonLayout.ICON_SIZE, 0F, 1F, 0F, 1F);
    }

    public static Button create(int x, int y, Runnable open) {
        // Give the icon-only action a translated name for keyboard narration.
        return Button.builder(net.minecraft.network.chat.Component.empty(), button -> open.run())
                .createNarration(defaultNarration -> net.minecraft.network.chat.Component.translatable("custombiomes.tooltip.open"))
                .tooltip(Tooltip.create(net.minecraft.network.chat.Component.translatable("custombiomes.tooltip.open")))
                .bounds(x, y, MenuButtonLayout.BUTTON_SIZE, MenuButtonLayout.BUTTON_SIZE).build();
    }

    private EditorMenuButton() {}
}
