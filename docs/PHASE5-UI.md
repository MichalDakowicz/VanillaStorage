# Round 5 — the UI Lab, implemented

The design lab (`docs/dev/ui/mockup.html`, published as *Vanilla Storage UI Lab*) is thirteen pages of proposed
screens with a **kept / changed / questions** note under each. This is the write-up of building it: what landed,
what was decided differently and why, and what is not built and needs a decision before it can be.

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

## Not built, and what it needs

### The Face screen (§8.3) — **needs a decision**

The lab's `faces` page is a screen that does not exist: the Paint Brush is a gesture set with no UI at all. Two
things have to be decided before it can be built, and neither is mine to decide:

1. **How it opens.** The brush's gestures are all taken — brush plus a block facades, plus a dye recolours, empty
   hand toggles the clicked face, sneak strips. A face screen needs a gesture on a block, and inventing one risks
   colliding with the set that shipped and was tested in round 4.
2. **What "every block of this kind on the network" does.** The lab's own question: it could repaint a hundred
   blocks. Confirm first, or make it undoable? That is a data-loss question, not a layout one.

The other two copy-from scopes (the next block clicked, every touching block of this kind) are safe and can be
built as soon as (1) is answered.

### The Sophisticated backpack strip (§9.1)

The bullet is "the strip's two actions become one wide button and one icon". The strip's controls are
`SophisticatedCore`'s own `ButtonBase`/`IconButton`, and a labelled wide button means a different control from a
third-party GUI framework. Per the working notes, that means reading their source rather than guessing at it —
and the current three-icon row already fits at every width the strip can be, because the panel has a floor. It is
the smallest bullet in the lab and the only one whose cost is entirely in somebody else's code.

### Armour and offhand slots on a terminal

The lab's inventory block draws Worn and Off cards flanking the nine columns. That is not in any page's
*changed* list, and it is not a layout change: it would let a player swap armour from a terminal, which is a new
capability rather than a new arrangement of an old one.

---

## Testing

Rows **161–193** in `docs/TEST-PLAN.md`, in the Terminal and Hub sections. Everything in this round is layout,
gestures and timing, which is where almost every real bug in this project has actually been found — the unit
tests can only prove that `rowsThatFit` is the true inverse of `height`, and they do.
