# Phase 3 — what the third test round found

`docs/PHASE3-TEST-PLAN.md` run against a real world, plus the Phase 2 rows that were left open in
`PHASE2-BUGS.md`. Written up the same way: what happened, why it happened, what was changed.

Eighteen entries. **Two of them are why most of Phase 3 read as broken** — one a subtraction that
overflowed, one a probe with an invalid argument. Neither was more than a line.

---

## 1. The automation nodes never ran. Not once, on any world — `[fixed]`

> *"AB1: they dont move into the system"*, *"AB3: ui works but doesnt pull still"*, *"AC2: fail"*,
> *"AD1: doesnt fill"*, *"AD2: doesnt refill"*, *"AD8: doesnt work"*, and every `cant check` row under AE.

`AutomationNodeBlockEntity.run` began with the obvious rate limit:

```java
private long lastRun = Long.MIN_VALUE;   // "never ran"
...
if (gameTime - this.lastRun < VSConfig.SERVER.nodeInterval.get()) {
    return false;
}
this.lastRun = gameTime;
```

`Long.MIN_VALUE` is the natural sentinel for "never", and it is the one value that breaks this expression.
A game time of a few thousand minus `Long.MIN_VALUE` **overflows** and wraps to a large *negative* number, which
is less than any interval — so the gate said "not yet", returned before the assignment that would have fixed
`lastRun`, and did so again on every tick for ever. Every Import, Export and Stock Node in the game was a decorative
block. `/vstorage graph` listed them, their screens worked, their filters saved, their Config Cards copied — and
`run` returned `false` on line one, permanently.

Three things are worth taking from it beyond the fix:

- **The unreachable code was the whole feature.** Everything AB, AC, AD, AE and AN3 tested is downstream of that
  line, which is why the plan reads as a wall of failures with no pattern in it. When a whole section fails at
  once, the shared prefix is the suspect, not the section.
- **`a - b < c` on longs is not a comparison, it is arithmetic.** The interval test now lives in
  `NodeMath.intervalElapsed`, next to the other three pieces of node arithmetic, with the sentinel handled
  explicitly and a backwards time jump treated as elapsed. `NodeMathTest` pins all three cases, including the
  one that regressed.
- **`SalvageBenchBlockEntity` had the identical line**, copied along with the pattern, so automated salvage
  (§4.14) was dead in exactly the same way. Both now call the shared helper.

## 2. Dye was consumed and nothing changed colour, on nine blocks — `[fixed]`

> *"AA5: success, takes the dye but doesnt change color"*

The dye gesture lives on `NetworkNodeBlock`, so it works on every block that extends it. The **tint source** that
draws the colour was registered for four of them:

```java
event.register(List.of(dye),
        VSBlocks.STORAGE_TRIM.get(), VSBlocks.STORAGE_LINK.get(),
        VSBlocks.NETWORK_HUB.get(), VSBlocks.STORAGE_TERMINAL.get());
```

The nodes, the Crafting Terminal, the Artisan Bench, the Salvage Bench, the Resonator and the Storage Monitor all
have the `color` blockstate, all stored the value, all consumed the dye, and all drew white — because an
unregistered block tints white, and white is the texture unchanged. Nothing failed anywhere; the colour simply had
nowhere to be applied.

Registered now for every block that carries `NetworkNodeBlock.COLOR`, and the class comment states the rule so the
next block cannot be added without it. The Armory Rack stays out on purpose: it is not a `NetworkNodeBlock`, has no
`color` property, and its colour is its wood.

## 3. A node placed beside a chest faced the floor — `[fixed]`

> *"AA1: the funnel is always on the underside"*

The blockstate rotations are right and so is `getClickedFace().getOpposite()`. What produces "always on the
underside" is placing the node **on the ground next to** the chest rather than against its side: the clicked face is
the floor's top, so the node correctly faces down, into the floor, and then has nothing to do for ever. That is
working as specified and it is a bad specification — a hopper gets away with "the face you clicked" because it has
gravity to fall back on, and a node has six faces and no reason to prefer one.

`AutomationNodeBlock.getStateForPlacement` now tries the clicked face first, and if nothing on the other side of it
exposes an item handler it turns to a face that does, preferring where the player was looking. It settles for the
clicked face only when no neighbour could be worked on at all, which is the case the placement hint already covers.

## 4. The monitor's item and number faced into the wall, at the wrong edge of the block — `[fixed]`

> *"the monitor shows the number oposite side and on the oposite face of the block … the sprite hovers on the edge
> of the block not the monitor"*

Two independent errors in four lines of `StorageMonitorRenderer.submit`, and the report separated them correctly.

`Axis.YP.rotationDegrees(θ)` sends local `+Z` to `(sin θ, 0, cos θ)`, and `Direction#toYRot` runs the other way
round the compass, so the angle that points local `+Z` out of the monitor's face is exactly `-facing.toYRot()`. The
code added `180`, which pointed it into the wall — hence a number legible only from behind the block.

The translate was `-0.44`, i.e. most of the way to the *far* side of the cell. The monitor's plate is the last two
pixels of its cell, hugging the block it is mounted on, so its visible surface is `6/16` **short of** the centre,
not in front of it. The item was therefore floating in mid-air at the opposite edge. Both are now derived from the
plate's own thickness, with a named constant that says where the surface is.

## 5. Left-clicking a monitor took a whole stack — `[fixed]`

> *"left click gets a stack not one, shift click should get a stack"*

Working as §4.8 and T4 said, and the reporter is right that it is the wrong default. A monitor is a tap on the
wall; punching it for one torch is the gesture people make a hundred times a session, and "I only wanted one" is
not undoable once sixty-four are in the pack. One item a click now, a stack while sneaking — the same modifier that
already assigns the item, so there is one rule to remember rather than two.

## 6. The Artisan Bench's upgrades did not drop — `[fixed]`

> *"AJ11: upgrades dont drop"*

The drop was in `affectNeighborsAfterRemoval`, which runs *after* the block has gone. Whether the block entity is
still reachable at that point depends on the path that removed it, which is why the Armory Rack got away with the
same pattern and the bench did not. The upgrades now drop from `playerWillDestroy`, which runs while the bench is
still standing and the container is certainly there. The removal hook is kept for explosions and pistons, and
`Containers.dropContents` empties as it drops, so the two cannot both fire.

**The general rule:** if code needs a block entity, run it before the block is removed. "After removal" is for
neighbour updates.

## 7. Four untyped slots for five upgrades, and a summary drawn over the inventory — `[fixed]`

> *"AJ2: should be 5 slots for each upgrade even better if directly locked to them with a dim icon, for speed allow
> 3 inputted"*, *"AJ3: success, but overlays ui"*

Both were asked for and both were right.

"Capacity 4" was never a budget anybody designed — it was the number of slots that happened to be drawn, against
five upgrades one of which stacks three times. A player could fill the bench with Speed Upgrades and then be unable
to fit the Sub-recipe Upgrade that decides whether the planner works at all, with nothing on the screen saying so.
There is now one slot per `CraftingUpgrade`, indexed by its ordinal, each refusing everything but its own kind and
holding as many as `maxUseful` — three for Speed, one for the rest. Empty slots draw a dim ghost of what belongs
there, because a typed slot whose type is invisible is worse than an untyped one: you try, it refuses, and nothing
explains why. A bench saved under the old layout has its upgrades re-bucketed on load.

The overlap was arithmetic: four summary lines from y=62 at 10px each, with the inventory label at y=73 and its
first slot row at y=84. The inventory now starts at 104.

## 8. The planner opened asking for sixty-four of everything — `[fixed]`

> *"AK4: doesnt go after working it out, also base number should be 1 not 64"*, *"AK8: success, by one step also
> needed"*

`PlannerOverlay.open` set the amount to the item's maximum stack size, so clicking a diamond pickaxe asked "how do
I make 64 diamond pickaxes" and every row came back red. It starts at 1 now — the question the player actually
asked — and the stepper is right there for the rest: eight a click, sixty-four with shift, one with control.

It is not why the planner never answered — see entry 18 for that — but it is why a plan that *did* answer would
usually have refused to run: `TerminalCrafting.start` rejects an incomplete plan, and a plan for sixty-four of a
thing you have the materials for one of is incomplete.

## 9. Bulk crafting could quietly destroy part of a result — `[fixed]`

> *"AG8: success, but also should place the excess if can craft into the inventory"*

`craftAll` did `if (!player.getInventory().add(result)) break;`. Vanilla's `Inventory#add` returns "something went
in" and leaves the remainder **in the stack it was handed** — so a result that half fitted added half, returned
true, and the loop carried on; and one that fitted partway on the last iteration was added partway and then the
loop broke with the remainder still in a local variable, which is to say gone.

Room is now checked before the craft rather than inferred from the add, so a shift-click crafts every set that
actually fits and stops cleanly at the one that does not. That is also what the report asked for: it used to stop
one craft early.

## 10. The crafting grid is the block's now, not the screen's — `[fixed, as a change of mind]`

> *"AG9: success, but actually make them stick in the crafting grid like a container, remember to keep its inventory
> on reload"*, *"AG10: success, but needs changeing as said above"*

The old behaviour was defensible — a crafting grid is a workbench, not a chest, so closing the screen tipped it back
into the network — and in play it is wrong. A terminal is a station you come back to, half a recipe laid out is work
in progress, and closing the screen to go and fetch the ninth ingredient threw away the eight already placed.

The nine stacks now live on `CraftingTerminalBlockEntity`: saved with the block, reloaded into the menu when it
opens, dropped when the block is broken. Nothing is hidden and nothing is lost. A **Clear** button (the small `x`
beside the result) does what closing the screen used to, because a behaviour players relied on cannot simply
disappear — it has to become a button. A Wireless Terminal has no block to remember with, so it keeps the old
close-empties rule, which is also the only safe answer there.

T4 of the test plan — "reopen it: the grid is empty" — is now wrong on purpose.

## 11. JEI circled the wrong ingredient — `[fixed]`

> *"AH3: marks but very wrongly, it doesnt go according to the recipe but slot by slot so if its a .## recipe and im
> lacking one it will be red on the second item not the 3rd"*

`createUserErrorForMissingSlots` was given `inputViews.get(placementIndex)`, and which index that list is keyed by
depends on the JEI category: one that lays out a full 3×3 hands back nine views including the blanks, where the
right index is the grid cell; one that declares only the slots it uses hands back as many views as there are
ingredients, where the right index is the ordinal among them. Using the placement index is correct for the first
shape and off by the number of preceding blanks for the second, which is precisely "red on the second item, not the
third".

Both numbers are recorded per missing ingredient now and the list's own length picks which to use. An
out-of-range index is dropped rather than clamped: circling the whole recipe is a worse answer than circling the
right slot and a better one than circling the wrong slot.

## 12. The manual's long chapters ran off the page — `[fixed]`

> *"AM2: success, but they overflow"*

The body was wrapped to the panel's width and then drawn from a fixed `y` with no limit at all, so a chapter longer
than seventeen lines — which is both of Phase 3's — drew through the page counter, through the buttons and off the
bottom. Chapters are paginated now: `<` and `>` step through pages first and chapters second, the counter reads
pages of the whole manual, and nothing is ever clipped or overdrawn.

## 13. The Tuner revealed nothing — `[fixed]` *(Phase 2, V8)*

> *"V8: fail, neither facaded show nor the containers"*

Left unfixed last round with a note that it could not be reproduced by reading, and it could — the mistake was one
line further on than anyone looked. `mark` placed a single particle at `pos + (0.5, 0.5, 0.5)`: the exact centre of
a solid block, where the block itself is drawn over it and no camera outside can ever see it. The gate, the flood
fill, the `FacadeStore` lookup and all three colours were correct the whole time.

Marks now sit just outside each face whose neighbour is see-through, and a fully buried block is skipped rather
than marked invisibly. Copper for wiring, green for adopted containers, yellow for facaded trims, as documented.

## 14. Re-facading a block with the same donor cost a block — `[fixed]` *(Phase 2, V5)*

> *"V5: new one drops but block changes"*

`applyFacade` set the facade first and then dropped whatever `setFacade` returned as the previous donor, with no
check that the two were the same. Applying oak planks to a trim already wearing oak planks therefore consumed one
plank from your hand and popped one back out onto the floor — a no-op that looked like a bug because it was one.
Applying the donor a block already wears is now refused before anything is consumed.

## 15. Carrying building blocks past your own network repainted it — `[fixed]`

> *"changeing color and texture should be done while using a tool, not by hand, its hard to do anything with a
> block in your hand"*

Right-clicking a Hub, a terminal, a bench or a node while holding oak planks **facaded it** instead of opening it,
because the cosmetic gesture lived on the shared base class and nothing above it claimed the click first. So a
player ferrying building materials could not use their own network, and a mis-click cost a plank and a confused
minute.

The rule is now split by whether the block has anything else to do:

- **Trims, links and resonators** keep the plain right-click. They have no competing use and they are the blocks
  you paint by the hundred; putting that behind anything would only make it worse.
- **Anything with a screen or an action** — hub, terminals, benches, nodes, monitors — does its own job on a plain
  click, and paints only with the **Tuner** in hand. It cannot happen by accident, and it is a tool rather than a
  modifier key, which is what was asked for.

Deliberately **not** the sneak modifier: sneak-right-click with a block in hand is how a player places a block
against an interactive one, and taking that would break building next to every terminal in the game.

## 16. A rack in a chest wall did not get the sword — `[fixed]` *(Phase 2, S6)*

> *"S6: success only if the rack is on a link itself, it should have block priority not cluster priority"*

Left as a design question last round, and it deserved an answer rather than a second explanation. Taken literally —
per-block priorities everywhere — it would mean rewriting every priority in the mod, because §5.5 is per-cluster
throughout. Taken as "the rack should get the sword", two thirds of it is cheap:

priorities stay per-cluster for deciding **which cluster wins**, and within the winning cluster the containers are
now offered the item **best-block-first**. `ClusterAccess.handlers` sorts by `ContainerDefaults.blockPriority`, the
same ladder `forCluster` already uses, and only when a cluster actually holds more than one kind of container — so
a plain chest wall pays nothing. A rack on the end of a chest wall now receives deposited gear, and no number
anywhere else changed.

## 17. A terminal could open on an empty grid — `[fixed, probably]`

> *"AG2: crafing terminal doesnt always find items on place, had to place a standard terminal and open it before it
> started working"*

"Doesn't always" and a workaround that should not have worked both point at a race rather than a fault, and the one
race there is here is the staggered index scan: a link whose cluster the round-robin pass has never reached has no
snapshot, and a terminal opened on it draws what the index knows, which is nothing.

A menu's first tick now primes any link on its network that has never been scanned, before it builds the snapshot it
is about to send. On a network that has been looked at once this costs a loop over a handful of longs and no reads
at all. Flagged as *probably* because the reported symptom was intermittent and this closes the only window
anybody could point at; re-test on a freshly built network.

---

## 18. `ImbueRecipe` threw, so the planner never answered anything — `[fixed]`

> *"AK3: tries to do something but fails"*, *"AK4: doesnt go after working it out"*, *"entire crafting job process
> doesnt work"*, and on being asked what that meant: **"the menu after clicking is stuck, nothing appears, nothing
> happens, i can just increase and decrease the count"**.

That description is the whole diagnosis, and it is worth reading twice: the panel opens, the title and the stepper
work, and the list never stops saying "Working it out…". A request-reply screen stuck on "waiting" means **no reply
was ever sent** — so the fault is not in the drawing and not in the planner. It is somewhere between the packet
arriving and the answer going out, on a path that ends without sending.

`VanillaRecipeIndex.build` asked every crafting recipe what it makes, like this:

```java
ItemStack result = recipe.assemble(CraftingInput.EMPTY);
```

`CraftingInput.EMPTY` is `new CraftingInput(0, 0, List.of())` — a grid of **width zero holding nothing**. 26.2's
`ImbueRecipe` answers that question like this:

```java
public ItemStack assemble(CraftingInput input) {
    ItemStack source = input.getItem(1, 1);   // items.get(1 + 1 * 0)  ->  List.of().get(1)
```

`IndexOutOfBoundsException`, out of `build`, out of `of(level)`, out of `TerminalCrafting.resolve`, out of the
craft-query packet handler — which swallows it and sends nothing. Every query, on every world, for ever.
`ImbueRecipe` extends `NormalCraftingRecipe`, so `isSpecial()` is `false` and the "special recipes are skipped"
guard does not cover it, and it ships in vanilla, so there is no world without it. `CraftingJobs.tick` calls the
same builder, so even a queued job could never have run.

**The whole of §4.6 was unreachable because of one probe with an invalid argument.** Three changes:

- **The probe grid is now built from the recipe's own `PlacementInfo`** — the first item of each ingredient, in
  the slots the recipe puts them in. Every recipe that can be crafted at all can answer that, so `ImbueRecipe`
  and `TransmuteRecipe` are now indexed properly rather than merely not crashing.
- **The call is wrapped**, and a recipe that throws is skipped with a log line. `SalvageIndex` already did exactly
  this for smithing recipes, with a comment explaining why: *"letting it throw would cost the server the whole
  index"*. The same lesson, learned twice, six files apart.
- **The query replies on every path**, including the ones that used to `return` in silence, and planning is
  wrapped so a failure is a screen that says so. The overlay also gives up waiting after three seconds and says
  "No answer came back — check the server log", because a panel that can sit on "Working it out…" for ever is a
  bug report nobody can act on. The job tick is wrapped too: an exception there is not one job's problem, it is
  the server's.

The lesson worth keeping: **a sentinel is not a valid argument.** `CraftingInput.EMPTY` exists to mean "nothing is
in the grid", not "answer questions about yourself without one" — and `Long.MIN_VALUE` in entry 1 was the same
mistake in arithmetic rather than in an API call. Both were one line, and each took out a whole phase.

---

## Not fixed, and why

**AK3 — the planner only plans items the network already holds.** *"should work with jei not just items already in
the grid"*, and that is a fair request and a feature rather than a fix: craft mode plans the item you clicked in the
grid, so an item the network holds none of cannot be clicked. Planning from a JEI entry means a second entry point
into `CraftQueryPayload` and a way to name an item the terminal is not showing. Worth doing; it is not a defect.

**AL — the whole of "running a job".** Every row is blank, and it could not have been otherwise: entry 18 means no
plan ever reached the client, so Craft was never pressable on a real plan. Nothing in AL has been tested yet.
**Run it from the top.**

**V10 — a facaded glass or leaves block draws untinted.** Unchanged from last round and still an API limit:
`BlockTintSource.color(BlockState)` receives only the state in 26.2, so our tint source cannot produce a biome
tint, and the donor's own is never consulted because the block being rendered is ours. The candidate fix — premultiply
the donor's colour into the facade's quads inside `collectParts`, which does receive the level and the position — is
render work that needs in-game iteration.

**V1 — a facaded terminal should keep its front face.** Still a design request rather than a defect, and now a
slightly harder one: `FacadeModel` delegates wholesale to the donor's model, so "the donor everywhere except the
front" means merging two models' quads rather than choosing between them. Worth deciding before it is built.

**P2 — clusters cannot be named.** Unchanged: they are named after their container type, and a player-authored name
per cluster is a feature. The Filter tab wants it most.

**N4 — the group row's numbers.** Unchanged and still not reproducible by reading. The stale-widget bug that was
swallowing clicks across the whole Hub panel is fixed, so this needs a clean re-test before it is chased further.

**U7 — dyeing mid-run splits only after a reload.** `recolour` removes and re-places the position and the component
index updates immediately, so the split should be live; last round's fix was to tell open screens that connectivity
had changed. Re-test **with `/vstorage graph` open**, which is the only way to tell "the graph did not split" from
"the screen did not say so".

**AB6–AB8, AC3–AC8, AD7, AE2–AE6, AN3 — every `cant check`.** Not results. They were unreachable because of entry
1 and should be run from the top.
