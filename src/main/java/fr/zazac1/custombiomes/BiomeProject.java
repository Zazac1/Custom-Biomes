package fr.zazac1.custombiomes;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/** Local editor blueprint. Placement and surface plans are not an active world generator. */
public final class BiomeProject {
    private static final Gson GSON = new Gson();
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    public String projectKey = UUID.randomUUID().toString();
    public String id = "custombiomes:biome_" + projectKey.substring(0, 8);
    public String name = "";
    public boolean overridesExisting;
    public String baseBiome = "minecraft:plains";
    public JsonObject baseData = new JsonObject();
    public String temperature = "0.8";
    public String downfall = "0.4";
    public boolean precipitation = true;
    public String waterColor = "#3f76e4";
    public String skyColor = "";
    public String fogColor = "";
    public String grassColor = "";
    public String foliageColor = "";
    public boolean customSurface;
    public String topBlock = "minecraft:grass_block";
    public String underBlock = "minecraft:dirt";
    public String underwaterBlock = "minecraft:gravel";
    public String soilDepth = "3";
    public boolean inheritFeatures = true;
    public List<Feature> addedFeatures = new ArrayList<>();
    public String dimension = "minecraft:overworld";
    public String placement = "replace";
    public String replacementBiome = "minecraft:plains";
    public BiomeDistribution distribution = new BiomeDistribution();

    public record Feature(String id, int step) {}

    /** Detach the native template before editing. A failed selection leaves the draft unchanged. */
    public void applyBase(String biome, JsonObject definition) {
        if (!validId(biome) || definition == null) throw new IllegalArgumentException("Invalid template " + biome);
        BiomeProject probe = new BiomeProject();
        probe.baseData = definition.deepCopy();
        probe.resetBiomeSettings();
        if (!finiteFloat(probe.temperature) || !finiteFloat(probe.downfall) || !color(probe.waterColor, false)
                || !definition.get("has_precipitation").getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException("Invalid template settings for " + biome);
        }
        baseBiome = biome;
        baseData = probe.baseData;
        if (overridesExisting) id = biome;
        temperature = probe.temperature;
        downfall = probe.downfall;
        precipitation = probe.precipitation;
        waterColor = probe.waterColor;
        skyColor = ""; fogColor = ""; grassColor = ""; foliageColor = "";
    }

    // Kept only in memory so edits opened before another save cannot silently overwrite it.
    transient String loadedRevision;
    public BiomeProject copy() {
        BiomeProject copy = GSON.fromJson(GSON.toJson(this), BiomeProject.class);
        copy.loadedRevision = loadedRevision;
        return copy;
    }
    /** Independent unsaved copy; a new identity prevents overwriting the source project. */
    public BiomeProject duplicate() {
        BiomeProject result = copy();
        result.loadedRevision = null;
        result.projectKey = UUID.randomUUID().toString();
        result.id = "custombiomes:biome_" + result.projectKey.substring(0, 8);
        result.overridesExisting = false;
        return result;
    }

    /** Restore biome settings from the captured definition, preserving project and placement identity. */
    public void resetBiomeSettings() {
        if (!hasBase()) throw new IllegalStateException("A complete original definition is required");
        String originalTemperature = baseData.get("temperature").getAsString();
        String originalDownfall = baseData.get("downfall").getAsString();
        boolean originalPrecipitation = baseData.get("has_precipitation").getAsBoolean();
        String originalWater = baseData.getAsJsonObject("effects").get("water_color").getAsString();
        temperature = originalTemperature;
        downfall = originalDownfall;
        precipitation = originalPrecipitation;
        waterColor = originalWater;
        skyColor = ""; fogColor = ""; grassColor = ""; foliageColor = "";
        inheritFeatures = true;
        addedFeatures = new ArrayList<>();
        customSurface = false;
    }
    public String fingerprint() { return GSON.toJson(this); }
    public static boolean validId(String value) {
        if (value == null || !ID.matcher(value).matches()) return false;
        for (String part : value.split("[:/]", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) return false;
        }
        return true;
    }
    public static boolean finiteFloat(String value) {
        try { return value != null && !value.isBlank() && Float.isFinite(Float.parseFloat(value)); }
        catch (NumberFormatException ignored) { return false; }
    }
    public static boolean color(String value, boolean optional) {
        return value != null && ((optional && value.isBlank()) || value.matches("#[0-9a-fA-F]{6}"));
    }

    public boolean hasBase() {
        if (!(baseData != null && baseData.has("features") && baseData.get("features").isJsonArray()
                && baseData.has("effects") && baseData.get("effects").isJsonObject()
                && baseData.getAsJsonObject("effects").has("water_color"))) return false;
        for (var step : baseData.getAsJsonArray("features")) {
            if (!step.isJsonArray()) return false;
            for (var feature : step.getAsJsonArray()) if (!feature.isJsonObject()
                    && (!feature.isJsonPrimitive() || !feature.getAsJsonPrimitive().isString())) return false;
        }
        return true;
    }

    public boolean wellFormed() {
        return java.util.stream.Stream.of(projectKey, id, name, baseBiome, temperature, downfall, waterColor,
                        skyColor, fogColor, grassColor, foliageColor, topBlock, underBlock, underwaterBlock,
                        soilDepth, dimension, placement, replacementBiome).allMatch(java.util.Objects::nonNull)
                && hasBase() && validId(id) && validId(baseBiome) && (!overridesExisting || id.equals(baseBiome))
                && validId(topBlock) && validId(underBlock)
                && validId(underwaterBlock) && validId(dimension) && validId(replacementBiome)
                && finiteFloat(temperature) && finiteFloat(downfall) && color(waterColor, false)
                && distribution != null && distribution.valid() && List.of("replace", "single", "climate", "checkerboard").contains(placement)
                && color(skyColor, true) && color(fogColor, true) && color(grassColor, true) && color(foliageColor, true)
                && addedFeatures != null && addedFeatures.stream().allMatch(feature -> feature != null
                && validId(feature.id()) && feature.step() >= 0 && feature.step() < 11);
    }

    /** Shared offline checks. Availability is decided separately against the target registry. */
    public JsonObject checkedDefinition() throws IOException {
        if (!wellFormed() || projectKey.isBlank() || name.isBlank() || id.length() > 200)
            throw new IOException("Invalid biome project or resource identifier: " + id);
        if (customSurface) {
            try {
                int depth = Integer.parseInt(soilDepth);
                if (depth < 1 || depth > 16) throw new NumberFormatException();
            } catch (NumberFormatException error) { throw new IOException(id + ": soilDepth outside 1..16"); }
        }
        var used = new HashSet<String>();
        if (inheritFeatures) {
            for (var step : baseData.getAsJsonArray("features")) {
                for (var feature : step.getAsJsonArray()) {
                    if (feature.isJsonPrimitive()) used.add(feature.getAsString());
                }
            }
        }
        for (Feature feature : addedFeatures) {
            if (!used.add(feature.id())) throw new IOException(id + ": duplicate placed feature " + feature.id());
        }
        if (!baseData.has("carvers") || !(baseData.get("carvers").isJsonArray()
                || (baseData.get("carvers").isJsonPrimitive() && baseData.getAsJsonPrimitive("carvers").isString()))) {
            throw new IOException(id + ": missing or invalid carvers");
        }
        if (baseData.has("attributes") && !baseData.get("attributes").isJsonObject())
            throw new IOException(id + ": invalid attributes");
        return biomeJson();
    }

    /** A 26.3 biome document; generation settings stay in their own blueprint sections. */
    public JsonObject biomeJson() {
        if (!hasBase() || !finiteFloat(temperature) || !finiteFloat(downfall)) {
            throw new IllegalStateException("A complete base biome and finite climate values are required");
        }
        JsonObject biome = baseData.deepCopy();
        biome.addProperty("temperature", Float.parseFloat(temperature));
        biome.addProperty("downfall", Float.parseFloat(downfall));
        biome.addProperty("has_precipitation", precipitation);
        JsonObject effects = biome.getAsJsonObject("effects");
        effects.addProperty("water_color", waterColor);
        if (!grassColor.isBlank()) effects.addProperty("grass_color", grassColor);
        if (!foliageColor.isBlank()) effects.addProperty("foliage_color", foliageColor);
        JsonObject attributes = biome.has("attributes") ? biome.getAsJsonObject("attributes") : new JsonObject();
        if (!skyColor.isBlank()) attributes.addProperty("minecraft:visual/sky_color", skyColor);
        if (!fogColor.isBlank()) attributes.addProperty("minecraft:visual/fog_color", fogColor);
        biome.add("attributes", attributes);
        JsonArray features = inheritFeatures ? biome.getAsJsonArray("features") : new JsonArray();
        if (!inheritFeatures) while (features.size() < 11) features.add(new JsonArray());
        for (Feature feature : addedFeatures) {
            if (feature.step() < 0 || feature.step() >= 11) throw new IllegalArgumentException("Invalid decoration step");
            while (features.size() <= feature.step()) features.add(new JsonArray());
            features.get(feature.step()).getAsJsonArray().add(feature.id());
        }
        biome.add("features", features);
        return biome;
    }

    public boolean containsFeature(String feature) {
        if (addedFeatures.stream().anyMatch(value -> value.id().equals(feature))) return true;
        if (inheritFeatures && hasBase()) {
            for (var step : baseData.getAsJsonArray("features")) {
                for (var value : step.getAsJsonArray()) if (value.isJsonPrimitive() && value.getAsString().equals(feature)) return true;
            }
        }
        return false;
    }
}
