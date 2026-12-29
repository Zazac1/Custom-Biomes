package fr.zazac1.custombiomes.client;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Input belongs to this screen alone. Escape always preserves the pending batch. */
final class SaveChangesScreen extends Screen {
    private final Screen parent;
    private final LibrarySession session;
    private final Runnable leave;
    private boolean failed;

    SaveChangesScreen(Screen parent, LibrarySession session, Runnable leave) {
        super(Component.translatable("custombiomes.library.unsaved"));
        this.parent = parent;
        this.session = session;
        this.leave = leave;
    }

    @Override protected void init() {
        if (parent.width != width || parent.height != height) parent.resize(width, height);
        int x = width / 2 - 145, y = height / 2 - 46;
        addRenderableOnly((g, mx, my, delta) -> {
            parent.extractRenderState(g, -100, -100, delta);
            g.nextStratum();
            g.fill(0, 0, width, height, 0x66000000);
            g.fill(x, y, x + 290, y + 92, 0xF8181B1E);
            g.outline(x, y, 290, 92, 0xFF6E7678);
            g.centeredText(font, title, width / 2, y + 12, 0xFFFFFFFF);
            g.fill(x + 8, y + 52, x + 282, y + 53, 0xFF3E4749);
            int top = y + 28;
            for (var line : font.split(Component.translatable(failed ? "custombiomes.library.conflict"
                    : "custombiomes.library.prompt"), 270)) {
                g.centeredText(font, line, width / 2, top, failed ? 0xFFFFAA77 : top == y + 28 ? 0xFFE0E6E3 : 0xFFB8C7C1);
                top += 12;
            }
        });
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.home.save"), b -> {
            if (session.save()) leave.run();
            else failed = true;
        }).bounds(x + 13, y + 62, 84, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.library.ignore"), b -> {
            session.discard(); leave.run();
        }).bounds(x + 103, y + 62, 84, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("custombiomes.editor.cancel"), b -> onClose())
                .bounds(x + 193, y + 62, 84, 20).build());
    }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
}
