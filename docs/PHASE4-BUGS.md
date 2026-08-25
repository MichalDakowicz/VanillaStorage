# Round 4 — what the test plan found, what changed, and what is left

Branch: `codex/phase4-config-card`. Base: `main` (which already carries the first eleven commits of the round).
The round's results are the **Result** column of `docs/TEST-PLAN.md`, banked in commit `01870c3` before any code
moved, together with the **USER NOTES** section the user wrote at the bottom of that file.

**This round is not finished.** The write-up below is split so that is unambiguous: everything under
[Fixed](#fixed) is committed and compiles; [Decisions](#decisions-the-user-has-made) records what has been
settled and is now merely work; everything under [Not done yet](#not-done-yet) has a plan and no code.
[Where to pick it up](#where-to-pick-it-up) is the resume instruction.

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

### `2a82df2` — A Backpack Dock you can read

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

No code. §4.16 is new and restores **pipes**; §1's non-goal is qualified rather than deleted; §8 is rewritten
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

---

## Decisions the user has made

Everything in this section is settled. It is recorded here so that picking any of it up does not mean
re-litigating it, and so the reasoning survives the conversation it was decided in.

### Cables were planned all along

The premise this document doubted in `4f28a43` was right and the doubt was wrong. The user: _"so if cables werent
in overview that was somewhere lost along the way, they were initially planed"_. They are restored as **§4.16
Pipes** rather than treated as new scope.

| Question | Decision |
| --- | --- |
| What is a pipe? | A Storage Trim that is thin instead of a full cube. Same wiring, same network, **no new logic** — the network is still adjacency (§3.3), still no channels or bandwidth. |
| Pipes and trims together? | **Freely mixed.** One network. Trims stay the full-block option you facade into a wall; pipes are the ones you want to see. |
| Which blocks get a pipe form? | _"all functionall block have a pipe variant … but not blocks like the terminal, hub, just the linking blocks or with export/import utility"_ — so Trim, Storage Link, Import, Export, Stock and Tool Link. Not the hub, either terminal, the benches, the rack, the monitor or the wireless blocks: those are things you stand at. |
| Facades? | _"also facaded versions of all pipes needed"_ — every pipe form takes one, and a facaded pipe draws the donor block whole. |

### The wrench is the Tuner, and it configures topology only

_"i only want it as a tool to config the pipe linking, cant really do that without a tool logicaly"_, and
separately _"make it be the wrench for pipes"_ — so **no new wrench item**. The Tuner keeps revealing the network
and gains the job; the Paint Brush takes the "hold the Tuner to paint" job off it, which leaves both items doing
one nameable thing.

**§1's non-goal is qualified, not deleted.** The table forbade "wrench-walking to configure anything"; it now
forbids configuring *settings*, with pipe topology as the one stated exception. The distinction is real and worth
keeping stated: _"these two runs must not join"_ is not a sentence the Hub's list of clusters can express, because
the answer is a place and neither run is a cluster.

- Right-click a pipe's face cuts the link to that neighbour; right-click it again restores it.
- **No restore-all-six gesture**, at the user's explicit request: _"no restore all six, it will be annoying
  because sometimes you need to be shifting to access the pipe"_. Sneak is how you reach a pipe you are standing
  on, so sneak cannot also mean something else here.
- Cutting really splits the network when that face was the only path (§3.3). Each half then needs its own hub, and
  the existing hubless and two-hub states already say so.
- An import, export or stock pipe keeps its target from placement, as the block form does, so the Tuner never
  re-points one. Cutting and targeting are different jobs and only the first needs a tool.

### One base coat, and faces on top of it

_"one is enough an initial texture for this mod, which i will pick based on the finished crafting recipies, and
the rest variants will be from facading"_.

§8.1: one shared background for the whole mod, plus one transparent 16×16 overlay per **role** — terminal,
crafting, import, export, stock, bench, salvage, rack, dock, monitor, link, hub. A decorated face draws two quads
at the same coordinates, which is what vanilla does for a lit furnace's front.

- **405 → about 14 textures**, and a new block costs **one** file instead of thirty.
- A facade replaces the base coat and **leaves the overlay**, so a terminal disguised as oak planks still has its
  screen. Today a facade has to hide the whole texture.
- A pipe is one overlay and a slim model, not a texture set — which is most of why pipes got cheap between the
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

Nothing here is declined. Each has a decision already made where one was needed, so picking it up does not mean
re-deciding it.

### Defects and small requests

| Row / note                                                                        | What is needed                                                                                                                                                                                                                          | Notes toward it |
| --------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | --------------- |
| **16** — keybind flagged as conflicting with Jump                                 | **No code change.** The user answered their own row: "flagged as conflict but thats normal behaviour". The expectation in the test plan is wrong, not the mod. Fix the _plan's_ Expect column when the plan is next edited, and say so. |

### The build order, and why it is this order

Three of the four decisions above change each other, so the sequence is not arbitrary:

| # | Work | Size | Why here |
| --- | --- | --- | --- |
| 1 | **Base coat and overlays** (§8.1) | Large | Everything else depends on it. Splitting the texture into background plus role overlay is what makes "hide a face" mean anything and what makes a pipe one overlay rather than a texture set. New model templates and a datagen pass; can land against placeholder overlays, so nothing waits on art. |
| 2 | **Paint Brush** (§8.3) | Medium | Needs the overlays to exist before "hide this face" is expressible. New item, plus the face screen drawn in the review artifact. Takes the "hold the Tuner to paint" gate off the Tuner. |
| 3 | **Pipes** (§4.16) | Large | Six blocks — Pipe, Link Pipe, Import/Export/Stock Pipe, Tool Pipe — plus six cut-state booleans read by the connectivity walk, plus the Tuner gesture. Cheap on the base coat and expensive without it, which is the whole argument for doing 1 first. |
| 4 | **Network-item search** | Medium | The dragging half is done (`65ac702`). What is left is a searchable list of what the network *holds*, which needs a sync path neither `HubMenu` nor `NodeMenu` has — neither is sent the item list. That packet is the real cost, not the widget. |
| 5 | **Backpack Dock bracket** | Small | `docs/TEXTURES.md` §4.1. The renderer is done (`2a82df2`) so the pack is already visible; what is left is the block's own silhouette — a template, a model and a collision shape. One model now rather than fifteen, since the variants went. |

### Notes toward the base coat, so the next session does not re-derive them

- The three templates in `assets/vstorage/models/block/` — `tinted_cube_all`, `tinted_cube_orientable`,
  `tinted_monitor` — are where the second quad goes. Each decorated face needs the overlay drawn a hair proud of
  the base coat at the same coordinates; vanilla's lit-furnace front is the reference.
- **Every face already carries `tintindex: 0`** and that must survive, or dyes stop working. The overlay probably
  wants *no* tint index, so a dyed block tints its frame and not its screen — worth checking against a dyed
  terminal before committing to it.
- `VSModels` is already down to four generator methods with no variant dispatch, which is the shape this change
  wants. The texture mapping is the only part that grows: `#all` becomes `#base` plus `#overlay`.
- The 27 interim textures are the old oak set. Ten of them are `_front` files that become the overlays almost
  directly; the other seventeen collapse into the single base coat.

### The UI work — mostly done, and what is left of it

The user was explicit: _"really try with the ui its the most important part of the mod ... a nice ui will get more
users than a functional mod"_, and gave a reference — the layout of
[Extended Terminal](https://modrinth.com/mod/extended-terminal) (repo `mc-myo-s-mod/ExtendedTerminal`), **but
vanilla-looking, not AE2-looking**. The repo is an AE2 addon, so its _appearance_ is the wrong half to copy; what
is wanted is its ergonomics — a large scrollable grid, search at the top, icon controls in a column, tabbed side
panels.

`VSPanel` is now the shared kit (`tab`, `row`, `header`, `scrollbar`, `clip`, `durabilityBar`, plus the
`STRIPE`/`RULE`/`SELECT`/`GOOD`/`WARN`/`DANGER`/`WHOLE` palette) and **every list in the mod is on it**: the
Salvage Bench and node screen were rebuilt, the Hub has tabs, steppers, cluster picking and five shared lists, and
the terminal's grid plus both overlays followed in `add6871` and `954a0d6`.

What is left is a judgement call rather than a gap, and it needs the user's eye before the work:

- **The terminal's control row is still text buttons** where the reference has an icon column. Doing it means
  drawing icons, which is the same art conversation as the base coat — so it is worth waiting for that rather
  than drawing a set that then has to match a new frame.
- **The two rebuilt screens have never been in a game.** The mockups in the review artifact are the closest
  anybody has looked at them. The row that most needs a real look is the second line of every list row, where a
  name, a count, a source and a bar all had to fit.

---

## Where to pick it up

```bash
cd C:/Users/MSI/OneDrive/Pulpit/VanillaStorage
git status --short --branch      # the round-4 commits are now on the current branch
./gradlew build                  # must pass before anything else
```

Then, in order:

1. **Read [Decisions](#decisions-the-user-has-made) first.** Nothing in it is open. Re-opening a settled question
   costs the user a second answer to a question they already gave.
2. **Base coat and overlays** is step 1 of the build order above, and the notes toward it are there so this does
   not start from scratch. It can ship against placeholder overlays.
3. **Then the Paint Brush, then pipes.** The order matters — see the table.
4. **Do not re-run the test plan rows already marked fixed** until a new build is in the user's hands: they run
   the game, we do not. When the branch is ready, the rows to send back are 7, 26, 27, 31, 46–53, 61–65, 76–82,
   85, 86, 95, 98, 99, 101, 109–114.

Two rows need their **Expect** column corrected rather than re-running, and both are the plan being wrong rather
than the mod:

- **Row 16** — "flagged as conflict but thats normal behaviour". The user answered their own row. A key bound to
  Space _is_ a conflict with Jump and vanilla is right to say so; the plan should not expect otherwise.
- **Row 103** — the plan asserts "priority wins over the top-up pass", which contradicts §5.1 and the code. See
  the `dd0b323` entry above.

**New rows the next round needs**, for work that had no row because the feature did not exist: the Config Card's
four slots, its sneak-scroll and its picker; the Wireless Crafting Terminal, including that closing it returns the
grid; R and U over a crafting-planner row; a JEI drag into each of the three filters that now take one; a Stock
Node set to Top against a furnace; a Backpack Dock with and without a pack in it, **including after a reload** —
the standing rule about every block that holds items; the Priority tab's axis set to **Mirrored**, checking both
that a drag writes 10/−10 and that a stepper nudge re-derives rather than drifting; the Tuner's outline around a
chest wall and around a single block; and a placed block **from a world saved before `63aaacf`**, which is the one
migration this round has — it should keep working and simply look different.

One thing to be careful of, because it has cost three results before: **never run `runData` or `runServerData`
while a dev client is open.**
