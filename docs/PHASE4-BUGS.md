# Round 4 — what the test plan found, what changed, and what is left

Branch: `fix/phase4-ui-round4`. Base: `main`. The round's results are the **Result** column of
`docs/TEST-PLAN.md`, banked in commit `01870c3` before any code moved, together with the **USER NOTES** section
the user wrote at the bottom of that file.

**This round is not finished.** The write-up below is split so that is unambiguous: everything under
[Fixed](#fixed) is committed and compiles; everything under [Not done yet](#not-done-yet) has a plan and no
code. [Where to pick it up](#where-to-pick-it-up) is the resume instruction.

---

## The shape of the round

Nine reports, six root causes. Three of the six were the *same class* of mistake in different places, which is
worth naming up front because it is what to look for next time:

| Pattern | Where it bit |
| --- | --- |
| **A grant undone in the tick it was made** | Remote workstations (rows 46, 47, 50). The client half of this feature had already found it and written it up; the server half never got the same treatment. |
| **A sentinel that overflows when subtracted** | The station feeder (row 53). Identical spelling to the bug round 3 found in the automation nodes, in a file written *after* that fix. |
| **A coordinate space applied twice** | The Salvage Bench's icons and tabs (row 26). |

The other three were a foreign gate nobody could see (row 76), the wrong world (row 64), and a re-mesh call that
does nothing (row 7).

---

## Fixed

Commits are in order. Every one of them builds (`./gradlew build`).

### `fe4fe60` — Salvage Bench: legibility, and it stops refusing worn gear

*Rows 26, 27, 31; unblocks the rest of lane 2A.*

Row 26 reported four faults in one screenshot. Three were the same mistake:

- **"The icons are offset a lot ... they are next to the inventory."** Item icons were drawn with
  `leftPos`/`topPos` added from inside `extractLabels`, which vanilla has *already* translated by (verified in
  `AbstractContainerScreen.extractContents`). At the default GUI position one extra panel offset lands an icon in
  the player inventory. The same double offset put each tab's highlight away from its own label.
- **"Item names are nonexistent."** There was nowhere to put one — 96-pixel panes.
- **"The candidates count overlays the salvage uncraft auto row."** Pane headers were positioned as
  `PANES_TOP - 10`, which was inside the tab strip.
- **"No full durability listed and they should be."** They *were* listed, twenty rows below the visible six:
  §4.14 sorts worst-first and nothing on screen said the pane scrolled.

Rather than patch five offsets, the geometry is now one top-down chain of constants in `SalvageMenu`, and the
shapes a list needs — tab, row, header, scrollbar, clipped text, durability bar — are helpers in `VSPanel` that
every screen shares. **`VSPanel`'s class comment now states the coordinate-space rule**, because it is not
discoverable from either method signature.

The fifth fault was arithmetic. *"All items that arent netherite show as no recipe"* was two failures sharing one
message: a netherite pickaxe has a tier step so it always yielded something, while an iron one below about
two-thirds durability had every scaled material round to zero and was told its recipe did not exist. `NO_RECIPE`
and `NO_YIELD` are now told apart.

That left row 31, which the user rejected as a *design*: "there should be no case as such". §4.14 gains a **scrap
floor** — when everything rounds to zero, one unit of the cheapest ingredient the item cost more than one of
comes back, so a spent pickaxe gives a stick. The loss invariant is per-ingredient and strict, so one of two
sticks is still a loss; picking the *cheapest* is what stops the floor becoming a third of the pickaxe's iron.
The refusal survives only for recipes with no multi-count ingredient (flint and steel), where any return would
break even — a property of the recipe rather than of durability, which is the part that made it feel arbitrary.
**Spec updated at §4.14; `SalvageMathTest` gained three tests including a property test that the floor is always
a loss.**

### `e5a2baa` — Remote workstations work past arm's length, and bank their XP

*Rows 46, 50, 53. Re-run 47; rows 48 and 49 are worth running for the first time — they were never reachable.*

`openStation` grants the reach that keeps a vanilla station menu alive, then calls `player.openMenu`, which
closes the terminal first, firing `PlayerContainerEvent.Close`, whose handler revoked the grant unconditionally.
The grant was undone in the same tick it was made, a moment before the station's menu existed. Two symptoms that
did not look like one bug:

- The station menu was left with ordinary reach, so anything past about eight blocks shut itself on its first
  tick. A furnace beside the terminal worked, which is why the smoke row passed and "enchanting table doesnt work
  anvil too" did not.
- `StationSession.OPEN` was emptied, so the orb listener had nothing to match and a remote grindstone's XP was
  never banked — "xp drops on the floor".

`StationBankView.onScreenClosing` carries a comment describing this exact hazard on the client side. The server
side never got it. Closes for our own menus no longer revoke.

"And appears in every block" was the bank being armed on *every* remote open. Only the grindstone awards orbs at
its own block — a furnace hands its XP straight to the player (`FurnaceResultSlot`), and an anvil or enchanting
table spends levels rather than making them; all three checked against decompiled sources. Gated on a new
`vstorage:xp_stations` tag, with an existing non-empty bank as the fallback so nothing can become unclaimable.

Row 53's "doesnt pull items": the feeder's rate limit read `gameTime - lastRun < interval` against a
`Long.MIN_VALUE` default, which **overflows** for any real game time. The interval never looked elapsed, the
assignment that would have replaced the sentinel was never reached, and **the feeder had never run a single pass
in any world.** This is the same bug in the same spelling that round 3 found in the automation nodes — the reason
that fix was a named helper carrying a paragraph rather than a corrected subtraction. It now goes through
`NodeMath.intervalElapsed` like everything else.

### `84d9de3` — A cross-dimensional terminal reads the network's world, not the player's

*Row 64. Re-run 61, 63, 65.*

`AbstractNetworkMenu` set its level from `inventory.player.level()` unconditionally, so from the Nether an Echo
Anchor terminal looked up an Overworld hub position in the *Nether's* graph. That resolves to no network: an
empty item list and a refused deposit, with the screen working perfectly against the wrong world. §4.11's
cross-dimension tier had never worked and could not have. `BackpackStrip` already did this properly through
`WirelessReach.networkLevel`, which is what made the shape of the fix obvious.

One consequence worth naming because getting it wrong would have been silent: `TerminalMenu.stillValid` now asks
`WirelessReach` with the **player's** level. `WirelessReach` decides the dimension question by comparing the
level it is handed against the link's, so passing the network's level would grant the cross-dimension tier to
everyone.

### `dc71603` — The Backpack Terminal Upgrade goes in the tag that lets a slot accept it

*Row 76. Unblocks 77–82, none of which were reachable.*

Third round this has survived, because every check reachable from Sophisticated's upgrade API says yes. The log
from the test session says so in our own instrumentation:

```
Backpack Terminal Upgrade asked of a backpack upgrade slot (server side): accepted
Backpack Terminal Upgrade asked of a backpack upgrade slot (client side): accepted
Upgrade slot gate 1: handler=BackpackWrapper$1 resourceItemIsUpgrade=true isValid(0)=false
```

Core's `UpgradeHandler.isValid` accepts anything implementing `IUpgradeItem`. **Neither Sophisticated module uses
it unwrapped**: `BackpackWrapper` and `StorageWrapper` each build their upgrade handler as an anonymous subclass
that ANDs a tag membership onto `isValid` — `sophisticatedbackpacks:upgrade` and `sophisticatedstorage:upgrade`.
`StorageUpgradeSlot.mayPlace` consults that handler *before* it ever asks `canAddUpgradeTo`, so an item can
implement every interface, report no limits, declare no conflicts, be accepted on both sides, and still be
refused in silence with no message anywhere.

Our upgrade now adds itself to both tags, optionally, so one installed module does not require the other. Written
up as **API-NOTES §26**, including how it was found: when a foreign gate refuses silently, log *which object*
refused — the handler's class name was the entire answer.

### `d3e1307` — Terminal: take one item, drop two sorts, make the help fit

*Rows 85, 86, 101; the user's notes on sorting and search options.*

- **Row 86, "there is no way to take 1 item":** there was not. §7's list ran stack / half / max stack / to
  inventory, so the smallest amount was half a stack. **Ctrl now takes exactly one.** The other half of the fix
  matters as much: all five gestures are on **every cell's tooltip**. Five gestures, one modifier-only, written
  down nowhere is how you get a report saying a thing is impossible when it is merely invisible.
- **Row 85 and the note "remove recently added and durability sorting":** both gone. Recently added could only
  ever mean "recent as far as this screen has seen" — the ordinals came from deltas the open screen watched — so
  a freshly opened terminal put everything in one bucket. Durability worked but answered a question §4.14's
  candidates pane answers better and in the place you act on it. Deleting the arrival bookkeeping also removes a
  `HashMap` write per changed row per delta, so losing this feature is a §10 saving.
- **The note asking for search options:** `vstorage-client.toml [terminal]` → `searchAutoFocus`,
  `jeiSearchSync`, both on by default. §7 has described the auto-focus as a toggle since the first draft and
  never had one. Client rather than server because neither changes a rule nor costs the server anything.
- **Row 101, "opens last page":** the Hub's `?` named `diagnostics` from all seven tabs, and diagnostics is the
  last chapter. It now follows the open tab, and the chapter lives on the `Tab` enum so a tab added without one
  is a compile error. Auditing §11's "every screen has a ?" turned up **two screens with no button at all** — the
  Armory Rack and the Node screen. Both got one.

### `9d881c2` — A facade appears when you apply it; a monitor stops eating a block

*Rows 7 and 114.*

Row 7, "block fed update after a block update not instant, same with taking out a block": the facade sync handler
called `setBlocksDirty(pos, state, state)` — honestly the same state twice, because the block's own state has not
changed, only our out-of-band facade map. That ends in `ModelManager.requiresRender`, whose **first line** is
`if (oldState == newState) return false`. It re-meshed nothing. It now dirties the section and its neighbours,
and the neighbours matter: a facade changes what the blocks around it cull against.

Row 114's second half, "inputting tries placeing and eats one item before a block update in front": the monitor's
assign gesture is caught in a `RightClickBlock` handler that returned early on the client, so `setCanceled` ran
server-side only. The client predicted what it thought the click was, and with a block in hand that prediction is
a placement. Both sides now cancel; only the server acts.

Row 114's first half was a request and a good one: an **unassigned** monitor now assigns on a plain right-click.
A blank monitor has nothing to deposit into, so the only thing a plain click can sensibly mean there is "watch
this one".

### `a5292e6` — Hub: real tabs, unassign, reserves you can add without carrying the item

*Rows 98, 99; the note "the hub has a terrible ui, it should have clear tabs".*

The tabs were seven ordinary vanilla `Button`s, identical whether selected or not. They are drawn now through
`VSPanel.tab`, whose selected state loses its bottom edge and is continuous with the panel below — vanilla's own
creative-inventory trick, and the only thing that makes a tab strip readable without colour.

Row 99, "cant unnasign": assigning was three buttons and the only way out of a group was to *delete* the group,
which releases every member. `ClusterSettings.withGroup(NO_GROUP)` had existed all along; the verb was missing.

Row 98, "there is no add by search": the Reserves tab gets its own entry box, and the table starts below it from
one shared constant rather than two independent guesses — the exact mistake the Salvage Bench's headers made
earlier in this same round.

---

## Not done yet

Nothing here is declined. Each has a decision already made where one was needed, so picking it up does not mean
re-deciding it.

### Defects and small requests

| Row / note | What is needed | Notes toward it |
| --- | --- | --- |
| **95** — "no increase decrease buttons" (Priority ladder) | Per-row `−`/`+` steppers on the Priority tab, writing the active axis in steps of five. | `HubScreen` already has `MINUS_X`, `PLUS_X`, `STEPPER_WIDTH` and a working stepper pair on the Reserves tab (`drawReserves` + `clickReserves`). Copy that shape into `drawLadder` and `clickLadder`. **Watch the row offset**: the ladder starts at `CONTENT_Y + 2`, Reserves now at `CONTENT_Y + RESERVE_HEADER + 2`. |
| **103** — "shouldnt top up is topup, topup in combination with priority if 2 different clusters have the same item" | A **spec decision**, not a bug. The user is asking for the top-up pass to apply *within* a priority tier rather than being overridden by priority: when two clusters at different priorities both hold the item, priority wins; when two at the *same* priority both hold it, top-up decides between them. Read `routing/InsertPlanner.java` and change the comparator ordering, then update §5.1. A `NodeMath`-style unit test belongs with it. |
| **111** — Stock Node "allow input into the top slot also, better menu for that" | Two things. The face: `AutomationNodeBlockEntity` reaches the target with `facing.getOpposite()`, which for a furnace gives whichever slot that side maps to; a Stock Node needs to be able to target the *input* slot (UP) as well as fuel. Add a per-node face or slot-role setting. The menu: `NodeScreen` needs the rework described below. |
| **16** — keybind flagged as conflicting with Jump | **No code change.** The user answered their own row: "flagged as conflict but thats normal behaviour". The expectation in the test plan is wrong, not the mod. Fix the *plan's* Expect column when the plan is next edited, and say so. |
| **8** — Tuner: "how about an outline instead of particles with a VERY slight hue" | A request. `client/VSReveal.java` is the particle pass. An outline means a render-type pass over the revealed positions rather than particles; scope it before starting — it is bigger than it sounds and the particles work. |
| Config item elements show package names | The user's note: "config item elements have no normal names just opackage names". Almost certainly the NeoForge config screen reading `ModConfigSpec` entries with no translation keys. Needs `config.vstorage.*` keys in `en_us.json` matching each spec path. |

### The UI work, which is the user's stated priority

The user was explicit: *"really try with the ui its the most important part of the mod ... a nice ui will get more
users than a functional mod"*, and gave a reference — the layout of
[Extended Terminal](https://modrinth.com/mod/extended-terminal) (repo `mc-myo-s-mod/ExtendedTerminal`), **but
vanilla-looking, not AE2-looking**. Note the repo is an AE2 addon, so its *appearance* is the wrong half to copy;
what is wanted is its ergonomics — a large scrollable grid, search at the top, icon controls in a column, tabbed
side panels.

The shared kit for this now exists and is used by two screens (`VSPanel`: `tab`, `row`, `header`, `scrollbar`,
`clip`, `durabilityBar`, plus the `STRIPE`/`RULE`/`SELECT`/`GOOD`/`WARN`/`DANGER`/`WHOLE` palette). **The
remaining work is porting the other screens onto it**, in this order of payoff:

1. **`NodeScreen`** (484 lines) — the Import/Export/Stock node screen. The user called out its UX twice
   ("the importer exporter stock and backpack dock should have a better ux and ui especially"). It has no tabs,
   no list chrome, and a filter list drawn as bare text.
2. **`HubScreen`** (~1900 lines) — tabs are done. Still wanted: cluster selection reachable from every tab (the
   user: "no need to open the priotiy tab to select a cluster" — today `inspected` is set from the Map and
   Priority tabs only, and Filter/Groups act on it), and every pane's list moved onto `VSPanel.row`/`scrollbar`.
3. **`TerminalScreen`** (~1100 lines) — the grid itself is fine; the chrome around it (search well, sort/craft
   button column, empty states) is what needs the kit.
4. **Backpack Dock** — the user wants it to be a **model with visible contents**, not a cube.

### Features asked for and not started

| Note | Size | First step |
| --- | --- | --- |
| **Cables** — import/export/stock cables per OVERVIEW, plus a **wrench** that unlinks and breaks them instantly on right-click (and breaks normally, slowly, by hand) | Large | Read what OVERVIEW already says about cables before designing; the user says they "were wanted in overview.md". |
| **Wireless Crafting Terminal** | Medium | `WirelessTerminalItem` opens `TerminalMenu` with `crafting = false`. A crafting variant is a second item and `crafting = true`; the grid's "no block to remember it" path already exists (see `TerminalMenu.removed`). |
| **Config Card holding several configs**, switched with shift-scroll, with a menu on use | Medium | `ConfigCardItem` stores one `NodeSettings` in a data component. Becomes a list plus a selected index; shift-scroll is a client key handler like `VSClientInput`'s existing variant cycling. |
| **Artisan Bench crafting not JEI-compatible** | Medium | `compat/jei/CraftingTransferHandler` covers the terminal's 3×3. The bench's planner needs its own transfer handler. |
| **JEI drag + network-item search everywhere an item can be picked** | Medium | Wanted in every filter editor (node, hub filter, salvage automation, dock). Argues for one shared "item picker" widget in `client/screen/` rather than four. |
| **Full block-texture list** — every face of every block, backgrounds included, and which blocks want a model instead of a cube | Documentation | The user asked for this as a deliverable list. Derive from `data/VSModels.java` and `registry/VSBlocks.java`; write it as `docs/TEXTURES.md`. |

---

## Where to pick it up

```bash
cd C:/Users/MSI/OneDrive/Pulpit/VanillaStorage
git checkout fix/phase4-ui-round4
git log --oneline main..HEAD     # the seven commits described above
./gradlew build                  # must pass before anything else
```

Then, in order:

1. **Read this file's [Not done yet](#not-done-yet) section**, and `docs/TEST-PLAN.md`'s **USER NOTES** block —
   that is the user's own backlog and it is the authority on priority. The one-line summary of it is: *the UI
   matters more than the features*.
2. **Row 95** is the smallest useful next commit and is fully specified above.
3. **Then `NodeScreen`**, which is the highest-value UI port and the one the user named twice.
4. **Do not re-run the test plan rows already marked fixed above** until a new build is in the user's hands —
   they run the game, we do not. When the branch is ready for another round, the rows to send back are: 7, 26,
   27, 31, 46–53, 61–65, 76–82, 85, 86, 98, 99, 101, 114.

One thing to be careful of, because it has cost three results before: **never run `runData` or `runServerData`
while a dev client is open.**
