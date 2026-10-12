# Portion 2 — backpack terminal and controls

This cumulative build includes Portion 1. Install only after the player closes Minecraft.

## Changes

- **backpoack upgrade isnt a crafting terminal aftter full terminal open** (`53767fd4`):
  Backpack swap and small-window fallback open a crafting terminal. Resizing it preserves crafting mode and
  its wireless session. Previously both paths could open a storage-only terminal.
- **no config option for shift clicking items into system instead of backpack** (`ce5eadff`):
  New client setting **Shift-click into network from backpack** (`terminal.backpackShiftClickToNetwork`, off
  by default). With the terminal tab open, player inventory shift-clicks deposit into the linked network.
  Partial and full refusals remain in the original slot. Closed tabs keep normal backpack handling.
  Ctrl+Shift retains Sophisticated's separate gesture. Keep toggles still govern bulk deposit.
- **buttons in the side keep their set place instead of adjusting to whats availible** (`b9fcf753`):
  Standalone and backpack action rails close gaps when Craft is unavailable, restoring its tile when an
  Artisan Bench becomes available.
- **there is no option to unsync jei from terminal search** (`4eaa1259`, already available):
  JEI search sync already has a setting: **Mods → Vanilla Storage → Config → Client → Terminal → Sync with
  recipe viewer**. Turn it off to search the terminal and JEI independently.

## Validation

The installed Sophisticated backpack integration test covers swap, resize, live wireless session and session
cleanup, successful and partial deposits, full-network refusal, stale IDs, invalid slots, occupied cursor,
closed tabs, lost reach, locked backpack owner and generated crafting results. Unit tests and full build run
before staging. Visual input and rail movement still require the checks below.

## Short live checklist

1. `53767fd4`: From the backpack terminal, use Swap. Confirm the standalone terminal has its 3×3 grid. Resize and craft
   again. Also try the fallback by increasing GUI scale until the side window cannot fit.
2. `ce5eadff`: Enable **Shift-click into network from backpack** in the client config. Open the linked terminal tab;
   shift-click a player inventory stack. Confirm it reaches the network. Close the tab and confirm ordinary
   backpack shift-click works. Disable the option and confirm ordinary behavior with the tab open too.
3. `ce5eadff`: Leave space for only part of a stack, then shift-click it. Confirm exactly the accepted amount moves and
   the rest stays in its original slot. With storage full or out of wireless range, confirm the stack stays.
4. `b9fcf753`: Remove/reconnect the Artisan Bench. In both terminal views, confirm Deposit and later buttons move up
   when Craft disappears and move back when Craft returns. Confirm clicks follow the visible buttons.
5. `4eaa1259`: Disable **Sync with recipe viewer**. Type different queries in JEI and the terminal; neither should overwrite
   the other. Re-enable and confirm two-way sync returns.

**search in backpack upgrade doesnt work** (`a0c7e71e`) remains open pending reproduction detail:
cannot type, text fails to filter, or keybinds
interrupt typing. This portion does not claim to fix that separate report.
