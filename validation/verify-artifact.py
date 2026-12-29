"""Check translations, metadata and production/test separation using only the stdlib."""

import argparse
import json
from pathlib import Path
import re
import struct
import zipfile

ROOT = Path(__file__).resolve().parents[1]


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"Duplicate JSON key: {key}")
        result[key] = value
    return result


def parse(text):
    return json.loads(text, object_pairs_hook=unique_object)


def main():
    props = dict(line.split("=", 1) for line in (ROOT / "gradle.properties").read_text().splitlines()
                 if "=" in line and not line.startswith("#"))
    parser = argparse.ArgumentParser()
    parser.add_argument("--candidate", help="Verify a distinct local UI candidate in build/ui-candidate")
    args = parser.parse_args()
    folder = ROOT / "build/libs"
    if args.candidate:
        assert re.fullmatch(r"[0-9.]+-ui\.[0-9]+\+26\.3", args.candidate)
        props["mod_version"] = args.candidate
        folder = ROOT / "build/ui-candidate"
    resource_root = ROOT / "src/main/resources"
    languages = {}
    for locale in ("en_us", "en_gb", "fr_fr", "es_es"):
        languages[locale] = parse((resource_root / f"assets/custombiomes/lang/{locale}.json").read_text(encoding="utf-8"))
    baseline = languages["en_us"]
    assert baseline, "No translations"
    for locale, values in languages.items():
        assert values.keys() == baseline.keys(), f"Translation keys differ: {locale}"
        for key, value in values.items():
            assert isinstance(value, str) and value.strip(), f"Empty translation: {locale}/{key}"
            assert re.findall(r"%(?:\d+\$)?[sd]", value) == re.findall(r"%(?:\d+\$)?[sd]", baseline[key]), key
    used = set()
    for path in (ROOT / "src/client/java").rglob("*.java"):
        used.update(key for key in re.findall(r'"(custombiomes\.[a-z_.]+)"', path.read_text(encoding="utf-8")) if not key.endswith('.'))
    # Explicitly enumerate dynamic key families, so concatenation cannot hide a missing translation.
    used.update(f'custombiomes.distribution.{family}.{mode}' for family in ('mode', 'hint')
                for mode in ('replace', 'single', 'climate', 'checkerboard'))
    used.update(f'custombiomes.distribution.{axis}{suffix}'
                for axis in ('temperature', 'humidity', 'continentalness', 'erosion', 'depth', 'weirdness')
                for suffix in ('', '.min', '.max'))
    used.update(f'custombiomes.discovery.tab.{kind}' for kind in ('biomes', 'dimensions', 'features'))
    used.update("custombiomes.guide." + step for step in
                "target global create base water check add save zip done step begin later skip later_hint skip_hint resume start replay complete saved title failed unavailable again finish next previous quit".split())
    used.update("custombiomes.registry." + key for key in "match diff absent unknown note".split())
    used.update("custombiomes.transfer." + key for key in
                "json json_note zip_note title path hint read add invalid busy conflict preview failed written copied missing".split())
    used.update("custombiomes.preview." + key for key in
                "seed invalid_seed limit limit_hint comparison explain confirm_climate penalty climate_copy".split())
    assert used <= baseline.keys(), f"Missing keys: {used - baseline.keys()}"
    print(f"PASS translations: {len(baseline)} keys x {len(languages)} languages, no duplicates or blanks")

    jar_path = folder / f"custombiomes-{props['mod_version']}.jar"
    with zipfile.ZipFile(jar_path) as jar:
        names = jar.namelist()
        metadata = parse(jar.read("fabric.mod.json"))
        assert metadata["id"] == props["mod_id"] == "custombiomes"
        assert metadata["version"] == props["mod_version"]
        assert metadata["depends"]["minecraft"] == props["minecraft_version"] == "26.3"
        assert metadata["depends"]["java"] == ">=25"
        assert metadata["depends"]["fabricloader"] == f">={props['loader_version']}"
        assert "modmenu" not in metadata["depends"] and "modmenu" in metadata["suggests"]
        assert metadata["icon"] in names
        assert "LICENSE_custombiomes" in names
        for texture in ("save", "settings", "pause_button", "world_globe"):
            assert f"assets/custombiomes/textures/gui/{texture}.png" in names
        icon = jar.read(metadata['icon'])
        assert struct.unpack('>II', icon[16:24]) == (1024, 1024), 'Expected the provided runtime logo'
        assert icon == jar.read('assets/custombiomes/textures/gui/pause_button.png'), 'Menu logo differs from approved runtime logo'
        assert icon != jar.read('assets/custombiomes/textures/gui/world_globe.png'), 'Generic globe must remain separate from branding'
        for entrypoint in metadata["entrypoints"].values():
            for class_name in entrypoint:
                assert class_name.replace(".", "/") + ".class" in names, class_name
        assert metadata["mixins"] == [{"config": "custombiomes.client.mixins.json", "environment": "client"}]
        mixins = parse(jar.read("custombiomes.client.mixins.json"))
        assert mixins["compatibilityLevel"] == "JAVA_25" and not mixins.get("mixins")
        for class_name in mixins["client"]:
            assert (mixins["package"] + "." + class_name).replace(".", "/") + ".class" in names
        for name in names:
            assert not name.startswith('data/custombiomes_smoke/'), f'Test fixture leaked into JAR: {name}'
            assert "/smoke/" not in name and "gametest" not in name.lower(), f"Test leaked into JAR: {name}"
            assert not any(helper in name for helper in ("ClimateChecks", "PreviewChecks", "WorldUiChecks", "BiomeEditorChecks", "BiomeLibraryChecks", "BiomeOverrideChecks", "DatapackExportChecks", "DiscoveryUiChecks", "PartnerUiChecks", "GuideChecks", "TutorialFixture", "TutorialToolChecks")), f"UI test helper leaked into JAR: {name}"
            assert not name.startswith("META-INF/jars/"), f"Unexpected nested dependency: {name}"
            if name.endswith(".class"):
                assert struct.unpack(">H", jar.read(name)[6:8])[0] == 69, f"Wrong Java class version: {name}"
        if args.candidate:
            for source in ("main", "client"):
                root = ROOT / "build/classes/java" / source
                for file in root.rglob("*.class"):
                    assert jar.read(file.relative_to(root).as_posix()) == file.read_bytes(), file
            print("PASS candidate class files match the tested main and client outputs")
        for locale, expected in languages.items():
            assert parse(jar.read(f"assets/custombiomes/lang/{locale}.json")) == expected
    sources_path = folder / f"custombiomes-{props['mod_version']}-sources.jar"
    with zipfile.ZipFile(sources_path) as jar:
        assert not any("/smoke/" in name or any(helper in name for helper in ("ClimateChecks", "PreviewChecks", "WorldUiChecks", "BiomeEditorChecks", "BiomeLibraryChecks", "BiomeOverrideChecks", "DatapackExportChecks", "DiscoveryUiChecks", "PartnerUiChecks", "GuideChecks", "TutorialFixture", "TutorialToolChecks"))
                       or name.startswith('data/custombiomes_smoke/') for name in jar.namelist()), "Test sources leaked into sources JAR"
    print("PASS production JAR: identity, Java 25, entrypoints, resources, client-only mixins, optional Mod Menu")
    print("PASS isolation: no test classes/resources in production or sources JAR; no bundled optional mods")


if __name__ == "__main__":
    main()
