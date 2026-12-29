package fr.zazac1.custombiomes.client;

import fr.zazac1.custombiomes.BiomeProject;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A staged deletion has no effect on disk until the batch is saved. */
final class ProjectDeleteScreen extends Screen {
    private final Screen parent;
    private final BiomeProject project;
    private final EditorTarget target;
    private final Runnable delete;

    ProjectDeleteScreen(Screen parent, BiomeProject project, EditorTarget target, Runnable delete) {
        super(Component.translatable("custombiomes.library.delete_title"));
        this.parent = parent;
        this.project = project;
        this.target = target;
        this.delete = delete;
    }

    @Override public Component getNarrationMessage() {
        return title.copy().append(". ").append(project.name + ". " + project.id + ". ")
                .append(target.description()).append(". ").append(Component.translatable("custombiomes.library.after_save"));
    }

    @Override protected void init() {
        if (parent.width != width || parent.height != height) parent.resize(width, height);
        int x = width / 2 - 145, y = height / 2 - 62;
        addRenderableOnly((g, mx, my, delta) -> {
            parent.extractRenderState(g, -100, -100, delta);
            g.nextStratum();
            g.fill(0, 0, width, height, 0x66000000);
            g.fill(x, y, x + 290, y + 124, 0xFF181B1E);
            g.outline(x, y, 290, 124, 0xFF6E7678);
            g.centeredText(font, title, width / 2, y + 10, 0xFFFFFFFF);
            g.centeredText(font, fit(project.name), width / 2, y + 26, 0xFFFFDD88);
            g.centeredText(font, fit(project.id), width / 2, y + 39, 0xFF91C9F0);
            g.centeredText(font, fit(target.description().getString()), width / 2, y + 52, 0xFFB8C7C1);
            g.centeredText(font, Component.translatable("custombiomes.library.after_save"), width / 2, y + 69, 0xFFFFAA77);
            g.fill(x + 8, y + 85, x + 282, y + 86, 0xFF3E4749);
            if (mx > x && mx < x + 290 && my >= y + 24 && my < y + 65)
                g.setTooltipForNextFrame(font.split(getNarrationMessage(), 260), mx, my);
        });
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.editor.cancel"), b -> onClose())
                .bounds(x + 13, y + 94, 129, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.library.delete"), b -> {
            delete.run();
            onClose();
        }).tooltip(Tooltip.create(getNarrationMessage())).bounds(x + 148, y + 94, 129, 20).build());
    }
    private String fit(String text) {
        return font.width(text) <= 270 ? text : font.plainSubstrByWidth(text, 262) + "…";
    }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
}
