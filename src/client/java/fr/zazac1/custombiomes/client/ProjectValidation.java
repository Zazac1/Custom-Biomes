package fr.zazac1.custombiomes.client;

import fr.zazac1.custombiomes.BiomeProject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/** Same target checks for manual edits and incoming projects. */
final class ProjectValidation {
    private ProjectValidation() {}

    record Missing(String type, String id) {}

    static Missing missing(BiomeProject p, WorldgenCatalog catalog) {
        if (!catalog.hasBiome(p.baseBiome)) return new Missing("base", p.baseBiome);
        if (!catalog.hasDimension(p.dimension)) return new Missing("dimension", p.dimension);
        if ((p.placement.equals("replace") || p.placement.equals("checkerboard")) && !catalog.hasBiome(p.replacementBiome))
            return new Missing("replacement", p.replacementBiome);
        for (var f : p.addedFeatures) if (!catalog.hasFeature(f.id())) return new Missing("palette.features", f.id());
        if (p.customSurface) for (String id : java.util.List.of(p.topBlock, p.underBlock, p.underwaterBlock)) {
            Identifier key = Identifier.tryParse(id);
            if (key == null || !BuiltInRegistries.BLOCK.containsKey(key)) return new Missing("palette.blocks", id);
        }
        return null;
    }
    static String validate(BiomeProject draft, WorldgenCatalog catalog) {
        if (draft.name.isBlank()) return "custombiomes.editor.error.name";
        if (!BiomeProject.validId(draft.id)) return "custombiomes.editor.error.id";
        if (draft.overridesExisting) {
            if (!draft.id.equals(draft.baseBiome) || !catalog.hasBiome(draft.id)) return "custombiomes.editor.error.override";
        } else if (catalog.hasBiome(draft.id)) return "custombiomes.editor.error.exists";
        if (!catalog.hasBiome(draft.baseBiome) || !draft.hasBase()) return "custombiomes.editor.error.base";
        if (!BiomeProject.finiteFloat(draft.temperature) || !BiomeProject.finiteFloat(draft.downfall)) return "custombiomes.editor.error.climate";
        if (!BiomeProject.color(draft.waterColor, false) || !BiomeProject.color(draft.skyColor, true)
                || !BiomeProject.color(draft.fogColor, true) || !BiomeProject.color(draft.grassColor, true)
                || !BiomeProject.color(draft.foliageColor, true)) return "custombiomes.editor.error.color";
        if (draft.customSurface) {
            for (String id : java.util.List.of(draft.topBlock, draft.underBlock, draft.underwaterBlock)) {
                Identifier block = Identifier.tryParse(id);
                if (block == null || !BuiltInRegistries.BLOCK.containsKey(block)) return "custombiomes.editor.error.block";
            }
            try {
                int depth = Integer.parseInt(draft.soilDepth);
                if (depth < 1 || depth > 16) return "custombiomes.editor.error.depth";
            } catch (NumberFormatException ignored) { return "custombiomes.editor.error.depth"; }
        }
        java.util.Set<String> used = new java.util.HashSet<>();
        if (draft.inheritFeatures) for (var step : draft.baseData.getAsJsonArray("features")) {
            for (var feature : step.getAsJsonArray()) if (feature.isJsonPrimitive()) used.add(feature.getAsString());
        }
        for (BiomeProject.Feature feature : draft.addedFeatures) {
            if (!catalog.hasFeature(feature.id()) || feature.step() < 0 || feature.step() >= 11
                    || !used.add(feature.id())) return "custombiomes.editor.error.feature";
        }
        if (!catalog.hasDimension(draft.dimension) || ((draft.placement.equals("replace") || draft.placement.equals("checkerboard"))
                && !catalog.hasBiome(draft.replacementBiome))) return "custombiomes.editor.missing";
        if (!BiomeProject.validId(draft.dimension) || !BiomeProject.validId(draft.replacementBiome)
                || draft.distribution == null || !draft.distribution.valid()) return "custombiomes.distribution.invalid";
        return "";
    }

}
