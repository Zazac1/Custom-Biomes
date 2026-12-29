# Custom Biomes

Design biome definitions inside Minecraft, organize them by world and export a datapack. Start with a vanilla biome or a compatible installed template. Adjust colors, precipitation and decorations, then review the result before saving.

[Modrinth](https://modrinth.com/mod/custom-biomes) · [Report an issue](https://github.com/Zazac1/Custom-Biomes/issues) · [Changelog](CHANGELOG.md)

## Which version do I have?

| Minecraft Java | Loader | Version | Features |
| --- | --- | --- | --- |
| 26.3 | Fabric | [0.1.0-beta.1+26.3](https://modrinth.com/mod/custom-biomes/version/akwabDZZ) | Submitted beta. Local projects, surface and placement plans, biome definition ZIPs |
| 26.3 | Fabric | 0.1.0-ui.3+26.3 | Development source. Adds a guided example, project transfer, loaded registry comparison and playable test worlds |

The screenshots show this development branch. The Modrinth beta has a different interface and its surface preview is schematic.

![Saved climate ranges, comparison threshold, test name and seed](docs/images/climate.png)

## Install

1. Use Minecraft Java 26.3 with Java 25 and Fabric Loader 0.20.1 or later.
2. Install [Fabric API](https://modrinth.com/mod/fabric-api) for 26.3. Tested with 0.165.0+26.3.
3. Put one Custom Biomes mod JAR in the instance’s `mods` directory. The sources archive is for developers.
4. Open the editor from [Mod Menu](https://modrinth.com/mod/modmenu) if installed, the title shortcut without Mod Menu, or the singleplayer pause menu. Mod Menu 21.0.0 and Custom Dimensions are optional.

## Create and share

Choose a global or per-world library, then create a biome. Use a unique identifier such as `grove:cedar_grove`. Save your project and export its definition from the library. Exports appear in `custombiomes/exports`. A library target helps organize projects. Saving leaves the world alone.

The standard ZIP contains biome definitions. A dimension’s generator must select the new ID for it to appear. Surface plans and distribution rules stay out of this ZIP. To test a datapack manually, back up the world, close it, use a disposable copy and reopen it with the pack enabled. Keep all required mods and packs. A replacement can change the look of existing chunks. Removing referenced IDs may prevent a world from opening.

## Try terrain in the development build

Open **Library → Play preview** from the title screen with a saved new biome and a custom surface. Choose a checkerboard for a controlled comparison or test six climate ranges against plains. [Follow the worked example](docs/preview.md) to compare seeds, altitudes and saved copies.

![Test world confirmation with custom surface materials](docs/images/confirmation.png)

## Compatibility and development

This is a local editor. It has no remote multiplayer editing channel. Custom Dimensions can use namespaced biome identifiers through Minecraft’s registry. The [example pack](docs/interop/v1/pack/) and [separate dimension example](docs/interop/v1/dimension.json) document that boundary. Each mod works on its own.

Use JDK 25. On Windows run `gradlew.bat build`, or run `./gradlew build` on Linux. For isolated checks run `./gradlew -PsmokeValidation verifyBiomeCore verifyTutorialTools verifyMenuLayout`. The client smoke tests live in a separate source set excluded from the mod. See [preview checks](docs/preview.md#reproduce-the-checks) for the in-game scenario.

Created by Zazac1 · [MIT](LICENSE) · [Custom family](https://modrinth.com/collection/A8UoEtAf)

The globe, save and settings icons come from Custom Recipe by Zazac1 under the MIT license. The Gradle Wrapper carries its own license. Screenshots show the mod running in Minecraft.

Minecraft is a trademark of Mojang Studios. This independent project is unaffiliated with Mojang or Microsoft.
