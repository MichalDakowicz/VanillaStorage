# Round 5 — the UI Lab, implemented

The design lab (`docs/dev/ui/mockup.html`, published as *Vanilla Storage UI Lab*) is thirteen pages of proposed
screens with a **kept / changed / questions** note under each. This is the write-up of building it: what landed,
what was decided differently and why, the two questions it could not answer for itself — both since answered and
built — and the two things that are still deliberately not built.

The headline idea is not a re-skin. A screen is **several detached tiles rather than one slab**, in vanilla's own
greys — the borrowed thing is the layout, not the palette.

---

## What landed

### Terminals (§7, §4.5)

| Change | Note |
| --- | --- |
| Detached tiles | The mod's card, the inventory card, the icon rail, the scrollbar's card and the workstation tiles each carry their own frame |
| Two cards, not one | One panel meant one width governed both halves: a nine-wide grid gave the inventory a strip with 14 px of nothing in it, a sixteen-wide grid 140 |
| Icon rail | Help, sort, craft mode, Workstations, quick deposit — all five already existed and were crowded into the top row |
| Scrollbar outside the well | So the grid's well contains exactly the grid |
| Workstation tiles | Up to four, under the scrollbar. The rail's W tile still opens the full list |
| Keep list moved | Into the Inventory card's header, beside the items it protects |
| Status strip | "n of m item types", plus chips for filtered / unreachable / bench found |
| Crafting section | Its own header and well, the long arrow, and **Refill** beside Clear |
| Taller by default | 8 × 9, clamped to what the window can actually show |

**Refill is new behaviour, not just a button** (§4.5). It tops every *occupied* grid slot up to a full stack from
the network. A recipe laid out one item per slot crafts exactly once, and dragging each ingredient in by hand was
the only way to shift-craft it forty times.

**The default grid is deliberately taller than vanilla guarantees.** Eight rows is 292 pixels of composition and
vanilla only promises 240. What makes that safe rather than a trap is `TerminalGeometry.rowsThatFit`: the screen
measures the window on open and asks for the tallest grid that fits, because the resize grip sits at the grid's
corner and an over-tall terminal would put it below the mouse's reach. It only ever shrinks — growing back on a
window resize would overwrite a size the player chose by hand.

The cost, recorded in `TerminalGeometryTest` so a future trim shows up as the number going back up: the tiled
layout is 14 pixels taller than the old one, so 1080p at the GUI scale Minecraft picks lands on **6 rows**
instead of 7, and a Crafting Terminal lands on the **3-row floor** because its section now has a frame.

### The network item picker (§6, §9.3) — the lab's one wholly new page

A dropdown under the entry box in all four places a filter is written: the Hub's Filter and Reserves tabs, an
automation node, and the Salvage Bench's Automation tab. It lists what *this network* holds, filtered by §7's own
search vocabulary, most-held first; rows carry the count and name the part that is offline. An empty list says
which kind of empty it is — nothing matched, or this block is not on a network.

One request per opening, never a subscription (§10). The server half shipped in round 4 and had never been used.

The Salvage Bench's Automation tab gained a search box with it: the picker without one lists the network by
count, which on any real network is four thousand cobblestone before the first pickaxe.

### The Hub (§6)

Two cards. Two-line ladder rows — container count, item types and slot fill were a tooltip, which is the wrong
place for anything a list exists to compare. Diagnostics opens with three figures and bars against §10's budget
rather than burying scan cost as the first of fourteen identical rows.

### Nodes (§4.7)

Per-row **Keep n** on a Stock Node, with the header's amount as the default every row starts at. And the node's
rate — "8 items every 0.4s" — in its title row, because both numbers are server config and "why is this node
slow" was a question only the server's config file could answer.

### Benches, rack, card, manual

- **Armory Rack**: how full it is in slots, and a line saying what it takes. A rack refuses cobblestone silently.
- **Artisan Bench**: chip + sentence rows in a well, and a queue line — a bench with six jobs running looked
  exactly like an idle one on the one screen a player opens to ask.
- **Config Card**: each slot says what it holds (entries, redstone mode) with a detail well under the grid.
- **Storage Manual**: a two-pane book — the chapter list beside the page, and a footer naming where you came in.

---

## Decided differently, and why

**The rail is five tiles, not seven.** The lab asks "which two would you cut". A *settings* tile would open three
client-config options with no screen of ours to open them in, and a *jobs* tile duplicates craft mode, which
already opens the planner by clicking the item you want. Both are the tiles with nothing behind them.

**Salvage refusals stay beside the button, not in the Outcome pane.** Half the bullet is right and is done: a
refusal is drawn in danger colour now, on the queue row it belongs to. Moving the *summary* lines back into the
outcome pane would be a straight reversal of a fix this screen already carries — they used to live there, stacked
under the totals and cut off by whichever ran out of room first. They are a summary of the queue rather than a
yield, and beside the button is where the player is about to look.

**Per-row Keep is a spec change and §4.7 has been updated.** The lab flags it as a question ("worth it, or is one
amount the simpler promise?"). It is worth it: "keep 64 torches and 16 diamonds here" is one Stock Node in every
player's head and was two in the mod. The single amount survives as the default, the list is optional and empty
by default, and a node or Config Card written before this reads back as every row on the single amount — which
is what it did.

---

## The two questions, answered — and what they turned into

Both blockers on this round were mine to raise and not mine to decide. They came back answered, and this is what
was built from the answers.

### The Face screen (§8.3) — built

**Q1, how it opens: *"shift scroll to change mode from recolor to facade to change face"*.**

So the brush has a **mode**, cycled by sneak-scroll: *Wear a block* → *Recolour* → *Faces*. This is the better
shape than the fifth click I could not find a slot for, and for a reason worth writing down: the brush's clicks
were all spoken for, but its *wheel* was not, and the wheel is a gesture this mod's players have already been
taught — §4.12's Config Card cycles its slots with it, and §8.2's frame materials used it before they were
removed. The mode is on the brush's tooltip and on the actionbar as you turn it, so it stays a thing you can see
rather than a thing to be told, which was the whole argument for the other-hand rule in the first place.

The other hand still supplies the material. What changed for somebody who never touches the wheel is that the
brush now says what it wanted instead of guessing: a dye in hand while the wheel is on *Wear a block* is a
sentence, not a spent dye.

**The empty-hand face toggle is gone, and it is the one real loss in the round.** Clicking the face you meant was
one click and it is now two. What it buys is a screen that can show all six faces at once — which the gesture
never could — and the only place the copy-from scopes could have lived. Test-plan row 126 was rewritten to match;
it had never been run, so no recorded result was disturbed, and rows 122 and 124 gained the mode they now need.

**Q2, the network scope: *"repaints only vstorage blocks, is undoable"*.**

Undoable it is. One step deep, faces only, and **not saved** — it survives the screen closing and a walk across
the base, not a server restart. A copy of more than 4096 blocks paints but records nothing and says so, because
an undo that silently restores half of a paint is worse than one that admits it cannot.

"Only vstorage blocks" falls out of the scope rule rather than needing a check of its own: every scope is *blocks
of the same kind as the one you opened the screen on*, and that block is one of ours or the screen would not have
opened.

The screen itself is the lab's page: a **net of the cube** with the back face on a row of its own, the three
copy-from scopes, an undo, a strip, and a line saying what the block is wearing.

### Decided differently inside that answer

**A copy carries faces and nothing else — not the facade, not the dye.** The lab's page says "copy this block's
faces, facade and dye". Two things stop it, and either alone would:

- A facade costs the donor block and a dye costs the dye. A copy that carried them would be a button that
  quietly spends a hundred items out of your pack, or refuses because it cannot — and its *undo* would have to
  charge the same items back, or duplicate them. That is a lot of failure modes for a cosmetics gesture.
- A dye is not purely cosmetic. Under `colorSegregation` it is wiring (§3.2), so a copy that carried it could
  split a network in half from a screen about appearance. That is a trap, not a feature.

So the facade and the dye stay one-block gestures where the price is visible one block at a time, and the copy
carries the one edit that is free and cannot rewire anything. §8.3 has been updated to say so.

**Multi-sided is not built rather than built-and-honest.** The lab argues for a toggle that says what it is
waiting for. §8.1 bakes the overlay on the faces a block is designed with, so "draw it on every face" needs a
second model; a control that toggles and does nothing is clutter on a screen whose whole job is to be readable at
a glance. It is `R5.7` in the task list and a paragraph in §8.3 so it cannot be mistaken for an oversight.

**Unloaded blocks are skipped, not loaded.** Reading a block's state is what says what its *default* face mask is,
so a copy across a large network would otherwise force in every chunk it touched — §10's rule is that nothing
here is ever the reason a server stalls. The message names how many blocks actually changed.

### A bug found on the way: sneak-scroll had stopped existing

Wiring the wheel up meant restoring `VSClientInput.onMouseScroll`, and it turned out there was nothing to restore
it *beside*: the whole listener was deleted in "Remove the fifteen frame materials", and the Config Card's slot
cycling went with it. §4.12 documents that gesture in two places and it had not worked for two rounds. Nobody
noticed because the feature it was deleted *for* was also gone, so there was no symptom to report — the class
javadoc even still explained why the Config Card was welcome to the gesture.

It is back, and test-plan row 202 says to check it rather than assume it.

### Armour and offhand slots on a terminal (§7) — built

*"do it"*. Five slots — helmet, chestplate, leggings, boots, offhand — in a narrow card under the icon rail.
Vanilla's own `ArmorSlot`, so the boots slot still refuses a helmet, Curse of Binding still holds, and the equip
sound still plays.

**One well of five rather than the lab's two flanking cards**, and the reason is arithmetic rather than taste.
The right-hand column is already occupied by the scrollbar's card and the workstation tiles, so an "Off" card
there would sit on top of them. Folded into the left column, the five slots come to exactly 100 pixels against
the inventory card's 101 — so the composition's height, and therefore `TerminalGeometry.rowsThatFit`, is
completely unchanged. A header line or a second well for the offhand would have cost the item grid a row at 1080p,
which is a bad trade for three pixels of separation when vanilla's empty-slot outlines already say which slot is
which. `TerminalGeometryTest` pins it, so a future change that costs that row fails a test rather than being
noticed in a screenshot.

The left column is now as wide as the wider of its two tiles, with the rail's tiles pushed to its right-hand edge
— so the rail still sits exactly three pixels from the mod's card the way it did when it was alone in there. The
whole composition is ten pixels wider.

It behaves like every other slot on the screen: shift-click deposits into the network, shift-right-click pins,
and the keep list's **A** and **O** letters protect the five from quick deposit exactly as they always did — that
part needed no code at all, because `KeepList.keepsSlot` has understood armour and offhand slots since §7 was
built.

## Still not built

### The Sophisticated backpack strip (§9.1)

*"do as it is now."* The three-icon row stays. It is the only lab bullet whose cost is entirely inside somebody
else's GUI framework, and the current row already fits at every width the strip can be.

### Multi-sided overlays (§8.1)

Above, and `R5.7`.

## Testing

Rows **161–213** in `docs/TEST-PLAN.md` — the Terminal and Hub sections for the screens, and lane 4's Appearance
table for the brush and the face screen. Everything in this round is layout, gestures and timing, which is where
almost every real bug in this project has actually been found.

What the unit tests can carry, they do: `TerminalGeometryTest` proves `rowsThatFit` is the true inverse of
`height` and now also that the equipment card cannot silently cost the grid a row, and `PaintScopeTest` pins the
"everything touching" flood fill — a capped fill has exactly the failure modes a person in a world cannot see,
since painting one block too few in a wall of a hundred looks like success from inside the game.

Three rows to be deliberate about:

- **202** — sneak-scroll with a Config Card. This is the regression above; it needs checking rather than assuming.
- **207** — face edits survive a world reload, *and* putting every face back leaves nothing behind. The second
  half is the one that catches a paint map that has stopped pruning itself.
- **209** — the network copy and its undo. It is the row the whole undo mechanism exists for.
