# Backpack upgrade recheck and compact crafting terminal — September 30, 2026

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

The final requested layout keeps the toggle in the native right-hand upgrade row and opens a compact crafting
terminal window on the left, clear of the upgrade rail. Six network columns sit above a real 3×3 crafting grid
and output. Search, reversible sorting, deposit and full-terminal swap are available without closing the
backpack. Crafting controls provide refill, clear-to-network, automatic refill and matching-result cycling.
The window uses Vanilla Storage's bevels, section headers, connection indicator and draggable scrollbar.
A scale with no room for the complete crafting area uses the full-terminal swap instead of covering slots.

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

Crafting extends Core's `CraftingUpgradeItem`, `CraftingUpgradeWrapper` and `CraftingUpgradeContainer`. Its
existing component inventory persists ingredients on the upgrade; Core executes recipes and remainders. Only
automatic ingredient refill changes source, using the linked network after checking current wireless reach.
The ten real slots use Core's normal menu sync while network entries remain virtual. Our access transformer
mirrors Core's existing `public-f` rules for `Slot.x/y`, allowing placement of those crafting slots.

The changed left layout needs visual validation in the dev client: restart, open the terminal panel, use its
search and scrollbar, close/reopen it from the right toggle, withdraw ingredients onto the cursor, craft normally
and with Shift, try refill/clear, and check the backpack's upgrade slots and other right-hand tabs remain usable.
Restart after saving crafting inputs to validate world-reload persistence in the actual dev client.

The Cellar alternative is no longer needed for slot compatibility: opening backpack inventory beside the Vanilla Storage terminal
would need a menu that owns both inventories, including Backpack's upgrade and memory behavior. It is broader
than installing the current terminal strip into a Sophisticated Storage block, which already uses the same
Core API. The working backpack upgrade now provides the requested hideable left-side crafting terminal.
