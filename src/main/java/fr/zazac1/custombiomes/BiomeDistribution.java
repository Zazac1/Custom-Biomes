package fr.zazac1.custombiomes;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;

/** Local distribution plan. Climate parameters are selection distances, never spawn probabilities. */
public final class BiomeDistribution {
    public static final List<String> AXES = List.of("temperature", "humidity", "continentalness", "erosion", "depth", "weirdness");
    public List<String> minimum = new java.util.ArrayList<>(java.util.Collections.nCopies(6, "-1"));
    public List<String> maximum = new java.util.ArrayList<>(java.util.Collections.nCopies(6, "1"));
    public String offset = "0";
    public String checkerboardScale = "2";

    public boolean valid() {
        if (minimum == null || maximum == null || minimum.size() != 6 || maximum.size() != 6) return false;
        for (int i = 0; i < 6; i++) {
            if (!between(minimum.get(i), -2, 2) || !between(maximum.get(i), -2, 2)
                    || Float.parseFloat(minimum.get(i)) > Float.parseFloat(maximum.get(i))) return false;
        }
        if (!between(offset, 0, 1)) return false;
        try { int scale = Integer.parseInt(checkerboardScale); return scale >= 0 && scale <= 12; }
        catch (NumberFormatException | NullPointerException ignored) { return false; }
    }

    private static boolean between(String value, float minimum, float maximum) {
        return BiomeProject.finiteFloat(value) && Float.parseFloat(value) >= minimum && Float.parseFloat(value) <= maximum;
    }

    /** One entry to merge into an explicit multi-noise source, not a complete replacement source. */
    public JsonObject climateEntry(String biome) {
        if (!valid() || !BiomeProject.validId(biome)) throw new IllegalStateException("Invalid distribution plan");
        JsonObject parameters = new JsonObject();
        for (int i = 0; i < 6; i++) {
            JsonArray range = new JsonArray();
            range.add(Float.parseFloat(minimum.get(i))); range.add(Float.parseFloat(maximum.get(i)));
            parameters.add(AXES.get(i), range);
        }
        parameters.addProperty("offset", Float.parseFloat(offset));
        JsonObject entry = new JsonObject(); entry.addProperty("biome", biome); entry.add("parameters", parameters);
        return entry;
    }

    public JsonObject source(String mode, String biome, String alternate) {
        if (!valid() || !BiomeProject.validId(biome) || !BiomeProject.validId(alternate)) throw new IllegalStateException("Invalid distribution plan");
        JsonObject source = new JsonObject();
        if (mode.equals("single")) {
            source.addProperty("type", "minecraft:fixed"); source.addProperty("biome", biome);
        } else if (mode.equals("checkerboard")) {
            source.addProperty("type", "minecraft:checkerboard");
            JsonArray biomes = new JsonArray(); biomes.add(biome); if (!biome.equals(alternate)) biomes.add(alternate);
            source.add("biomes", biomes); source.addProperty("scale", Integer.parseInt(checkerboardScale));
        } else throw new IllegalArgumentException("This mode requires the original dimension source");
        return source;
    }
}
