# Portion 3 — shift-click choice and search controls

This cumulative jar includes Portions 1 and 2. Stage it first; install only after the user closes Minecraft.

## Cellar tasks and changes

- **no config option for shift clicking items into system instead of backpack** (`ce5eadff`):
  The **B/S** button on the backpack terminal's left rail selects **Backpack** or **System** for subsequent
  player-inventory shift-clicks. Clicking B/S moves no items. Backpack uses ordinary backpack transfer;
  System sends only the shift-clicked stack into the network. Refused items remain in their original slot.
  The choice persists across reopening. Bulk deposit and the crafting-output B/P control are separate actions.
- **there is no option to unsync jei from terminal search** (`4eaa1259`):
  The button above the scrollbar, beside search, cycles **↔ both ways**, **× separate**, **→ Terminal to JEI**,
  **← JEI to Terminal**. Available in standalone and backpack terminals; shared, saved preference.
  Tooltips name the active direction. Incoming modes adopt JEI's query when selected; outgoing mode publishes
  the terminal's query. Typing in the receiving side does not send text back through a one-way link.
- **search in backpack upgrade doesnt work** (`a0c7e71e`):
  Core's invisible title label intercepted clicks over most of the search field. The terminal now excludes
  decorative labels from hit testing, allowing clicks to focus the actual EditBox and place its caret.

## Verification

Full build passed with **319 unit tests** and **19 game tests**, including installed Sophisticated integration.

Seven game-free search-sync regressions cover both one-way directions, independent searches, both-way sync,
mode changes, empty queries, missing JEI and responder echo suppression. The existing real-backpack game
test covers partial/full System transfers, invalid requests, closed tabs, lost reach and protected slots.
Headless tests cannot establish visual hit testing or typing; those require the live checks below.

## Short live checklist

1. **no config option for shift clicking items into system instead of backpack** (`ce5eadff`):
   Open the backpack terminal, select **B**, then shift-click a player inventory stack: it should enter the
   backpack. Select **S** without clicking any items: no counts should change. Now shift-click another stack:
   it should enter the system. Repeat with partial/full storage; refused items should stay in their source slot.
   Close and reopen to check the destination is remembered. Closing the terminal tab restores ordinary transfer.
2. **there is no option to unsync jei from terminal search** (`4eaa1259`):
   In each terminal view, cycle all four modes. With **×**, keep different queries in both boxes. With **→**,
   terminal typing should change JEI, while JEI typing should leave terminal alone. With **←**, test the reverse.
   With **↔**, test changes from either box, including clearing the query. Reopen to check the selected mode persists.
3. **search in backpack upgrade doesnt work** (`a0c7e71e`):
   Click the middle of the backpack search box, type a known item name and confirm filtering. Test Backspace,
   Ctrl+A, typing a replacement query, clicking within text to place the caret, and dragging a text selection.
   Click a backpack inventory slot afterward; it should handle items normally rather than keep typing focus.
