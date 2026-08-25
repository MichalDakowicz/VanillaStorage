# Round 4 — what the test plan found, what changed, and what is left

Branch: `codex/phase4-config-card`. Base: `main` (which already carries the first eleven commits of the round).
The round's results are the **Result** column of `docs/TEST-PLAN.md`, banked in commit `01870c3` before any code
moved, together with the **USER NOTES** section the user wrote at the bottom of that file.

**The round's build order is finished; the UI round is not started.** The write-up below is split so that is
unambiguous: everything under [Fixed](#fixed) is committed and builds; [Decisions](#decisions-the-user-has-made)
records what was settled before the second half was written; everything under [Not done yet](#not-done-yet) is
the UI work and the two features that turned out to need it. [Where to pick it up](#where-to-pick-it-up) is the
resume instruction.

**Nothing in the second half has been in a game.** The base coat, the Paint Brush, cables and the dock bracket
all build, all pass the unit tests, and none of them has been looked at by a person. `docs/TEST-PLAN.md` lane 4 is
42 rows written for exactly that, and it is the most useful thing anybody can do with this branch.

The GUI mockups the last round of decisions was taken against are published at
<https://claude.ai/code/artifact/f569a30e-d6bc-487a-851a-bfb66fadcf04> — worth reopening before touching a
screen, because the base-coat diagram and the paint-brush layout are drawn there rather than described.

---

## The shape of the round

Nine reports, six root causes. Three of the six were the _same class_ of mistake in different places, which is
worth naming up front because it is what to look for next time:

| Pattern                                       | Where it bit                                                                                                                                                 |
| --------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| **A grant undone in the tick it was made**    | Remote workstations (rows 46, 47, 50). The client half of this feature had already found it and written it up; the server half never got the same treatment. |
| **A sentinel that overflows when subtracted** | The station feeder (row 53). Identical spelling to the bug round 3 found in the automation nodes, in a file written _after_ that fix.                        |
| **A coordinate space applied twice**          | The Salvage Bench's icons and tabs (row 26).                                                                                                                 |

The other three were a foreign gate nobody could see (row 76), the wrong world (row 64), and a re-mesh call that
does nothing (row 7).

---

## Fixed

Commits are in order. Every one of them builds (`./gradlew build`).

### `fe4fe60` — Salvage Bench: legibility, and it stops refusing worn gear

_Rows 26, 27, 31; unblocks the rest of lane 2A._

Row 26 reported four faults in one screenshot. Three were the same mistake:

- **"The icons are offset a lot ... they are next to the inventory."** Item icons were drawn with
  `leftPos`/`topPos` added from inside `extractLabels`, which vanilla has _already_ translated by (verified in
  `AbstractContainerScreen.extractContents`). At the default GUI position one extra panel offset lands an icon in
  the player inventory. The same double offset put each tab's highlight away from its own label.
- **"Item names are nonexistent."** There was nowhere to put one — 96-pixel panes.
- **"The candidates count overlays the salvage uncraft auto row."** Pane headers were positioned as
  `PANES_TOP - 10`, which was inside the tab strip.
- **"No full durability listed and they should be."** They _were_ listed, twenty rows below the visible six:
  §4.14 sorts worst-first and nothing on screen said the pane scrolled.

Rather than patch five offsets, the geometry is now one top-down chain of constants in `SalvageMenu`, and the
shapes a list needs — tab, row, header, scrollbar, clipped text, durability bar — are helpers in `VSPanel` that
every screen shares. **`VSPanel`'s class comment now states the coordinate-space rule**, because it is not
discoverable from either method signature.

The fifth fault was arithmetic. _"All items that arent netherite show as no recipe"_ was two failures sharing one
message: a netherite pickaxe has a tier step so it always yielded something, while an iron one below about
two-thirds durability had every scaled material round to zero and was told its recipe did not exist. `NO_RECIPE`
and `NO_YIELD` are now told apart.

That left row 31, which the user rejected as a _design_: "there should be no case as such". §4.14 gains a **scrap
floor** — when everything rounds to zero, one unit of the cheapest ingredient the item cost more than one of
comes back, so a spent pickaxe gives a stick. The loss invariant is per-ingredient and strict, so one of two
sticks is still a loss; picking the _cheapest_ is what stops the floor becoming a third of the pickaxe's iron.
The refusal survives only for recipes with no multi-count ingredient (flint and steel), where any return would
break even — a property of the recipe rather than of durability, which is the part that made it feel arbitrary.
**Spec updated at §4.14; `SalvageMathTest` gained three tests including a property test that the floor is always
a loss.**

### `e5a2baa` — Remote workstations work past arm's length, and bank their XP

_Rows 46, 50, 53. Re-run 47; rows 48 and 49 are worth running for the first time — they were never reachable._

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

"And appears in every block" was the bank being armed on _every_ remote open. Only the grindstone awards orbs at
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

_Row 64. Re-run 61, 63, 65._

`AbstractNetworkMenu` set its level from `inventory.player.level()` unconditionally, so from the Nether an Echo
Anchor terminal looked up an Overworld hub position in the _Nether's_ graph. That resolves to no network: an
empty item list and a refused deposit, with the screen working perfectly against the wrong world. §4.11's
cross-dimension tier had never worked and could not have. `BackpackStrip` already did this properly through
`WirelessReach.networkLevel`, which is what made the shape of the fix obvious.

One consequence worth naming because getting it wrong would have been silent: `TerminalMenu.stillValid` now asks
`WirelessReach` with the **player's** level. `WirelessReach` decides the dimension question by comparing the
level it is handed against the link's, so passing the network's level would grant the cross-dimension tier to
everyone.

### `dc71603` — The Backpack Terminal Upgrade goes in the tag that lets a slot accept it

_Row 76. Unblocks 77–82, none of which were reachable._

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
`StorageUpgradeSlot.mayPlace` consults that handler _before_ it ever asks `canAddUpgradeTo`, so an item can
implement every interface, report no limits, declare no conflicts, be accepted on both sides, and still be
refused in silence with no message anywhere.

Our upgrade now adds itself to both tags, optionally, so one installed module does not require the other. Written
up as **API-NOTES §26**, including how it was found: when a foreign gate refuses silently, log _which object_
refused — the handler's class name was the entire answer.

### `d3e1307` — Terminal: take one item, drop two sorts, make the help fit

_Rows 85, 86, 101; the user's notes on sorting and search options._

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

_Rows 7 and 114._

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

_Rows 98, 99; the note "the hub has a terrible ui, it should have clear tabs"._

The tabs were seven ordinary vanilla `Button`s, identical whether selected or not. They are drawn now through
`VSPanel.tab`, whose selected state loses its bottom edge and is continuous with the panel below — vanilla's own
creative-inventory trick, and the only thing that makes a tab strip readable without colour.

Row 99, "cant unnasign": assigning was three buttons and the only way out of a group was to _delete_ the group,
which releases every member. `ClusterSettings.withGroup(NO_GROUP)` had existed all along; the verb was missing.

Row 98, "there is no add by search": the Reserves tab gets its own entry box, and the table starts below it from
one shared constant rather than two independent guesses — the exact mistake the Salvage Bench's headers made
earlier in this same round.

### `f8f6986` — Hub: nudge a priority, choose a cluster without leaving the tab

_Row 95; the second half of the note about the Hub's UI._

The Priority ladder could only be reordered by **dragging**, which renumbers every row, so moving one cluster
from 20 to 25 was not expressible at all. Each row gets a stepper pair writing whichever axes the ladder is
currently writing — a nudge and a drag that disagreed about what "priority" means would be two ladders in one
list — in steps of `PRIORITY_STEP`, because a stepper that moved by one would put a row _between_ two rungs of the
ladder it belongs to.

The obvious place for the buttons was the Reserves table's `MINUS_X`/`PLUS_X`, and it is the wrong one: at this
width those land on top of the mode label. They bracket the two priority numbers instead.

And the other half of _"no need to open the priotiy tab to select a cluster"_: the Filter tab and Groups'
Assign-by-type both act on whichever cluster was last clicked on the Map or the ladder, and neither said which
one. Both now **adopt** the ladder's first cluster rather than refusing, name it, and carry arrows that step
through the same ordered list. A tab whose entire content is "go and come back" has told the player to leave.

### `626e261` — The node screen, rebuilt; a Stock Node can reach a furnace's input

_Row 111; the note "the importer exporter stock and backpack dock should have a better ux and ui especially"._

At a chest's width — 176 pixels — all five controls had to stack in one column, which left the filter list twelve
pixels a row with no room for an item icon. So a filter entry was a bare line of text and "Iron Ingot", "#logs"
and "@create" looked like the same kind of thing. The two toggles were _text_ that happened to be clickable. The
list scrolled with the wheel and drew no scrollbar — the same fault the Salvage Bench had in this same round.

The panel is 220 wide and taller, with the controls in two columns under two headers: the left is _when this
runs_, the right is _where it reaches_. That split is also why the Stock Node's amount shares a row with the face
setting instead of needing one of its own. Rows are eighteen pixels with the item's own icon, or the `#`/`@` sigil
where there is no icon, plus stripe, hover, scrollbar and a tooltip naming which of the three kinds of entry it is.

Row 111's other half — "allow input into the top slot also" — needed a real setting. A node reached its container
from exactly one side, the geometric opposite of its facing, and vanilla maps a furnace's three slots onto three
faces: **top is the input, a side is the fuel, the bottom is the result.** So a Stock Node beside a furnace could
only ever reach its fuel slot, whichever way it was turned. `NodeSettings` gains a `TargetFace` — Facing (the old
behaviour, still the default), Top, Side, Bottom. Faces rather than slot indices deliberately: a slot number
would work for a vanilla furnace and break for every modded smelter that numbers its slots differently, while
faces are the contract every container already implements for hoppers.

### `dd0b323` — Config screen names, and the spec catching up

_The note "config item elements have no normaln names just opackage names"; rows 103 and the §4.7 spec._

They were the raw config keys, because nothing supplied a translation. Every entry, every section and both files
now have a label and a sentence saying what the setting does. The trap, written up as **API-NOTES §27**: NeoForge
derives `<modid>.configuration.<leafKey>` from the **leaf** key rather than the path, so `artisanBench.enabled` and
`salvageBench.enabled` collide, and a value named `automation` collides with a _section_ of the same name. Those
three carry an explicit `.translation()`.

**Row 103 turned out to be a test-plan error, not a bug.** The plan asserted "priority wins over the top-up pass";
the user rejected that expectation — _"shouldnt top up is topup, topup in combination with priority if 2 different
clusters have the same item"_ — and what they described is exactly what the algorithm already does: the top-up
pass decides **whether** a cluster is a pass-1 candidate, priority decides **which** candidate wins. No code
changed. §5.1 now records it, because a wrong expectation produces the same wrong result every round until
somebody writes down which side was mistaken. §5.1 also stopped naming a config option that does not exist
(`insertPassOrder`); the real one is `strict.noTopUpPass`.

§4.7 documents the node's new target-face setting.

### `9ad05aa` — `docs/TEXTURES.md`

_The note asking for the full texture list._

Every block, every face, which slot it fills, and what an artist cannot read off the filenames: everything is
drawn **undyed** because every face carries `tintindex: 0`; the oriented template's `#top` and `#side` are the
same file; the monitor's side texture is sampled as a 2-pixel strip so only its outer edge is ever visible; the
three nodes' fronts are seen from six angles; four terminals and benches are told apart _only_ by their fronts.
Totals stated are 405 block and 11 item textures, which is exactly what the resource folder holds.

It answers the model half too, Backpack Dock first because it was named — a shallow bracket with the pack
rendered like an item frame's contents, which needs a renderer for a block entity that already exists and no new
textures — and says which block should stay a cube and why.

### `e1f1e05` — Wireless Crafting Terminal

_The note “there is no wireless crafting terminal, it should be added”._

The original objection was that the 3×3 had no block to give its contents back to on close. It was already a
false premise: `NetworkCraftingGrid.returnContents` returns them to the network, then the player, and only then
the floor — at the player's feet (§5.6). The item is therefore a second `WirelessTerminalItem` variant, linked
and range-checked exactly like the plain terminal but opening its existing crafting-menu path. It needs a real
distinct texture before release; the generated item sprite is deliberately marked as a placeholder in
`docs/TEXTURES.md`.

### Config Card — four stable setups, selected by scroll or use

_The note “config card should store a couple configs … with shift scroll and a menu that opens on item use”._

`62d7ace` introduced `CardSlots`: four numbered positions and a selected index, saved sparsely so blanks stay
blanks. This continuation wires it through the actual item. Right-clicking in air opens a small chooser; holding
the card and sneak-scrolling moves the active slot; all ordinary read/write gestures use that slot. The server
checks both the requested hand and the slot range, so a client cannot alter another held stack or ask for an
impossible position. A card written before this change reads as slot 1 until its next edit, then migrates.

While connecting it, the new record's `List.copyOf` was found to reject its intentional null blank entries at
class initialisation. The immutable copy now preserves nulls, so a new blank card can actually be made; this was
a runtime fault hidden by a compiling codec.

### `5cbd738` — JEI can see the crafting planner

_The note "crafting in the artisian bench still isnt compatible with jei"._

The planner **is** the bench's crafting interface (§4.6) and JEI could not see a row of it.
`TerminalScreen.hoveredCell` — the one thing JEI asks, because the item grid is not made of slots — answered from
the grid unconditionally, including while the planner was drawn over the top. So pressing R on "12 iron ingots
missing" looked up whatever grid cell was hidden behind the panel: the wrong recipe, with nothing to say it was
wrong.

Whatever is drawn on top now owns the answer, and the planner returns its row's rectangle with the item, because
a lookup with no area gets highlighted somewhere else entirely. The Workstations view answers with nothing — its
rows are blocks at coordinates, and a recipe lookup on "Furnace at 12, 64, -8" would be telling JEI about
something the row does not mean. `PlannerOverlay.hovered` already existed and its javadoc already said "for JEI";
nothing called it from there.

### `65ac702` — Dragging an item out of JEI into a filter

_The dragging half of "everywhere where an item can be selected allow dragging from jei and searching with a list
of items in the network"._

Every filter was written by clicking an item in your own inventory, which cannot reach an item you are not
carrying — and for a filter that is the ordinary case. Three screens take drops now: the node filter, the Hub's
Filter and Reserves tabs, and the Salvage Bench's Automation tab, through a two-method interface in the client
package that names nothing of JEI's, so `compat/jei` stays the only place that knows a recipe viewer exists.

Each zone does exactly what that screen's inventory click does, toggle included. Items only, because JEI drags
fluids through the same handler. And a zone appears only where there is somewhere to put the item — a highlight
that accepts a drop and silently does nothing is worse than no highlight.

### `2a82df2` — A Backpack Dock whose pack you can see

_The note "backpack dock would look very good as a model instead of a block so items could be visible inside"._

§4.9's point is that a wall of docks is a kit room, and as plain cubes every dock looked identical to every other
and to empty. The pack hangs on the front face now, two thirds size and flattened so it reads as hanging on the
block rather than as a second block stuck to it.

It needed the dock to start telling clients what it holds, which it never did: `setChanged` marks a chunk for
saving and tells nobody, so a docked pack would have appeared only when something else forced a block update in
that section. Same mistake the facade sync made earlier in this round, named in both places because neither is
visible from the other.

Renderer half only. The bracket silhouette is still `docs/TEXTURES.md` §4.1.

### `3d3fcca` — The Tuner draws an outline

_Row 8: "works good but how about an outline instead of particles with a VERY sligh hue"._

One particle outside the centre of every exposed face reads as a swarm hovering around each block rather than as
a shape — and for a chest wall it was one swarm per chest, so the thing the Tuner is most for (where does this
cluster end?) was the hardest thing to make out. Particles now trace the **silhouette** of each group: a row of
six chests is one long box, a wall is one rectangle. §4.2 has called it "a faint particle outline of cluster
bounds" since the first draft.

That needs the whole group known before anything is drawn, so the pass gathers first and draws second — which
also lets a facaded trim be drawn in its own colour while being tested against the whole run it sits in, since a
facade in the middle of a run is interior and a box around it would claim it was the end of something.

Still particles rather than a drawn wireframe, deliberately: a line pass means holding a vertex buffer open
across 26.2's submit-based pipeline, the part of the game that has changed most between versions, and this class
has already once been reported as revealing nothing at all.

The silhouette rule moved to `cosmetic/OutlineMath` — no Minecraft in it — with a test asking what the render
pass never can: a lone block draws twelve edges, two side by side lose the four they share, the middle of a run
of three keeps four, and a fully enclosed block draws nothing. That last case is where the old code drew six
particles into solid rock.

### `add6871`, `954a0d6` — The last lists on the shared chrome

_The note about the UI generally._

The terminal's grid scrollbar was hand-rolled, and worse, drew a full-height knob when there was nothing to
scroll — which looks like a scrollbar you could drag. It goes through `VSPanel.scrollbar` now and disappears when
the grid fits. The sort button gained a tooltip saying that shift reverses: round 4 asked for a-z and z-a
ordering and the mod already had both, behind a modifier nobody was told about. Same shape of fix as the withdraw
gestures on the cell tooltips — the feature existed and was invisible.

`PlannerOverlay` and `StationOverlay` were the last two lists predating the kit. The planner gets the stripe and
a scrollbar; the stripe earns its place there more than anywhere, because a plan is a tree drawn as indented rows
of similar length and the eye loses its line halfway across. The Workstations view gets stripe, hover, scrollbar
and clipped labels — the hover mattering most, since every row opens a station somewhere else in the world and
nothing said which row the cursor was about to open.

### `2b7f7db` — Mirrored priority

_The note "priority auto reverse value import/export toggle (so if import is 10 export is -10)"._

A fourth position on the axis button the Priority tab already has, rather than a checkbox beside it: that button
answers "which number does this ladder write", and mirrored is another answer to the same question.

The argument for it is the user's own, and it is the clearest statement anywhere of why §5.2 keeps the two
priorities independent: _"if you have a cluster that holds a set item and it overflows, why take items from the
correct to store cluster if it would be better to empty the overflow first"_. The cluster you most want a stack
to land in is the one you least want it taken out of. Expressing that used to take two passes over the same
ladder with the axis flipped in between.

Mirrored around **zero**, not the ladder's middle: zero is a fixed point and the sign carries the meaning, while
the middle moves whenever a cluster is added. The axis now owns writing and nudging rather than exposing two
`writes*` booleans, because mirrored is the first axis where the two numbers are not the same number — a caller
that tested the booleans and assigned one value to both would have silently turned mirrored into linked. The
derived number draws in copper, because a number that changes when you edit a different number, drawn identically
to one that does not, is the screen keeping a secret.

### `7579433` — The spec catches up with four decisions

No code. §4.16 is new and restores **cables**; §1's non-goal is qualified rather than deleted; §8 is rewritten
around one base coat. See [Decisions](#decisions-the-user-has-made) for what was settled and why.

### `63aaacf` — The fifteen frame materials are gone

_The note "remove scroll type changeing, replace with trimming fully". 889 files, −8830 lines._

Gone: the `WoodVariant` enum, the blockstate property on fifteen blocks, the `wood_variant` data component,
`CopyWoodVariantFunction` and the whole loot-function registry it was the only member of, `CycleVariantPayload`
and its server handler, and the sneak-scroll gesture in `VSClientInput`.

```
block textures  405 -> 27
block models    255 -> 17
recipes          ~90 -> 30
```

The models collapse because there is nothing left for a blockstate to dispatch on: an oriented block was fifteen
models and a rotation, and is now one model and a rotation.

The recipes collapse for a subtler reason worth keeping. Each of the five per-material recipes existed fifteen
times because the wood you used decided the result's frame material, and a shapeless ingredient matches an item
rather than its components — so a recipe with one terminal in it could not tell a cherry terminal from an oak one
and had to be told which to make. With no material to carry, the frame becomes `#minecraft:planks` and takes
whatever wood you have, which is the more vanilla answer anyway. **The Crafting Terminal recipe is now exactly
what §12 always sketched** — a terminal and a crafting table — having lost the extra plank it only ever needed for
that disambiguation.

The 27 textures are the old oak set, kept as the interim look while the base coat lands. `docs/TEXTURES.md` states
the new counts and says plainly that they are an interim rather than the destination.

One side effect worth having: sneak-scroll is a free gesture again, and the Config Card is already using it.

### `a0f3f00` — One base coat, one overlay per role, and a Paint Brush that owns appearance

_§8.1 and §8.3. Step 1 and step 2 of the build order below._

Block textures went from 27 to 17: **one shared base coat plus sixteen transparent role overlays.** A new block
costs one file. Three things become expressible that were not:

- **A facade replaces the base coat and leaves the overlay**, so a terminal disguised as oak planks still has its
  screen and a camouflaged wall stays usable instead of becoming a puzzle.
- **A face can be hidden**, and it hides the overlay only — the base coat stays, so the block is still a full cube
  for lighting.
- **A dyed block tints its frame and keeps its screen the colour it was drawn**, because the base coat carries the
  tint index and the overlay carries none.

**The overlay is baked on exactly the faces a block is designed with, and hiding is subtraction.** Six booleans on
the blockstate was the idiomatic alternative and it multiplies every block in the mod by 64 — with a facing and a
dye already there the automation nodes would pass six thousand states each. It also has a second, less obvious
payoff: a block's inventory icon can stay its own model, because an icon is drawn with no position to look a
per-block mask up for. A terminal baked with six screens would be a hotbar cube with a screen on every side.

**Appearance moved off the blocks and onto a Paint Brush.** Before this, applying a facade was "right-click one of
our blocks holding any block", which meant carrying oak planks past a Hub facaded the Hub instead of opening it —
and the patch for that was a rule saying "unless the Tuner is in your other hand", which is not a rule a player can
guess. That whole gate is gone. The brush is the gate, and what happens is decided by the other hand: a block
facades, a dye recolours, an empty hand toggles the clicked face, sneak strips. `NetworkNodeBlock.useItemOn` is
final and subclasses override `useNonPaintItemOn`, so a block added later cannot silently be unpaintable.

Two things found on the way:

- **The monitor's cullface was on the wrong quad.** The visible quad at `z=14` declared `cullface: north`, so a
  solid block standing where the player looks from culled the screen itself. It is on the `z=16` quad now, the one
  against the wall. Test-plan row 131.
- **Facades and face masks are one saved record and one packet**, because the mesher needs both to draw one block.
  The save field keeps its old name and an old entry's donor is still optional-with-a-default, so a world saved
  before face masks existed loads with no migration step.

API-NOTES gained **§29** (there is no `render_type` in a 26.2 model — the chunk layer comes from the sprite's own
transparency, and coplanar quads still z-fight across passes, so the overlay is inflated) and **§30** (baked-quad
filtering, and that a variant rotation is applied at bake time so a face mask read off `getQuads` is in world
space).

### `e2a1df2` — Cables

_§4.16. Step 3 of the build order, and the largest single piece of the round._

Six blocks — Cable, Link Cable, Tool Cable, and Import/Export/Stock Cable — plus the cut gesture that is the
reason §1's non-goal against wrench-walking is qualified instead of absolute.

**Each cable form extends its own full block's class**, so a Link Cable *is* a `StorageLinkBlock` and an Import
Cable *is* an automation node: same block entity, same filter, same rate limit, same Config Card, same placement
rule. §4.16's "same wiring, no new logic" is therefore true by construction rather than by two implementations
agreeing, and its promise that an IO cable "keeps its target from placement, as the block form does" is not
something the cable implements — it is something it cannot avoid.

**A cable's arms are not on its blockstate.** Which of the six it reaches on is worked out per position when a
chunk is meshed and when something collides with it. Six connection booleans would have cost about **23,000 extra
blockstates** across the six forms, because our blocks already carry a dye and the automation cables a six-way
facing on top of it — close to doubling the whole game's blockstate count for something no rule ever reads. The
filter that drops an unconnected arm's quads is the same one that hides a face and the same one that leaves an
overlay showing under a facade: all three are subtraction, so all three are one class.

**Cuts live in the saved graph beside the dyes**, for the dyes' reason: connectivity may not depend on a chunk
being loaded. They are read on both sides of the adjacency test, because a cut belongs to the *join* rather than to
the cable that was clicked — a one-sided read would draw an arm into a neighbour that was not drawing one back.
Cutting re-seats both positions in the component index, so severing the only path between two halves really splits
the network and the far half's terminal says it has no hub.

Three things that would each have been a silent bug:

- **`hasDynamicShape()`.** Without it `BlockStateBase` caches a collision shape computed against an *empty* world,
  so every cable would collide as a bare six-pixel core with no arms, forever, with nothing in the log and the
  visual perfectly correct. API-NOTES §31.
- **A facaded cable is a full cube to walk into as well as to look at.** §4.16 says a facaded cable draws the donor
  block whole; a cable you can walk through is not hidden, it is a trap.
- **The automation cables had to join the node block entity's valid-block set.** A `BlockEntityType` that does not
  claim a block returns null from `create`, so an Import Cable would have had no settings and nothing to save.
  Test-plan row 145 exists for exactly this.

The per-position client maps that a *shape* reads had to move out of the client package. `getShape` is handed a
bare `BlockGetter` often enough that the "else read the client mirror" branch is reachable on a dedicated server,
where a class importing `Minecraft` is a `NoClassDefFoundError` waiting for the first collision check. So the maps
are common (`network/CableCutView`, `network/PaintView`) and the client keeps only the half that genuinely needs a
client — applying the packet and dirtying the section. API-NOTES §32.

**The Tuner's gesture picks the side from the hit position rather than the clicked face**, because clicking the top
of a cable's north arm reports UP. If the click landed past the core along some axis, that axis wins; otherwise it
landed on the core and the clicked face is the answer. Both halves are needed — cutting is aiming at an arm and
restoring cannot be, since the arm is no longer drawn.

### `a8f2678` — A Backpack Dock you can read from across a room

_`docs/TEXTURES.md` §4.1. Step 5 of the build order._

The second half of _"backpack dock would look very good as a model instead of a block so items could be visible
inside"_. A back plate three pixels deep against the wall, two two-pixel arms and a shelf across the bottom, with
the dock's role overlay on the plate you see through the gap. **No new textures**, exactly as the proposal said.

The collision shape follows the model, for the same reason a facaded cable is solid. Unlike a cable this shape
depends only on the blockstate, so vanilla's per-state cache is correct for it and `hasDynamicShape` is not needed.

The only thing this changed in the renderer is how far along its facing the pack sits — from a hair proud of a
cube's face, which was the only place a pack could hang when the dock was a cube, to three pixels in and framed by
the arms. Splitting the two apart that way is why the pack was visible a whole feature before the bracket was.

### `173a59b` — The Tuner takes a cable off in one swing

_The half of round 4's cable note the decisions write-up recorded and then lost._

The note was _"add a wrench that could unlink and break them instant with a right click, normanlly breakable too
but needs time"_. The decisions table below recorded the unlink half and not this one, which is the kind of gap
this document exists to stop. Both halves work now: by hand a cable takes as long as the block it is the thin form
of, and with the Tuner it comes away at once and drops.

**Left-click rather than right-click, and that is a deviation from what was asked.** Right-click is the cut
gesture, decided later in the same round and load-bearing enough to qualify §1's non-goal; one button cannot mean
both "sever this join" and "take the whole block". Say so if the other way round is wanted — it is a two-line
change and the cut gesture would have to move.

### A gametest for cables found a bug in colour segregation

_No row asked for this. It is what a test written for a new feature turned up in an old one._

`cuttingACableSplitsTheNetwork` — hub, two cables, a link, cut the join between the cables — **failed on its first
run**, and not on the cable code. Cutting stored the mask and then asked the graph to re-derive connectivity around
the position, and `ComponentIndex.remove` decides whether to walk for a split by counting the neighbours the
adjacency rule still joins. With the cut already written, the edge that had just been severed was invisible to it,
the cable looked like a leaf, and **no split was looked for at all**: the two halves went on sharing one network id,
so the far half never reported that its hub was gone.

The fix is the ordering, and it is now one method with the reason on it (`NetworkGraphData#reseat`): remove the
position under the *old* rule, then apply the change, then re-place under the new one. Nothing has to be done to the
neighbour on the other side — removing under the old rule already split the component correctly.

**The same fault was in the colour path, and had been for as long as `colorSegregation` has existed.** `Painting`
wrote the colour and then asked for a re-derive, in that order, so dyeing a trim in the middle of a run never
actually split a network. It was never seen because the option ships off, and it was never going to be found by
the feature that had it — the two share this method, so they shared the bug. That is the argument for the gametest
layer in one paragraph: neither of these is reachable from a unit test, and only one of them was being looked for.

Test-plan rows 136–138 cover the cable half; row 117 and row 146 cover the colour half.

---

## Deviations, stated plainly

Four places where what shipped is not what the spec or the note said. Each is a decision rather than a gap, and
each is cheap to reverse if it is the wrong one.

| What was asked | What shipped | Why |
| --- | --- | --- |
| §8.3's **face screen** — six faces, multi-sided, copy-from | Right-click the face you mean, with an empty other hand | The screen is UI work and this round was told to leave the UI. Clicking a face is fewer steps than opening a list of six and finding it, so nothing is blocked; what is missing is doing a whole wall at once. |
| §8.3's **multi-sided** option | Not available | It needs overlay quads on faces the model never baked. §8.1's geometry is "the faces the block is designed with", and that choice is what keeps the blockstate count and the inventory icons sane. It waits with the screen that would drive it. |
| Dyes on a **plain right-click** | Dyes need the Paint Brush too | Round 3 asked for appearance to be a tool's job. Two tiers — bare-handed on wiring, tool-gated on anything with a screen — was the rule nobody could guess. One rule, no exceptions. |
| The wrench breaks a cable **on right-click** | Left-click | Right-click is the cut gesture. See the `173a59b` entry. |

And one limit that is not a decision so much as a boundary of what a mesh thread can see: **a cable's arm is a
hint, not the wiring.** It reaches our own blocks and anything in `vstorage:cluster_members`, because that is what
a blockstate can answer. Cluster membership in code is more generous — "anything exposing an item handler, unless
blacklisted" — so a modded container that advertises a handler without joining the tag *is* networked and draws no
arm. That is the safe direction of the two: the cable understates what it reaches, and holding the Tuner answers
the question properly.

---

## Decisions the user has made

Everything in this section is settled. It is recorded here so that picking any of it up does not mean
re-litigating it, and so the reasoning survives the conversation it was decided in.

### Cables were planned all along

The premise this document doubted in `4f28a43` was right and the doubt was wrong. The user: _"so if cables werent
in overview that was somewhere lost along the way, they were initially planed"_. They are restored as **§4.16
Cables** rather than treated as new scope.

| Question | Decision |
| --- | --- |
| What is a cable? | A Storage Trim that is thin instead of a full cube. Same wiring, same network, **no new logic** — the network is still adjacency (§3.3), still no channels or bandwidth. |
| Cables and trims together? | **Freely mixed.** One network. Trims stay the full-block option you facade into a wall; cables are the ones you want to see. |
| Which blocks get a cable form? | _"all functionall block have a cable variant … but not blocks like the terminal, hub, just the linking blocks or with export/import utility"_ — so Trim, Storage Link, Import, Export, Stock and Tool Link. Not the hub, either terminal, the benches, the rack, the monitor or the wireless blocks: those are things you stand at. |
| Facades? | _"also facaded versions of all cables needed"_ — every cable form takes one, and a facaded cable draws the donor block whole. |

### The wrench is the Tuner, and it configures topology only

_"i only want it as a tool to config the pipe linking, cant really do that without a tool logicaly"_, and
separately _"make it be the wrench for pipes"_ — so **no new wrench item**. The Tuner keeps revealing the network
and gains the job; the Paint Brush takes the "hold the Tuner to paint" job off it, which leaves both items doing
one nameable thing.

**§1's non-goal is qualified, not deleted.** The table forbade "wrench-walking to configure anything"; it now
forbids configuring *settings*, with cable topology as the one stated exception. The distinction is real and worth
keeping stated: _"these two runs must not join"_ is not a sentence the Hub's list of clusters can express, because
the answer is a place and neither run is a cluster.

- Right-click a cable's face cuts the link to that neighbour; right-click it again restores it.
- **No restore-all-six gesture**, at the user's explicit request: _"no restore all six, it will be annoying
  because sometimes you need to be shifting to access the pipe"_. Sneak is how you reach a cable you are standing
  on, so sneak cannot also mean something else here.
- Cutting really splits the network when that face was the only path (§3.3). Each half then needs its own hub, and
  the existing hubless and two-hub states already say so.
- An import, export or stock cable keeps its target from placement, as the block form does, so the Tuner never
  re-points one. Cutting and targeting are different jobs and only the first needs a tool.
- **The Tuner also breaks a cable in one swing**, which this table failed to record when it was written and the
  original note asked for: _"add a wrench that could unlink and break them instant with a right click, normanlly
  breakable too but needs time"_. It shipped on **left**-click, because right-click is the cut gesture above — see
  the `173a59b` entry and the deviations table.

### One base coat, and faces on top of it

_"one is enough an initial texture for this mod, which i will pick based on the finished crafting recipies, and
the rest variants will be from facading"_.

§8.1: one shared background for the whole mod, plus one transparent 16×16 overlay per **role** — terminal,
crafting, import, export, stock, bench, salvage, rack, dock, monitor, link, hub. A decorated face draws two quads
at the same coordinates, which is what vanilla does for a lit furnace's front.

- **405 → about 14 textures**, and a new block costs **one** file instead of thirty.
- A facade replaces the base coat and **leaves the overlay**, so a terminal disguised as oak planks still has its
  screen. Today a facade has to hide the whole texture.
- A cable is one overlay and a slim model, not a texture set — which is most of why cables got cheap between the
  doubt in `4f28a43` and now.
- The user picks the actual base texture once the recipes are final, so the plumbing can land against a
  placeholder and nothing is blocked on drawing.

### Hiding a face means hiding the overlay

_"hide the overlay"_. The base coat stays, so the block is still a block — just an anonymous one. Drawing nothing
at all was the alternative and was rejected: it reads as a hole in a wall, and it stops the block being a full
cube for lighting.

### Mirrored priority mirrors around zero

_"around 0, and to the system it makes sense when you think about it"_ — with the routing argument quoted in the
`2b7f7db` entry above. Shipped.

---

## Not done yet

Two features and one judgement call, and all three of them are the same piece of work: **the UI round**. That is
where this branch stops, on instruction.

### What is left, and why each is UI work

| # | Work | Size | Why it waits |
| --- | --- | --- | --- |
| 1 | **§8.3's face screen** | Medium | A list of a block's six faces, a **multi-sided** option and a **copy from** control so a wall of terminals can be set once. The gesture that replaced it covers one face at a time, which is enough to use the feature and not enough to dress a room. Multi-sided also needs geometry §8.1 does not bake — see the deviations table. |
| 2 | **Network-item search** | Medium | A searchable list of what the network *holds*, wherever an item can be picked. The dragging half is done (`65ac702`). What is left is a sync path neither `HubMenu` nor `NodeMenu` has: neither is sent the item list. **That packet is the real cost, not the widget**, and it is the one piece here that is as much server work as screen work. |
| 3 | **The terminal's control row** | Small | Still text buttons where the reference has an icon column. Doing it means drawing icons, which is the same art conversation as the base coat — worth waiting for that rather than drawing a set that then has to match a new frame. |

### The UI work — mostly done, and what is left of it

The user was explicit: _"really try with the ui its the most important part of the mod ... a nice ui will get more
users than a functional mod"_, and gave a reference — the layout of
[Extended Terminal](https://modrinth.com/mod/extended-terminal) (repo `mc-myo-s-mod/ExtendedTerminal`), **but
vanilla-looking, not AE2-looking**. The repo is an AE2 addon, so its _appearance_ is the wrong half to copy; what
is wanted is its ergonomics — a large scrollable grid, search at the top, icon controls in a column, tabbed side
panels.

`VSPanel` is the shared kit (`tab`, `row`, `header`, `scrollbar`, `clip`, `durabilityBar`, plus the
`STRIPE`/`RULE`/`SELECT`/`GOOD`/`WARN`/`DANGER`/`WHOLE` palette) and **every list in the mod is on it**: the
Salvage Bench and node screen were rebuilt, the Hub has tabs, steppers, cluster picking and five shared lists, and
the terminal's grid plus both overlays followed in `add6871` and `954a0d6`.

What is left needs the user's eye before the work:

- **The rebuilt screens have never been in a game.** The mockups in the review artifact are the closest anybody has
  looked at them. The row that most needs a real look is the second line of every list row, where a name, a count,
  a source and a bar all had to fit.
- **Nor has anything the second half of this round built.** Test-plan lane 4 is the answer to that and it comes
  first: there is no point polishing a screen on a build whose blocks have not been looked at.

### Art, which is not code and is not blocked on any of it

Seventeen block textures and two item sprites, all placeholders, all listed in `docs/TEXTURES.md` with the reason
each one is wrong:

- **`overlay/monitor.png` and `overlay/anchor.png` are fully opaque**, which means the base-coat split has not
  actually happened for those two blocks — the placeholder is the old texture with nothing showing through.
  `overlay/bench.png` at 79% is the next one.
- **`item/paint_brush.png`** is a generated brush shape. It reads as a brush and as nothing else in the mod, which
  is enough to test with and not enough to ship.
- **`item/wireless_crafting_terminal.png`** is still a byte-for-byte copy of the plain terminal's sprite. The two
  sit in the same hotbar.
- **The base coat itself** is the old `storage_trim.png`. The user said they would pick it once the recipes are
  final, and the recipes are final now.

## Where to pick it up

```bash
cd C:/Users/MSI/OneDrive/Pulpit/VanillaStorage
git status --short --branch      # the round-4 commits are all on this branch
./gradlew build                  # must pass before anything else
```

Then, in order:

1. **Read [Decisions](#decisions-the-user-has-made) and
   [Deviations](#deviations-stated-plainly) first.** Nothing in either is open. Re-opening a settled question costs
   the user a second answer to a question they already gave; not reading the deviations costs them a surprise.
2. **Get lane 4 of the test plan run.** 42 rows, none of them ever played, covering everything the second half of
   this round built. It is split into three tables so it can be three sittings, and if there is time for only one
   it should be **cables** — the newest code and the only part that can split a network.
3. **Then the UI round**, in the order of the table above. The face screen first, because it is the one piece of
   §8 that is missing rather than deferred by choice.
4. **Do not re-run the test-plan rows already marked fixed** until a new build is in the user's hands: they run the
   game, we do not. When the branch is ready, the rows to send back are 7, 26, 27, 31, 46–53, 61–65, 76–82, 85, 86,
   95, 98, 99, 101, 109–114, and the whole of lane 4.

Two rows need their **Expect** column corrected rather than re-running, and both are the plan being wrong rather
than the mod:

- **Row 16** — "flagged as conflict but thats normal behaviour". The user answered their own row. A key bound to
  Space _is_ a conflict with Jump and vanilla is right to say so; the plan should not expect otherwise.
- **Row 103** — the plan asserts "priority wins over the top-up pass", which contradicts §5.1 and the code. See
  the `dd0b323` entry above.

And **row 5 is now impossible**: it sneak-scrolls a hub, a trim and a terminal and expects the frame material to
cycle. §8.2 removed the frame materials, so there is nothing to cycle. It is left in place rather than edited
because its Result column is the user's writing and moving rows invalidates results already recorded — but it
should be struck through by whoever next edits the plan's structure, and row 160 in lane 4 is the migration test
that replaces it.

Two standing hazards, both of which have cost real results:

- **Never run `runData` or `runServerData` while a dev client is open.** It cost three results in Phase 2.
- **Never overwrite the jar while the game is running.** A JVM classloads lazily out of the jar all session, so a
  whole round of symptoms — "no recipe" for an iron pickaxe, a terminal stuck reading the network,
  `NoClassDefFoundError` on our own inner classes — came from exactly that and none of them were bugs. `deployJar`
  refuses now.
