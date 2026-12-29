package fr.zazac1.custombiomes.mixin.client;

import fr.zazac1.custombiomes.client.ClientInit;
import fr.zazac1.custombiomes.client.EditorMenuButton;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PauseScreen.class)
public abstract class PauseScreenMixin extends Screen {
    protected PauseScreenMixin(Component title) { super(title); }

    @Inject(method = "createPauseMenu", at = @At("TAIL"))
    private void custombiomes$addHomeButton(CallbackInfo ci) {
        if (minecraft == null || minecraft.getSingleplayerServer() == null) return;
        int x = width - 28;
        int y = EditorMenuButton.y(height, false);
        addRenderableWidget(EditorMenuButton.create(x, y,
                () -> minecraft.gui.setScreen(fr.zazac1.custombiomes.client.HomeScreen.fromPauseMenu(this))));
        addRenderableOnly((graphics, mouseX, mouseY, delta) -> EditorMenuButton.draw(graphics, x, y));
    }
}
