# Portion 4 — backpack return, uncraft and drag transfers

This cumulative build includes Portions 1–3. Install only after the user closes Minecraft.

## Cellar tasks and changes

- **crafting terminal from within backpack has no way to reopenbackpack with a button** (`d4f91e02`):
  A **B — Return to backpack** button appears on the full terminal opened from a backpack. It restores that
  same backpack, survives terminal resize, and carries search text back. A different pack placed in the old
  slot is refused. Ordinary wall/held terminals have no return button.
- **backpack salvage doesnt work** (`812b27b6`):
  Added missing **Uncraft** recipes for base, iron, gold, diamond and netherite backpacks. One confirmation
  steps down one tier; base tears down into leather/string. The user's note, **also emty them out automatically
  but warn the user that has contents**, is handled by a pre-commit contents/upgrades warning and automatic
  unloading on confirmed Uncraft. Items and installed upgrades retain components; full storage falls back
  to player inventory, then the floor. Preview never empties anything, and automation cannot uncraft backpacks.
  Linked-storage backpacks require unlinking first, protecting the shared group inventory.
- **no config option for shift clicking items into system instead of backpack** (`ce5eadff`):
  Inventory Essentials **shift-drag** now follows B/S destination selection too. Its direct native quick-move
  calls are redirected before backpack prediction. System transfers remain single-slot moves; partial/full
  refusals stay in their source slot. Backpack selection keeps native handling.

## Verification

The full build and 319 unit tests pass. All 19 game tests pass with installed Sophisticated mods. The real
backpack test covers return after resize, replacement-pack refusal, saved crafting inputs, all five tier
recipes, warning-before-confirmation, untouched preview contents, unloading named cargo and a linked upgrade,
full storage fallback and repeated-commit protection. Dedicated-server startup without Sophisticated is
checked separately to cover optional recipes and the client-only mixin. Tests also run with the exact live
profile jars: Backpacks 3.26.9.2191, Core 1.5.6.2385, Storage 1.5.117.2157, Inventory Essentials 26.2.0.6
and Balm 26.2.0.9. The newer linked-backpack refusal is exercised in that run.

Headless tests do not verify button placement or Inventory Essentials mouse gestures. Those remain live checks.

The user subsequently confirmed ordinary Shift-click works but Shift-drag still enters the backpack with
System selected. That transfer task is reopened; see `PORTION-05-DRAG-HOTFIX.md` for the missed screen path.

## Short live checklist

1. **crafting terminal from within backpack has no way to reopenbackpack with a button** (`d4f91e02`):
   Open your backpack terminal, enter a search and use Swap. Resize the full terminal, then use its **B**
   return button. Confirm the same backpack and its crafting inputs return. Also check ordinary held/wall
   terminals do not show B.
2. **backpack salvage doesnt work** (`812b27b6`):
   At the Salvage Bench, select **Uncraft**. Queue a filled iron-or-higher backpack with one installed upgrade.
   Confirm the contents warning appears and preview leaves the pack untouched. Confirm Uncraft: cargo and
   upgrade should return intact, alongside one lower-tier pack and tier materials. Repeat with a base backpack
   to check teardown. With storage/inventory full, verify overflow appears beside the bench without losses.
3. **no config option for shift clicking items into system instead of backpack** (`ce5eadff`):
   With Inventory Essentials installed and **S** selected, hold its drag-transfer key and drag over several
   player inventory stacks. They should enter the system. Check partial/full network refusals stay in their
   slots. Select **B** and repeat: they should enter the backpack. Close the terminal tab and confirm native
   transfer returns. Normal carried-stack dragging should still distribute items normally.

Remaining Cellar bugs stay queued for later portions, including the Tool Link grindstone and workstation/UI reports.
