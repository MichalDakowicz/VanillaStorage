# Portion 1 — crafting and inventory

Deployment target: `C:\Users\MSI\AppData\Roaming\ModrinthApp\profiles\NeoForge 26.2\mods`

The jar is staged in `build/portions/portion-01/`. Install only after the user confirms the game is closed.
Keep the previous jar outside `mods` for rollback. Do not run `deployJar` while the game is running.

## Changes

- **shapeless crafting wants an item in top right that is jothing and says not in the network or in your inventory even if the rest are present** (`d142d7fb`):
  JEI missing-ingredient highlights now follow JEI's centred and compact shapeless display.
  Ingredient assignment reconsiders earlier choices when a broad ingredient competes with a specific one.
- **items in craft from jei craft font refill yet they act like they are in slots when user tries to craft something else** (`81833393`):
  JEI transfer replaces the old pattern, reuses real grid inputs, returns unused leftovers, and
  rolls back incomplete sets. Existing grid items count toward client-side availability too.
- **items go into user inventory after reopening the grid making them widmo igems that di t exist really** (`623b37b5`):
  Closing the client menu no longer returns mirrored crafting inputs to the local inventory.
  The server alone saves or returns these items, preventing phantom stacks after reopening.
- **place crafted items using autocraft on top of storage until reopen** (`d4fa3d34`):
  The user's requested behaviour is to pin newly autocrafted outputs at the top until reopening.
  Pins begin on the first successful root craft, apply to terminal and backpack views, and survive resyncs.
  Intermediate products are not pinned. Network protocol version is 3 because of the new output notice.

## Automated checks

The stale-grid regression failed before the fix because an unrelated dirt stack remained in the new recipe.
The non-server close regression failed before the fix because mirrored inputs moved into inventory/storage.
Both now pass. Regression coverage includes complete-set rollback, max transfer, item conservation, automatic
refill, saved-grid reopening, JEI layout mapping, overlapping ingredient choices, and temporary pin ordering.

Run `gradlew build runGameTestServer -PvstorageSophisticatedTests --offline` for the final build and isolated
game tests with Sophisticated Backpacks/Core/Storage. These runs use `build/sophisticated-gametest`, not the
user's live Modrinth profile. Automated results do not establish visual correctness in a real client.

## Small manual test pass

1. `623b37b5`: Put ingredients in the crafting terminal grid. Close and reopen several times. Grid should persist;
   player inventory should gain no extra or unclickable copies.
2. `81833393`: Transfer one JEI recipe, then a different recipe with ingredients in different cells. Old unrelated cells
   should clear, reusable inputs should move, and leftovers should return to storage. Try with insufficient
   materials too: the original grid should remain usable.
3. `81833393`: Craft once, then shift-craft. Ingredients should refill while available. Check grid, inventory and chest
   counts for loss or duplication, including shift-transfer with a nearly empty network.
4. `d142d7fb`: Try a three- or four-ingredient shapeless recipe with everything present. Then remove one ingredient:
   JEI should highlight that ingredient rather than an empty top-right cell. Try an ingredient with broad
   alternatives beside one that requires a specific item.
5. `d4fa3d34`: Autocraft two different outputs. Each new output should rise to the top, newest first; search should
   still filter them. Close and reopen: ordinary sorting should return. Repeat in the backpack terminal.

Results are pending the user's live playtest. Other Cellar issues remain for later portions.
