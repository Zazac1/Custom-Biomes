package fr.zazac1.custombiomes.client;

import fr.zazac1.custombiomes.CustomBiomesMod;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

final class CustomBiomesSprites {
    static final Identifier GLOBE = CustomBiomesMod.id("textures/gui/world_globe.png");
    static final Identifier LIBRARY = Identifier.withDefaultNamespace("bookshelf");
    static final Identifier CREATE = Identifier.withDefaultNamespace("crafting_table");
    static final Identifier BIOME = Identifier.withDefaultNamespace("grass_block");
    static final Identifier SAVE = CustomBiomesMod.id("textures/gui/save.png");
    static final Identifier SETTINGS = CustomBiomesMod.id("textures/gui/settings.png");

    static void draw(GuiGraphicsExtractor graphics, Identifier texture, int x, int y, int size) {
        if (texture.getNamespace().equals("minecraft")) {
            graphics.item(ClientItemIcons.stack(texture), x, y);
            return;
        }
        graphics.blit(texture, x, y, x + size, y + size, 0F, 1F, 0F, 1F);
    }

    private CustomBiomesSprites() {}
}
