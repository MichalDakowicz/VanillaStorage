# Portion 6 — steady terminal cells and fitted counts

This cumulative build includes Portions 1–5. Install only after the user closes Minecraft.

## Cellar tasks and changes

- **holding shift over an item shouldnt move its place in the terminal** (`c7038c83`):
  Holding Shift preserves the exact resource in each cell in the full terminal and backpack terminal.
  Counts and availability continue updating. Depleted cells stay empty and cannot withdraw something else;
  non-stackable groups retain their member positions too. Release Shift to apply current sorting, new stock,
  crafted-output pins and count-filter changes. Explicit search, sort or group changes rebuild immediately.
- **item count text is too large(overlaps with items next to it)** (`39cd7575`):
  Both network grids draw smaller count labels, measure the active font and fit text plus shadow into the
  sixteen-pixel icon width. Native durability/cooldown decorations stay at their original size. Abbreviations
  extend through T/Q/E for very large counts, and rounding near a unit boundary produces 1M rather than 1000K.
  Hover tooltips continue showing the full exact count.

## Live checklist

1. **holding shift over an item shouldnt move its place in the terminal** (`c7038c83`):
   Sort by Count. Hold Shift and repeatedly click a stack until its count falls below its neighbours, then
   exhaust it. Its cell should stay fixed, become empty, and stop withdrawing; neighbouring items should stay
   in their cells. Release Shift: the list should reorder and compact. Repeat in the backpack terminal.
   Check an expanded group of tools too. Crafting pins should resume at the top after Shift release.
2. **item count text is too large(overlaps with items next to it)** (`39cd7575`):
   Compare adjacent cells containing two-digit, three-digit, thousands and millions counts in both terminals,
   using your normal resource pack and GUI scale. Counts should fit their own icons; hover should give the
   full number. Damaged tools should still show normal durability bars.

## Verification

Eight new game-free regressions cover held identity, depletion, restored stock, new crafted pins, count
filters, initial sync, explicit view changes, unit rounding and count-label width with wide fonts.
Full build passes with 327 unit tests and all 19 isolated game tests passing against the installed profile's
Sophisticated and Inventory Essentials dependencies. `git diff --check` passes. Actual mouse timing and
visual readability remain live checks.
