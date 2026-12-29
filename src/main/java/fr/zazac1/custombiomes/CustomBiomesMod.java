package fr.zazac1.custombiomes;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CustomBiomesMod implements ModInitializer {
    public static final String MOD_ID = "custombiomes";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        WorldgenDiscovery.initialize();
        LOGGER.info("Custom Biomes initialized (development foundation; no world generation changes).");
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
