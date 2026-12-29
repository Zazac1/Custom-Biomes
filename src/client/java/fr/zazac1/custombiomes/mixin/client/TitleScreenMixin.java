package fr.zazac1.custombiomes.mixin.client;

import fr.zazac1.custombiomes.client.ClientInit;
import fr.zazac1.custombiomes.client.EditorMenuButton;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {
    protected TitleScreenMixin(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void custombiomes$addHomeButton(CallbackInfo ci) {
        if (minecraft == null || FabricLoader.getInstance().isModLoaded("modmenu")) return;
        int x = width - 28;
        int y = EditorMenuButton.y(height, true);
        addRenderableWidget(EditorMenuButton.create(x, y, () -> ClientInit.openHome(this)));
        addRenderableOnly((graphics, mouseX, mouseY, delta) -> EditorMenuButton.draw(graphics, x, y));
    }
}
