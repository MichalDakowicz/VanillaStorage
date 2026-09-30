# Artisan Bench ignored linked workstation recipes

Cellar entry `64cdb534`: the crafting planner ignored linked stations, rather than failing to remotely open
the Artisan Bench's own screen.

`VanillaRecipeIndex` only indexed `CraftingRecipe`, so furnace, stonecutter and smithing recipes never reached
the planner. `UpgradeSet.workstationSteps` existed but neither planning nor execution called it. Jobs could
only execute a crafting grid.

The shared recipe snapshot now indexes supported workstation recipes. A request-local view applies the
upgrade, server-config and same-network Tool Link gates. Salvage retains its crafting-table-only recipe view.
Jobs recheck gates and adoption before extracting ingredients. Stonecutting and smithing use matched vanilla
recipes; cooking runs in the actual furnace with actual fuel/time and returns its result before dependent
steps proceed. The feeder supplies fuel during a job but does not touch that job's input/result.

In-flight items remain in the physical furnace if a job is cancelled or its link disappears. Busy furnaces
are not overwritten. Reloading recipes cancels schedules from the previous snapshot before another draw.

## Verification

Six new world regressions cover planner upgrade/config/link gates; stonecutting output counts and smithing
ingredients; upgrade removal after queuing; fuel-fed smelting followed by crafting; link removal during a
cook; and blast furnace/smoker operation with short-lived fuels. The full runner includes 13 mod tests plus
the built-in Minecraft test. All 14 passed, together with 288 unit tests and the full Gradle build. Restoring
the original crafting-only index temporarily made all six new regressions fail; restoring the fix made them
pass again.

## Manual follow-up

With a Workstation Upgrade and Sub-recipe Upgrade installed, link a fueled furnace and keep raw iron in
network storage. Request nine iron nuggets: the plan should include smelting, the furnace should light,
and nine nuggets should return after its ingot is cooked. Repeat with a fuel-only Config Card list.
Check recipe chips and progress messages in the terminal; headless tests do not verify screen layout.
