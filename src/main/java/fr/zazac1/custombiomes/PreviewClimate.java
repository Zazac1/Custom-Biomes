package fr.zazac1.custombiomes;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Collections;
import java.util.List;

/** Only the test Overworld. The second entry spans the codec domain on all six axes. */
public final class PreviewClimate {
    public static final String CONTROL = "minecraft:plains";
    public static final List<String> LIMITS = List.of("0.25", "0.5", "0.75", "1", "0.1");

    private PreviewClimate() {}

    // Compare in Minecraft's quantized units. A tie across the entire project range is not useful.
    public static boolean selectable(BiomeDistribution d, String limit) {
        return LIMITS.contains(limit) && d.valid()
                && (long) (Float.parseFloat(d.offset) * 10000f) < (long) (Float.parseFloat(limit) * 10000f);
    }

    public static JsonObject source(BiomeProject p, String limit) {
        if (!p.placement.equals("climate") || !CONTROL.equals(p.replacementBiome) || CONTROL.equals(p.id)
                || !selectable(p.distribution, limit)) throw new IllegalArgumentException("Invalid climate comparison");
        var reference = new BiomeDistribution();
        Collections.fill(reference.minimum, "-2");
        Collections.fill(reference.maximum, "2");
        reference.offset = limit;
        var entries = new JsonArray();
        entries.add(p.distribution.climateEntry(p.id));
        entries.add(reference.climateEntry(CONTROL));
        var source = new JsonObject();
        source.addProperty("type", "minecraft:multi_noise");
        source.add("biomes", entries);
        return source;
    }
}
