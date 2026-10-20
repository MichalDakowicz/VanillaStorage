# Portion 5 — backpack Shift-drag hotfix

This cumulative build includes Portions 1–4. Install only after the user closes Minecraft.

## Cellar task

**no config option for shift clicking items into system instead of backpack** (`ce5eadff`)

The user reports that ordinary Shift-click obeys **S**, while Shift-drag still sends items into the backpack.
The live profile has both Inventory Essentials and Mouse Tweaks. Portion 4 covered Inventory Essentials'
game-mode quick-move calls, but Mouse Tweaks invokes the screen directly. Sophisticated Core overrides that
screen method, predicts the backpack move and sends its own packet, bypassing the previous hook.

Added an optional client-only hook at Core's screen entrypoint, before prediction and packet sending. Both
routes use the existing per-slot System transfer and server validation. Selecting B/S still moves nothing;
partial or refused System transfers stay in their source slots. Up to twelve accepted transfers log their
entrypoint each launch, providing evidence for the live retest. The missed path is verified in source and
installed signatures; whether it caused this particular gesture failure awaits that retest.

## Live check

1. **no config option for shift clicking items into system instead of backpack** (`ce5eadff`): select **S**,
   hold Shift and drag across several player inventory stacks using the same gesture that failed before.
   All accepted items should enter the system. Ordinary Shift-click should continue working.
2. Select **B** and repeat: items should enter the backpack. Return to **S** and try a stack the network
   refuses or only partly accepts; the remainder should stay in its player slot.
3. Close the terminal tab: native backpack transfer should return. Normal dragging of a carried stack
   should still distribute items normally.

## Verification

Full build passed, with 319 unit tests and all 19 isolated game tests passing against the installed profile's
Sophisticated Backpacks, Core and Storage, Inventory Essentials and Balm jars. `git diff --check` passed.
The compiled jar contains both client hooks and the updated mixin configuration. Headless tests cannot verify
client mouse gestures or apply client-only mixins; those remain the user's live check.
