# Portion 15 — crafting amounts and item safety

## copper backpack has no uncraft recipe (4a7a0216)

The uncraft datapack omitted Sophisticated Backpacks' copper tier. Added copper → leather backpack using
the upstream eight-copper recipe cost, with the same efficiency, contents checks and manual-only rules as
the other backpack tiers. Iron retains its existing leather predecessor: upstream also supports that direct recipe.

The installed-backpack gametest reproduced the missing copper chain before the fix, then passed with the new
recipe. Full build passed. The test checks the lower-tier backpack, copper returns and automation refusal.

Manual check: uncraft a copper backpack at the Salvage Bench; confirm leather backpack and copper materials
match the preview. Repeat with contents/upgrades and confirm those return too.
