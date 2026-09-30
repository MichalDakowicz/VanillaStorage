# Backpack upgrade recheck and full crafting terminal — September 30, 2026

The reported symptom was that the Backpack Terminal Upgrade did not enter a dev client's upgrade slot.
The earlier tag fix is present in generated resources, the built jar and the VS Code `bin/main` resources.

Sophisticated Backpacks' 26.2 source still requires both `IUpgradeItem` and membership in
`sophisticatedbackpacks:upgrade`. Sophisticated Storage uses the corresponding `sophisticatedstorage:upgrade`
tag. Changing the upgrade's host would not bypass this gate.

The new compatibility gametest uses the installed Backpack/Core jars and the actual backpack menu. It verifies
cursor insertion, removal, shift-click insertion, hub-link preservation and terminal container registration.
It also verifies real crafting inputs/results, network-to-cursor withdrawal, network-fed crafting, grid
persistence after removal/reinsertion, refill, clear (including rejection by a full network), and shift-crafting.
An opt-in isolated test directory prevents the ordinary gametest run from inheriting `run/mods` or touching
the dev world's saves. Missing Backpacks fails the requested compatibility run rather than passing silently.

Validation:

- `gradlew build` passed, including the Minecraft-free unit tests.
- `gradlew runGameTestServer -PvstorageSophisticatedTests`: all 15 required tests passed, including the actual
  backpack slot test with Core `26.2-1.4.102.2285` and Backpacks `26.2-3.25.92.2105`.
- `gradlew runGameTestServer`: all 15 required tests passed; the compatibility test explicitly logged its skip
  because Backpacks was absent.

## Client finding and layout change

The fresh dev client reported `isValid(0)=true` and `mayPlace=true` with an empty upgrade slot. The user confirmed
that the upgrade now works. No additional insertion change was needed beyond the earlier tag fix.

The final mockup asks for a full terminal GUI on the left, with its toggle in the native right-hand upgrade row.
The earlier compact window was too small: its height followed the backpack and its grid stopped at six columns.
The replacement uses the regular terminal's geometry: nine columns and ten rows by default, header search,
detached control and scrollbar rails, a status row, and a full crafting well below. Its independent height centers
beside the backpack; both rails and crafting are included in screen fitting. The backpack supplies the player's
inventory. A bottom-left grip resizes away from the upgrade rail, and both dimensions persist on the upgrade.
Old narrow preferences normalize to nine columns. The size tile cycles columns, or rows with Shift.
Search, help, reversible sorting, deposit and standalone-terminal swap remain accessible beside the backpack.
Crafting controls provide refill, clear-to-network, automatic refill and matching-result cycling.
A scale with no room for the complete minimum window uses the standalone terminal instead of covering slots.

Core's tab control compares only vertical bounds when hiding right-side tabs. The terminal retains its small
native row for those calculations while rendering and hit-testing its actual left-hand rectangle. Core still
owns open/close synchronization and mouse routing; no mixin or second menu was introduced.

The first visual check found that every control was dead, including the collapsed icon. Rendering the relocated
tab through Core worked, but the screen hit-tested Core's right-hand parent rectangle before reaching the tab.
`BackpackStripInput` now registers a separate root input listener for the left region and delegates to the same
native widgets. It looks up the current tabs on each event so adding/removing an upgrade does not leave a stale
listener. The listener covers keyboard focus, scroll, drag and release as well as clicks, and is installed on
every screen init rather than stopping after the five diagnostic probes.
Unhandled window clicks return false so Core can process real crafting-slot gestures. The native toggle is
positioned independently from the left window and retains Core's closed-tab coverage rules.

Source review during the full-layout change found a second input gap: Core's `TextBox` forwards drawing and
typing but inherits a mouse handler that returns false, leaving search unfocusable. The terminal now wraps
vanilla's `EditBox` in Core's widget tree and forwards clicks, caret selection, dragging and text input. Root
dispatch also unfocuses search when clicking outside, preserving backpack slot handling. Search optionally
shares text with JEI through the same bridge as the standalone terminal. Help replaces the item grid temporarily
and uses its scrollbar, so it does not require another screen or cover the crafting slots.

Crafting extends Core's `CraftingUpgradeItem`, `CraftingUpgradeWrapper` and `CraftingUpgradeContainer`. Its
existing component inventory persists ingredients on the upgrade; Core executes recipes and remainders. Only
automatic ingredient refill changes source, using the linked network after checking current wireless reach.
Crafting and the five equipment slots use Core's normal menu sync while network entries remain virtual. Our access transformer
mirrors Core's existing `public-f` rules for `Slot.x/y`, allowing placement of those crafting slots.

The full-layout build and all 15 installed-mod GameTests pass. Six layout tests cover independent full height,
both screen margins, both rails, old preferences, resizing and minimum-window fallback. The installed-backpack
test also checks that Core settings packets preserve both grid dimensions after upgrade removal/reinsertion.

The changed layout needs visual validation in the dev client: restart, open the full terminal, use its
search and scrollbar, resize it, close/reopen it from the right toggle, withdraw ingredients onto the cursor, craft normally
and with Shift, try refill/clear, and check the backpack's upgrade slots and other right-hand tabs remain usable.
Restart after saving crafting inputs to validate world-reload persistence in the actual dev client.

The Cellar alternative is no longer needed for slot compatibility: opening backpack inventory beside the Vanilla Storage terminal
would need a menu that owns both inventories, including Backpack's upgrade and memory behavior. It is broader
than installing the current terminal upgrade into a Sophisticated Storage block, which already uses the same
Core API. The working backpack upgrade now provides the requested hideable left-side crafting terminal.

## Workstation tabs, keep controls and equipment HUD

The full backpack terminal now includes Tool Link tabs, H/O/A keep switches below the backpack inventory,
and an equipment card under its left control rail. Equipment uses vanilla ArmorSlot and the real player offhand;
bulk deposit also honors native pickup restrictions, including binding curse and the open backpack's own slot.

Vanilla workstation pages reuse TerminalMenu's native server delegation. BackpackWorkstationMenu is never
opened as a second menu: it proxies the host cursor and broadcasts only the selected station. Payloads require
the current backpack menu id, an open terminal upgrade, its server-side wireless link and a currently adopted
Tool Link. Native recipe buttons have a separate payload because their vanilla packet reaches the backpack's
button handler. Client menus capture the accepted native button id, retaining scrolled recipe offsets.
Lectern page/book controls and anvil/beacon actions use the authenticated station route. Station XP claims stay
on the host rail; nested station screens do not add a second offscreen claim button.

The server tracks only open delegated pages, returns station inputs on tab/menu close or invalidation, and clears
tracking on server stop. Closing a page preserves the host cursor and the upgrade's persistent crafting grid.
Station lists are requested once the opened tab receives an online snapshot, and again after each recovery,
without periodic network walks. Modded native screens retain
their existing reach-limited fallback, preserving cursor and reach grant across the host menu switch.

Installed-backpack checks cover real helmet equipping, default and disabled H/O/A deposits, binding curse,
stale menu ids, owner-slot protection, native stonecutter selection/output, forged station positions, item
conservation on page close, station removal and rejection after tab close. Headless tests do not verify visual
placement or client gesture routing. Restart the dev client and check station tabs, recipe controls, H/O/A,
equipment pickup/equip and left-window resizing; close/reopen the tab while a station holds ingredients.

## Two-column workstation rail and online recovery

The workstation shortcuts now fill two vertical columns of three native-size tiles. Crafting stays first; five stations fit
without paging, while larger lists reserve the final tile for four-station pages. Next-page clicks and wheel
scrolling use aligned offsets, including after the station list shrinks. Screen fitting reserves the full rail
width so its second column cannot cover the backpack's upgrade slots.

Opening the tab waits for an online network snapshot before asking for stations. Losing connection clears the
shortcuts, and every transition back online requests a fresh list once. This also covers opening the backpack
while the network is unavailable. The existing item poll now compares the client's known status as well as its
item revision, so recovery cannot be suppressed by an unchanged item list. REFRESH uses its previously unused
amount field to send the known status; the payload's wire shape stays unchanged.

Game-free regressions cover reaching every station across complete and partial pages, wrapping, shorter lists,
wheel bounds, exactly two columns and three rows, and screen fitting. The installed-backpack test also checks idle poll silence,
status-only refresh, losing/regaining wireless reach and requesting stations after recovery. Visual client
validation remains pending: open offline, restore the system, then check automatic tabs and both shortcut columns.

## JEI transfer, normal crafting-terminal controls and furnace XP

The backpack previously inherited Core's JEI transfer, which only searches real backpack/player slots. The
network-aware handler now fills the upgrade's persistent 3×3 using existing inputs, unlocked local slots and
network resources. It stages whole recipe sets, preserves components, handles shaped placement and max transfer,
selects the requested matching result and returns old inputs safely. Returns bypass configured void sinks.
JEI uses exact owner menu classes, so optional AFTER ordering places this handler after Sophisticated's plugins;
when our upgrade is closed, it delegates to Core's ordinary handler. Virtual grid and planner rows expose R/U
identities and the full window is included in JEI exclusion areas.

The side controls now include the normal terminal's Artisan Bench Craft mode and its existing planner, plus
help, sort, size, deposit, swap, refill, clear, auto-refill, output destination and previous/next matching result.
Crafting controls occupy the crafting well beside its real slots and output.
The Craft button appears/disappears with the linked bench even if item counts do not change. Workstation pages
retain their two-column shortcuts and XP claim control.

Furnace, smoker and blast-furnace banks use vanilla's earned-smelting ledger. Vanilla's public XP pop method
does not clear that ledger, and its award-and-clear method spawns XP at the player; combining them would pay
twice. An access transformer exposes the ledger so it can be banked and retired once, preserving vanilla
rounding and recipe awards. Collection follows opening, native output changes, output pickup and claiming;
there is no added furnace ticker. Claims collect earned XP even after hoppers removed output, recheck reach
and adoption, and cannot pay an empty ledger twice. Full-bank overflow remains as XP beside the station.

Installed-mod regressions cover shaped network transfer, max transfer, failed/stale requests, protected owner
slots, Craft-button metadata and a real Artisan Bench plan; ten genuinely smelted ingots bank seven XP, output
pickup does not pay twice, output sync updates the bank, repeated claims pay once, and full-bank overflow remains
in the world. The ordinary world suite also verifies rollback insertion refuses a configured void sink while
intentional deposits still honor it. Live client checks remain pending: JEI +/Shift+, R/U, Craft planner input,
side controls, both workstation columns, offline-to-online recovery and furnace bank/claim display.

## Crafting controls inside the well and standalone keep icons

The earlier reading of "two rows" made horizontal workstation rows. The intended layout is two vertical
columns, filled downward, retaining the same six tiles and overflow paging. Fitting now reserves two columns.

The six crafting controls no longer occupy the scrollbar's upper right. Refill, clear, auto-refill and output
destination form a small block between the 3×3 and output. Previous/up and next/down flank a clickable current
result icon against the well's inner right edge. The icon opens real matching outputs through Core's selector;
long lists scroll, borders and blank cells cannot select, and Escape closes the chooser before the backpack.
The popup shares rendering/input/slot-coverage bounds and supplies its own JEI item identity, protecting the
network cells underneath. Closing the tab or switching workstation pages closes it.

H/O/A keep controls use the standalone terminal's pickaxe, torch and gold helmet icons and pressed state, with
their existing hotbar/offhand/armour ordering, tooltips and saved player settings. The actual crafting output
slot moves with its sprite; the persistent inputs, JEI transfer and server crafting routes remain intact.

Build and game-free checks cover workstation fitting and access to every matching result, including partial
rows, clamped scrolling and the shortest terminal. Live layout, clicks and JEI hover still need a restarted
dev client.

## Smaller terminal-to-backpack gap

The full-height reservation for both workstation columns left a blank column beside the scrollbar. Placement
now reserves only the scrollbar's column beside the native upgrade rail when the second station column fits
below it. The XP claim tile sits above the second workstation column rather than beside the top of the
scrollbar, so it also uses that lower space. Tall upgrade rails keep both columns reserved whenever their
vertical bounds overlap these controls. Both placements use a two-GUI-pixel gap, replacing the older six.
Opening, column/row cycling and dragging share this fit so resizing retains the same collision protection.

Build checks cover ordinary fitting, compact placement and tall-rail collision bounds. Actual client spacing
still needs visual confirmation after restart.
