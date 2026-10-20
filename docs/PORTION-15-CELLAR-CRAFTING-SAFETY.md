# Portion 15 — crafting amounts and item safety

## copper backpack has no uncraft recipe (4a7a0216)

The uncraft datapack omitted Sophisticated Backpacks' copper tier. Added copper → leather backpack using
the upstream eight-copper recipe cost, with the same efficiency, contents checks and manual-only rules as
the other backpack tiers. Iron retains its existing leather predecessor: upstream also supports that direct recipe.

The installed-backpack gametest reproduced the missing copper chain before the fix, then passed with the new
recipe. Full build passed. The test checks the lower-tier backpack, copper returns and automation refusal.

Manual check: uncraft a copper backpack at the Salvage Bench; confirm leather backpack and copper materials
match the preview. Repeat with contents/upgrades and confirm those return too.

## shift click crafting should craft one stack unless double clicked then craft max (a94ae435)

Single shift-click now counts output items, rather than allowing 64 recipe runs: logs → planks stops at 64
planks. Shift-double-click requests the bounded maximum. Whole recipes stay intact (three-item results stop
at 63), and nonstackable results stop at one on a single click. Backpack crafting keeps Core's native
destination preference, consumption and refill, with the same shared amount limit.

Unit tests cover stack sizes, multi-output recipes and the bulk cap. Terminal and installed-backpack gametests
check 32 logs produce 64 planks on the first shift-click and the remaining 64 on the maximum request.

Manual check: in both terminal and backpack, shift-click a replenished plank recipe once, then shift-double-click
the same result. Confirm one stack on a single click, remaining crafts on double-click, and correct destination.
