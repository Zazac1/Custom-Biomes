package fr.zazac1.custombiomes.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Native modal confirmation; no input or hover events are forwarded to the draft. */
final class DraftDiscardScreen extends ConfirmScreen {
    private final Screen editor;

    DraftDiscardScreen(Screen editor, Screen returnScreen) {
        super(discard -> Minecraft.getInstance().gui.setScreen(discard ? returnScreen : editor),
                Component.translatable("custombiomes.editor.discard.title"),
                Component.translatable("custombiomes.editor.discard.body"),
                Component.translatable("custombiomes.editor.discard.confirm"),
                Component.translatable("custombiomes.editor.discard.keep"));
        this.editor = editor;
    }

    @Override public void onClose() { Minecraft.getInstance().gui.setScreen(editor); }
    @Override public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) { onClose(); return true; }
        return super.keyPressed(event);
    }
}
