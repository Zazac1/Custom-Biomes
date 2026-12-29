package fr.zazac1.custombiomes.smoke;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;

/** The exact client-exported ZIP must be loaded into real worldgen registries. */
final class BetaDatapackServerChecks {
    static void run(MinecraftServer server) {
        var biomes = server.registryAccess().lookupOrThrow(Registries.BIOME);
        var added = biomes.getValue(Identifier.parse("custombiomes_beta:mist_forest"));
        var plains = biomes.getValue(Identifier.parse("minecraft:plains"));
        require(added != null, "Exported new biome did not register");
        require(added.getBaseTemperature() == 1.25F && (added.getWaterColor() & 0xFFFFFF) == 0x55aacc, "Exported settings did not load");
        require((plains.getWaterColor() & 0xFFFFFF) == 0x112233, "Exported vanilla replacement did not load");
        var chunk = server.overworld().getChunk(8, 8);
        require(chunk != null && chunk.getSections().length > 0, "Chunk generation failed");
    }
    private static void require(boolean valid, String message) { if (!valid) throw new AssertionError(message); }
    private BetaDatapackServerChecks() {}
}
