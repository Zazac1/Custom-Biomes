package fr.zazac1.custombiomes.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Restore a local draft explicitly; this confirmation never modifies a world's registry. */
final class BiomeResetScreen extends ConfirmScreen {
    private final Screen parent;

    BiomeResetScreen(Screen parent, Runnable reset) {
        super(confirmed -> {
            if (confirmed) reset.run();
            Minecraft.getInstance().gui.setScreen(parent);
        }, Component.translatable("custombiomes.editor.restore_original"),
                Component.translatable("custombiomes.editor.restore_body"),
                Component.translatable("custombiomes.editor.restore_confirm"), Component.translatable("custombiomes.editor.cancel"));
        this.parent = parent;
    }

    @Override public void onClose() { Minecraft.getInstance().gui.setScreen(parent); }
    @Override public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) { onClose(); return true; }
        return super.keyPressed(event);
    }
}
