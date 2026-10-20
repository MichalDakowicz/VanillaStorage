# Portion 12 — copper mining tools, framed building forms and inventory layout

Includes Portions 1–11. Four Cellar entries plus the direct mining-tool report are handled here. Original
task names and spelling are preserved for testing. No game client is launched by the agent.

## Changes and live checklist

1. Direct request **fix tool used to mine block, as copper is the main material now it should be a pickaxe**:
   all registered mod blocks now prefer a pickaxe, including Storage/Crafting Terminals, Armory Rack,
   Backpack Dock and Storage Monitor. The old four-block axe contribution is empty. Compare pickaxe and axe
   mining in Survival; check drops from each changed block and from Base Coat forms, hub, links and cables.
   No new tool tier or drop restriction is added; a wooden pickaxe is sufficient.
2. **inventory isnt centred in guis** (`5076631a`): open Hub, Terminal and Crafting Terminal. Resize the
   terminal across 9–16 columns. The fixed-width inventory card should center beneath its content panel,
   with its real item slots and label moving together. Equipment and keep buttons stay beside the card.
   Also check Artisan Bench, Armory Rack, Node and Salvage inventory alignment. Put items in the first/last
   inventory and hotbar slots; hover/click targets must follow their visible cells. Check TrashSlot after resize.
3. **armor and offhand have a little of space on the right and below** (`77d8f64f`): check five equipment
   cells in full terminal and backpack terminal side tab. Equal left/right and top/bottom spacing should
   replace the two-pixel imbalance caused by using item coordinates as cell corners. Equip, remove and
   Shift-click armour/offhand items; their native slots and protection rules must remain functional.
4. **inventory slots take textures from texture packs instead of beeing a seperate entity** (`0260d635`):
   enable a resource pack that changes Minecraft container slots. Our inventory, equipment, crafting and
   terminal cells should keep their own recessed frame/palette. Native backpack/workstation UI remains native.
   Test a resource reload and inspect both full and backpack terminal views.
5. **base coat slab and stair dont have the borders** (`8defb726`): place bottom/top/double slabs plus
   straight/inner/outer stairs in all orientations, including upside-down stairs. Every exposed rectangular
   face should show its copper border, including cut edges and treads. Inventory/held icons should match.
   Adjacent full blocks/double slabs still join their frame; half forms retain their own framed faces.

## Verification and limits

Compilation and both datagen runs pass. Five-parent asset checks preserve official 26.2 geometry, culling,
particle references and item transforms while requiring every face to sample all frame edges. Two new pure
geometry regressions check centered cards, following side controls and symmetric visible slot margins.
The new world test checks native mining speed and drop eligibility for every registered mod block.

Full build passed with 342 unit tests, zero failures/errors/skips. All 31 required world tests passed with
the profile's compatibility mods; all 31 also passed without optional mods. Rendering, GUI scale/resource
packs, native input hitboxes and complete-profile play remain user checks above. Tests use baseline
NeoForge 26.2.0.63; the earlier upstream NeoForm error still prevents isolated exact-loader 26.2.0.90 testing.
Protocol remains 9. The final build also passes after source review and model formatting.

## Deployment

Staged at `build/portions/portion-12/vstorage-0.1.0.jar`, source commit
`7976e39ff78bd472d861ebd6e880b77c71508bb0`. The staged jar contains all five framed parents, an empty axe
contribution and pickaxe entries for all changed blocks. Installed on 2026-10-17 at 15:36:54 UTC after the
user closed Minecraft and process/window checks confirmed it was stopped.

Installed SHA-256: `E0B218CA26F09BEEB06F11857796AA99DD81FF1EEE731B62E08A47DB9373D16E`.
Previous jar backup: `build/portions/portion-12/backup-20261017T153654Z/vstorage-0.1.0.jar`.
The manifest records both hashes, the backup and installed state. Profile config and world data were not edited.

Target: `C:\Users\MSI\AppData\Roaming\ModrinthApp\profiles\NeoForge 26.2\mods\vstorage-0.1.0.jar`.
Installation backs up the old jar and verifies the new SHA-256, without editing profile config or world data.
Logs: `build/portion-12-datagen.log`, `build/portion-12-validation.log`,
`build/portion-12-vanilla-validation.log` and `build/portion-12-final-build.log`.

Remaining Cellar work: the previously patched backpack Shift-drag entry still needs live confirmation;
the cyclic-transfer node and workstation storage input/output thoughts are separate feature requests.
