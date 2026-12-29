package fr.zazac1.custombiomes.client;

import fr.zazac1.custombiomes.CustomBiomesMod;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

public final class ClientInit implements ClientModInitializer {
    private static Integer previousGuiScale;
    @Override
    public void onInitializeClient() {
        CustomBiomesMod.LOGGER.info("Custom Biomes client initialized.");
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            PreviewWorld.joined(client);
            GuideInvite.tickTitle(client);
            Screen screen = client.gui.screen();
            String pkg = screen == null ? "" : screen.getClass().getPackageName();
            boolean editor = BiomeHelpScreen.ownsConfirmation(screen) || pkg.equals("fr.zazac1.custombiomes.client") || pkg.startsWith("fr.zazac1.custombiomes.client.")
                    || (pkg.startsWith("fr.zazac1.customdimensions.client")
                    && fr.zazac1.custombiomes.client.integration.PartnerLink.available());
            if (editor && EditorPreferences.get().automatic_gui_scale) {
                if (previousGuiScale == null) previousGuiScale = client.options.guiScale().get();
                int available = Math.min(client.getWindow().getWidth() / 620, client.getWindow().getHeight() / 350);
                setScale(client, Math.clamp(available, 1, 3));
            } else if (previousGuiScale != null) {
                int original = previousGuiScale;
                previousGuiScale = null;
                setScale(client, original);
            }
        });
    }

    public static void openHome(Screen parent) {
        Minecraft.getInstance().gui.setScreen(new HomeScreen(parent));
    }

    private static void setScale(Minecraft client, int scale) {
        if (client.options.guiScale().get() == scale) return;
        client.options.guiScale().set(scale);
        client.resizeGui();
    }
}
