# Playable previews on Fabric 26.3

These steps apply to UI.3. The Modrinth beta only previews a schematic.

## Compare climate ranges

1. From the title screen create a new biome with a unique ID outside the `minecraft` namespace. Start from plains and disable inherited decorations for a clearer comparison. Enable a custom surface. Choose red concrete on top, purple concrete below and orange concrete underwater.
2. In **World → Planned mode**, select **Add a climate range**. Set temperature to −1 through 0.2 and depth to −0.08 through 0.08. Keep the four other axes at −1 through 1 and set the distance penalty to 0.125. Enter decimals with a dot. The climate selector is separate from the biome’s weather.
3. Review the project and save the library. From **Library → Play preview**, keep the plains threshold at 0.25, enter seed `58321` and give the test a new name. The filename accepts 1–32 ASCII letters, numbers, underscores and hyphens. Check the destination under `saves/CB-` and confirm creation.
4. Fly or use `/locate biome grove:cedar_grove` with your own ID. Try X −256, Z −512 at Y 64, then compare higher and lower positions. With seed `-90731`, try X −512, Z −256. Use F3 to inspect the local biome. Displayed block biomes can vary near a boundary.
5. Save and quit normally. In the same client session, keep the same project, biome definition, seed, intervals, penalty and threshold. You can change just the surface. Choose **Copy test world** and a different name. The assistant backs up the last closed test world and opens the copy. Only newly generated chunks use changed surface rules. Keep the pack installed.

## What Minecraft compares

The test Overworld uses an explicit two-entry `minecraft:multi_noise` source. The first entry carries the six saved intervals and penalty. The plains entry spans −2 to 2 on every axis. Its penalty is the chosen threshold (0.1, 0.25, 0.5, 0.75 or 1). Within that domain Minecraft compares the sum of squared distances to the project intervals plus its squared penalty against the squared threshold. Minecraft resolves ties. The test refuses a penalty at or above the threshold in quantized units.

A larger threshold favors the project. A broad range can dominate. A narrow or distant range can disappear. Results vary with the seed and height. These values do not prescribe a percentage of land. This test replaces the usual Overworld biome competition only inside a dedicated test world. It does not merge entries into a vanilla preset or the selected library world.

For a checkerboard, choose the second biome and scale in the editor. Each square spans `16 × 2^scale` blocks. Single and replacement placement plans fall back to a scale-2 checkerboard against plains. Existing biome overrides cannot launch previews.

## Safety and scope

The game generates terrain after confirmation. The test uses Creative, peaceful difficulty, commands and no structures. It requires the custom pack in the test folder. Reopening loads the saved generator. Resource reload cannot switch the generator. Copying is limited to the last recognized test in the same session with an unchanged private pack, a valid marker, no additional packs or links, at most 512 MiB and 20,000 entries. The assistant refuses existing destinations. It does not install packs into arbitrary saves.

## Reproduce the checks

From the repository root with Java 25, first run the Gradle checks in the README to populate dependencies. With the Fabric development runtime cached, use PowerShell 7 and run `./validation/test-ui-flow.ps1 -Scenario climate -Language en_us`. This opens a real client in a fresh test directory, generates two worlds, opens a backup copy, records counts and checks persisted regions. Run `-Scenario preview` separately to test the checkerboard. Both scenarios need Python 3, a graphics session and disk space. Local integration scenarios for other mods may require additional fixtures.
