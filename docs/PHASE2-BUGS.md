# Phase 2 — what the second test round found

`docs/PHASE2-TEST-PLAN.md` run against a real world on 2026-08-20. Written up the same way as
`PHASE1-BUGS.md`: what happened, why it happened, what was changed. Fourteen entries, of which one destroyed
items and three made a whole feature unusable.

**Before anything else: three results in that plan are not valid.** Data generation was re-run at 09:36 and
10:36 while the client from 09:14 was still open, so from 09:36 onwards that session had the *new* generated
data files and the *old* compiled classes. The new blocks did not exist in its registries, which made
`minecraft:mineable/pickaxe` and `minecraft:mineable/axe` fail to load entirely:

```
Couldn't load tag minecraft:mineable/pickaxe as it is missing following references:
```

That is the whole of **U3** ("cant break the blocks again, and also cant break any blocks on the world, dont
drop and are painfully slow"), and it makes **X6**'s clean-log result and anything else about mining or drops
recorded after 09:36 unreliable. It is an artefact of regenerating data under a live client, not a bug in the
mod, and a restart clears it. Re-test U3 and X6.

---

## 1. An Armory Rack lost everything in it on unload — `[fixed]`

> *"items in armory dont survive a relog, they are gone, and the armory is empty"*

The worst bug this mod could have, and it was four missing lines. `ArmoryRackBlockEntity` extends
`BaseContainerBlockEntity` and never overrode `saveAdditional`/`loadAdditional`, on the assumption that a base
class called *Container*BlockEntity saves the container. **It does not.** Its own `saveAdditional` writes the
lock code and the custom name and stops; every vanilla container that extends it — `ChestBlockEntity`,
`BarrelBlockEntity`, all of them — writes its items itself:

```java
protected void saveAdditional(ValueOutput output) {
    super.saveAdditional(output);
    if (!this.trySaveLootTable(output)) {
        ContainerHelper.saveAllItems(output, this.items);
    }
}
```

The rack now does the same. **This is the lesson to carry forward: a Minecraft base class named after a thing
does not necessarily persist that thing.** Nothing about the failure is visible until a chunk unloads, which is
why a test plan needs a "reload the world" row against every block that holds items — S8 checked that breaking
the rack dropped its contents and passed, because breaking it never went through serialization.

## 2. The rack's filter applied to routing but not to the player — `[fixed]`

> *"S3: Try to put in cobblestone — failed"*, *"S4: shulker box or bundle — failed"*, and
> *"doesnt accept blocks when used via terminal but by hand it accepts them"*

`ArmoryRackBlockEntity.canPlaceItem` was correct and was being asked by exactly one of the two ways in.
**`Slot#mayPlace` returns `true` and never consults `Container#canPlaceItem`:**

```java
public boolean mayPlace(ItemStack itemStack) {
    return true;
}
```

So the rack opened as a `ChestMenu.sixRows` accepted anything by hand, while routing — which goes through the
item capability, which does honour the filter — refused blocks. One rule, two answers, and the reporter found
both halves and correctly identified them as one bug.

The rack now has its own `ArmoryRackMenu` whose slots ask `ArmoryRackBlockEntity.accepts`, and an
`ArmoryRackScreen` drawn from the same `VSPanel` helpers as every other screen. The comment in
`ArmoryRackBlockEntity.accepts` claimed "every way in goes through here"; it is now true.

## 3. The Filter tab died after a few tab switches — `[fixed]`

> *"was working but after some testing it stopped, now nothing is clickable on filter page and cant even change
> the filter type"*, and *"filter screen add #tag ... stays after switchung tab"*

`HubScreen.select` built a **new** `EditBox` and called `addRenderableWidget` on it every single time a tab was
clicked, leaving every previous one in the widget list — visible, full-width, and on top. `updateButtonVisibility`
only ever hid the newest. After a handful of tab switches the panel was covered in invisible-but-live text
fields eating every click, which is precisely "nothing is clickable and I can't even change the filter type".
The stale box also explains the entry field bleeding onto other tabs.

There is now exactly one box, built in `init()`, and switching tab clears and hides it. The general shape of the
mistake is worth remembering: **`addRenderableWidget` from anything other than `init()` needs a reason**, and
"the tab changed" is not one.

## 4. A cluster that refused everything stranded the items — `[fixed]`

> *"deposit breaks when armory is a network (priority over chests, doesnt go back to the chest if cant input)"*

The insert algorithm allocates greedily: the highest-priority cluster with room is given as much as it can take,
and once the request is met **no other cluster gets a step at all**. An Armory Rack ships at +25/+25, so it wins
the allocation, and then declines the cobblestone — leaving a rejection while a chest two blocks away had room.
`NetworkRouter`'s own javadoc promised the opposite ("the shortfall from one step is carried into the next"),
which was true across steps and irrelevant when there was only one.

`NetworkRouter.insert` now plans, moves, and — if any cluster took less than it was offered — re-plans without
that cluster and tries again, up to three rounds. Bounded on purpose: each round drops at least one cluster, and
the cap stops a container that lies about its capacity from turning one deposit into a walk of the network.

## 5. The Storage Monitor's assign gesture could never fire — `[fixed]`

> *"fail, normmal right clicking eats the item and doesnt change anything sneak-right-clicking just doesnt do
> anything"*

Both halves were the same cause. The "eats the item" half was the deposit gesture working exactly as designed
(T5) — the item went into the network. The sneak half never ran, because vanilla decides:

```java
boolean suppressUsingBlock = (player.isSecondaryUseActive() && haveSomethingInOurHands)
        && !(mainHand.doesSneakBypassUse(...) && offHand.doesSneakBypassUse(...));
```

Sneaking with an item in hand means the block's `useItemOn` **is not called**. The documented gesture —
sneak-right-click with an item to assign — was unreachable for every ordinary item, and the opt-out vanilla
offers (`doesSneakBypassUse`) belongs to the item, which is somebody else's iron ingot.

Handled now from `PlayerInteractEvent.RightClickBlock`, which fires *before* that suppression is computed. The
gesture is unchanged; it simply happens somewhere it can. The block's own sneak branch is kept, so an item that
does bypass the sneak rule gets the same behaviour rather than a deposit.

## 6. Sneak-scrolling an Armory Rack did nothing — `[fixed]`

> *"S9: Sneak-scroll a placed rack — fail"*

`ArmoryRackBlock extends Block`, deliberately: a rack works as a gear cabinet with no network at all (§4.13), so
it is not a `NetworkNodeBlock`. Both halves of the variant-cycle gesture gated on
`instanceof NetworkNodeBlock`, which excluded the one block whose wood a player is most likely to want to
change. Both now gate on `state.hasProperty(NetworkNodeBlock.VARIANT)` — the property, which is what the gesture
is actually about, and which any future block gets for free by carrying it.

## 7. Right-clicking a trim with a chest in hand ate the chest — `[fixed]`

> *"clicking any of this mods blocks with armory in hand tries to place and breaks the armory, and chests so
> possibly containers"*

Camouflage (§8) accepted any `BlockItem` that was not one of ours as a donor, and the rack is not one of ours
(see 6). So holding a rack — or a chest, or a shulker box — and right-clicking a trim consumed it to paint a
wall. Technically the documented behaviour; in practice a container is the block a player is most likely to be
carrying when they click a trim by accident, and losing a full shulker box that way would be unforgivable.

Donors must now have no block entity. A facade is a picture, and a block that holds contents is not one. Glass,
leaves and grass — the interesting cases in V10 — are unaffected.

## 8. Deleting a group silently renumbered its members — `[fixed]`

> *"N8: success, but priority sometimes resets to 5,5 dont realyl know why"*

A cluster that follows a group uses the group's settings live (`NetworkSettings.effectiveFor` returns the
template). `deleteGroup` cleared the membership and left each member's own stored record untouched — so a
cluster released from a group reverted to whatever it happened to hold *before* it joined, which for a row that
had been drag-reordered was the ladder's 5-per-step numbering. §6 tab 5 says members are "released — they keep
working"; keeping working means keeping the numbers they were working with.

Deleting a group now bakes the group's values into each member on the way out, keeping each member's own filter.
Nothing visibly changes when a group is deleted, which is the whole point.

## 9. The pin marker was drawn and then painted over — `[fixed]`

> *"R14: success, amber corner doesnt appear but doesnt deposit"*

An exemplary bug report: the behaviour was right and the pixel that says so was missing. `drawPins` was called
from `extractBackground` — *before* the slot sprites and long before the items — so every mark was covered
twice. Moved to the tooltip pass, which runs above everything, and placed before that method's early returns so
a pin mark does not vanish because a dialog is open.

## 10. "New home" on a chest that visibly held the item — `[fixed, as an explanation]`

> *"M3: still doesnt prioritize chest with said items, it says new home on a chest with it in"*

Not a routing bug, and worth being careful about: if that chest's stacks *of that item* are full, there is
nothing to top up, and the chest won pass 2 on its free slot. The router was right and the Flow tab's wording
made it look wrong — which is a real defect in a screen whose entire job is to explain a decision.

There is now a third winning verdict: **"New home — holds it, but those stacks are full"**. Same decision, said
in a way that does not read as the top-up pass failing.

## 11. Flow always reasoned about a full stack — `[fixed]`

> *"M3: they show the ammount untill full stack not where all would go"*

`RoutingExplainer.defaultAmount` returned the item's maximum stack size, so clicking three iron ingots asked
"where would 64 iron ingots go?". The query now carries the clicked stack's count and the server clamps it
(1 to a shulker's worth — the number arrives from a client packet, and simulating a routing run for two billion
items would be a denial of service written in one integer). Flipping the direction keeps the amount, so the two
answers describe the same delivery.

## 12. The resize outline described the whole window — `[fixed]`

> *"Q2: success, but shows the entire inventory size not the terminal size"*

The outline was technically the panel's future size, and it read as "your inventory is about to resize", which
cannot happen. It now outlines the grid, which is what the drag is choosing.

## 13. The Priority tab never showed which cluster was picked — `[fixed]`

> *"in priority tab if you click a cluster it doesnt have a way to show its selected"*

Clicking a row set `inspected` — which the Filter tab then acts on — and drew nothing. Multi-select had a blue
fill and dragging had a white outline; the single pick had neither. It now gets a copper outline, so it reads as
picked rather than as dragged.

## 14. The grid's tooltip was ours instead of the item's — `[fixed]`

> *"R9: success, but actually item tooltips are needed to improve that, not just the nam and count, and for ALL
> items"*

The terminal's grid is not made of slots (§10 forbids it), so none of an item's own tooltip arrives for free —
no enchantments, no durability, no lore. R9 asks to withdraw "that pickaxe, not a pickaxe", and that is only
possible if the grid can say which pickaxe it is. The tooltip is now the item's own, with the network's counts,
reserve and offline share underneath.

---

## Not fixed, and why

**V8 — the Tuner reveals nothing.** Could not be reproduced by reading. `VSReveal` is client-side and derived,
the gate and the flood fill both look correct, and V1–V4 passing means `FacadeStore` has the data the yellow
particles need. Needs an in-game re-test with a note on which of the three colours appear: copper on plain
wiring, green on adopted containers, yellow on facaded trims. If copper appears and the other two do not, the
fault is in `FacadeStore` lookup and `isContainer`; if none appear, it is the particle call or the interval.

**V10 — a facaded glass or leaves block draws untinted.** A real limitation with an API reason.
`BlockTintSource.color(BlockState)` in 26.2 receives only the state — no level, no position — so our tint source
cannot produce a biome tint, and the donor's own tint source is never consulted because the block being rendered
is ours. The candidate fix is to pre-multiply the donor's colour into the facade model's quads inside
`collectParts`, which *does* receive the level and the position (see §S2 of the resolved spikes). That is render
work needing in-game iteration and is not a two-line change.

**S6 — the rack's priority is the cluster's, not the block's.** Working as specified and arguably specified
wrong. §5.5 is per-cluster throughout, and `ContainerDefaults.forCluster` takes the highest priority among a
cluster's members — so one rack against a chest wall lifts the whole wall to +25. The reporter's instinct ("it
should have block priority not cluster priority") is a genuine design question about §5.4/§5.5 rather than a
defect, and changing it touches every priority in the mod. Left for a decision.

**P2 — clusters cannot be named.** Correct: they are named after their container type. A player-authored name
per cluster is a feature, not a fix, and the Filter tab wants it most.

**N4 — the group row's numbers.** Could not be reproduced by reading: a mode edit bumps the index version, the
hub's resend signature includes it, and the row draws straight from the synced list. The "uniform for all" half
is probably true and by design — every new group starts from the same defaults, so they all read the same until
edited. Needs a re-test now that the Filter tab's stale widgets are gone, since those were swallowing clicks
across the whole panel.

**U7 — dyeing mid-run splits only after a reload.** `recolour` removes and re-places the position, and the
component index is updated immediately rather than at flush, so the split should be live. What it did *not* do
was tell any open screen that connectivity had changed, so a Hub or terminal showing the old network would keep
showing it. That is now fixed (the index version is bumped), and it may well have been the whole of it — but the
report says the split itself did not happen, so **re-test with `/vstorage graph` open** to tell "the graph did
not split" apart from "the screen did not say so".

**V1, V5 — facade behaviour after a block update, and which donor pops out.** Both reports are ambiguous about
what was seen. V1's second half ("functional blocks like hubs, terminals should still have the visual, only
texture behind it changes") is a design request rather than a bug: a facaded terminal currently disappears into
the wall completely, and keeping its front face readable is a reasonable rule that §8 does not state. Worth
deciding before it is implemented.
