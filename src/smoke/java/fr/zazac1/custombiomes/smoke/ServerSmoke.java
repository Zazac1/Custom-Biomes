package fr.zazac1.custombiomes.smoke;

import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;

/** Stops only the isolated smoke server after its world has finished loading. */
public final class ServerSmoke implements ModInitializer {
    private boolean started;
    private boolean checked;
    @Override
    public void onInitialize() {
        if (FabricLoader.getInstance().getEnvironmentType() != EnvType.SERVER) return;
        Path result = FabricLoader.getInstance().getGameDir().resolve("smoke-result.json");
        try {
            Files.deleteIfExists(result);
        } catch (java.io.IOException error) {
            throw new IllegalStateException("Cannot clear previous smoke result", error);
        }
        ServerLifecycleEvents.SERVER_STARTED.register(server -> started = true);
        // All SERVER_STARTED listeners must have run before checking the production snapshot.
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (!started || checked) return;
            checked = true;
            try {
                if (System.getProperty("custombiomes.terrainLab") != null) {
                    TerrainChecks.run(server, result);
                    return;
                }
                int templates = Boolean.getBoolean("custombiomes.biomeEditorValidation") || Boolean.getBoolean("custombiomes.betaExportValidation")
                        ? BiomeProjectCodecChecks.run(server) : 0;
                if (Boolean.getBoolean("custombiomes.betaExportValidation")) BetaDatapackServerChecks.run(server);
                if (Boolean.getBoolean("custombiomes.biomeEditorValidation")) WorldgenDiscoveryChecks.run(server);
                if (Boolean.getBoolean("custombiomes.biomeCoreValidation")) BiomeCoreServerChecks.run(server);
                Files.writeString(result, "{\"status\":\"PASS\",\"check\":\"dedicated-server-started\",\"biome_templates_checked\":" + templates
                        + ",\"worldgen_discovery_checked\":" + Boolean.getBoolean("custombiomes.biomeEditorValidation")
                        + ",\"biome_core_checked\":" + Boolean.getBoolean("custombiomes.biomeCoreValidation")
                        + ",\"beta_export_checked\":" + Boolean.getBoolean("custombiomes.betaExportValidation") + "}\n");
            } catch (Throwable error) {
                fr.zazac1.custombiomes.CustomBiomesMod.LOGGER.error("Server validation failed", error);
                try { Files.writeString(result, new com.google.gson.Gson().toJson(java.util.Map.of("status", "FAIL", "error", error.toString()))); }
                catch (java.io.IOException writeError) { throw new IllegalStateException("Cannot write server smoke result", writeError); }
            } finally {
                server.halt(false);
            }
        });
    }
}
