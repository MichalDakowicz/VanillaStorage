# Every block and item: recipe grid, legend, textures

One page for the two jobs it exists for: **rebalancing the recipes** and **drawing the art**. Every
entry below carries its own 3×3 grid and its own legend, so nothing has to be looked up elsewhere.
Generated from `src/generated/server/data/vstorage/recipe/`, `registry/VSBlocks.java`,
`registry/VSItems.java`, `data/VSModels.java` and `docs/TEXTURES.md` — if it disagrees with those, it is
out of date.

| | |
| --- | --- |
| **Registered** | 23 blocks, 13 items — 36 things |
| **Recipes** | 51 files: 42 crafting, 9 `vstorage:uncraft` |
| **Textures** | 30 files: 1 base coat, 16 role overlays, 13 item sprites |
| **Block-item icons** | none needed — every block item uses its own block model |

Grids read left to right, top to bottom. A blank cell is an empty slot. **Shapeless recipes are drawn
in a grid too**, filled from the top left, and labelled as shapeless — the positions mean nothing there.

### Find a thing

| | |
| --- | --- |
| **Core** | [Storage Chip](#storage-chip) · [Storage Trim](#storage-trim) · [Storage Link](#storage-link) · [Network Hub](#network-hub) |
| **Terminals, benches** | [Storage Terminal](#storage-terminal) · [Crafting Terminal](#crafting-terminal) · [Artisan Bench](#artisan-bench) · [Salvage Bench](#salvage-bench) |
| **Wireless** | [Resonator](#resonator) · [Beacon Uplink](#beacon-uplink) · [Echo Anchor](#echo-anchor) |
| **Fixtures** | [Tool Link](#tool-link) · [Storage Monitor](#storage-monitor) · [Armory Rack](#armory-rack) · [Backpack Dock](#backpack-dock) |
| **Nodes** | [Import Node](#import-node) · [Export Node](#export-node) · [Stock Node](#stock-node) |
| **Cables** | [Cable](#cable) · [Link Cable](#link-cable) · [Tool Cable](#tool-cable) · [Import Cable](#import-cable) · [Export Cable](#export-cable) · [Stock Cable](#stock-cable) |
| **Tools** | [Tuner](#tuner) · [Paint Brush](#paint-brush) · [Storage Manual](#storage-manual) · [Config Card](#config-card) |
| **Wireless items** | [Wireless Terminal](#wireless-terminal) · [Wireless Crafting Terminal](#wireless-crafting-terminal) |
| **Upgrades** | [Sub-recipe](#sub-recipe-upgrade) · [Substitution](#substitution-upgrade) · [Speed](#speed-upgrade) · [Bulk](#bulk-upgrade) · [Workstation](#workstation-upgrade) |
| **Compat** | [Backpack Terminal Upgrade](#backpack-terminal-upgrade) |
| **Analysis** | [§5 spec drift](#5-where-the-recipes-and-the-spec-disagree) · [§6 cost sorted](#6-cost-sorted-cheapest-first) · [§7 texture worklist](#7-texture-worklist) |

---

## 1. The one shared component

### Storage Chip

> The single gate the whole mod is priced in. **21 of the 42 crafting recipes take at least one**, so this recipe is the master dial: change it and the entire curve moves with it.

| | |
| --- | --- |
| **Stack** | 64 |
| **Texture** | `item/storage_chip.png` |
| **Art** | drawn |
| **Used by** | 21 recipes — every block except Storage Trim, Armory Rack and the six cables |

**Shapeless** · `recipe/storage_chip.json`

```text
┌───────────────┬───────────────┬───────────────┐
│   Amethyst    │    Copper     │   Redstone    │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Amethyst | `minecraft:amethyst_shard` | 1 |
| Copper | `minecraft:copper_ingot` | 1 |
| Redstone | `minecraft:redstone` | 1 |

Three different vanilla lines in one item: amethyst (a geode), copper (surface ore), redstone (depth). That is deliberate — it means no single branch of early progression gets you a network on its own.

---

## 2. Blocks

### 2.1 Network core — the three you cannot skip

#### Storage Trim

> §3.2 — the wiring. Placed by the hundred, so it is the cheapest thing in the mod and a plain full cube to compute.

| | |
| --- | --- |
| **Chips** | 0 |
| **Model** | `vs_cube` — full cube |
| **Overlay** | _none_ |
| **Textures** | `block/base.png` (tinted) |
| **Slim form** | **Cable** (§2.6) |

**Shaped** · yields **8** · `recipe/storage_trim.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Copper     │    Copper     │    Copper     │
├───────────────┼───────────────┼───────────────┤
│    Copper     │   Redstone    │    Copper     │
├───────────────┼───────────────┼───────────────┤
│    Copper     │  Iron Nugget  │               │
└───────────────┴───────────────┴───────────────┘
```

| Legend | Item | × |
| --- | --- | --- |
| Copper | `minecraft:copper_ingot` | 6 |
| Redstone | `minecraft:redstone` | 1 |
| Iron Nugget | `minecraft:iron_nugget` | 1 |

Eight per craft is what makes a wall of it affordable. It is also the block a facade reads best on, because it has no overlay of its own to compete with the donor.

---

#### Storage Link

> §4.2 — one per cluster; adopts the whole touching mass of chests and barrels it is placed against.

| | |
| --- | --- |
| **Chips** | 1 |
| **Model** | `vs_cube_faced_all` — full cube |
| **Overlay** | `overlay/link.png`, **all six faces** |
| **Textures** | `block/base.png` (tinted) + `overlay/link.png` |
| **Slim form** | **Link Cable** (§2.6) |

**Shapeless** · `recipe/storage_link.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Copper Block  │ Storage Chip  │     Iron      │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Copper Block | `minecraft:copper_block` | 1 |
| Storage Chip | `vstorage:storage_chip` | 1 |
| Iron | `minecraft:iron_ingot` | 1 |

`overlay/link.png` is the thinnest overlay in the set at 14% coverage — nearly all base coat, which is right for a block that is mostly wiring.

---

#### Network Hub

> §4.1 — the anchor, and the only configuration surface. Exactly one per network.

| | |
| --- | --- |
| **Chips** | **2** |
| **Model** | `vs_cube_faced_all` — full cube |
| **Overlay** | `overlay/hub.png`, **all six faces** |
| **Textures** | `block/base.png` (tinted) + `overlay/hub.png` |
| **Slim form** | none — you stand at it |

**Shapeless** · `recipe/network_hub.json`

```text
┌───────────────┬───────────────┬───────────────┐
│  Iron Block   │ Storage Chip  │ Storage Chip  │
├───────────────┼───────────────┼───────────────┤
│ Redstone Blk  │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Iron Block | `minecraft:iron_block` | 1 |
| Storage Chip | `vstorage:storage_chip` | 2 |
| Redstone Blk | `minecraft:redstone_block` | 1 |

The second-dearest block by chips and the real gate on the whole mod: nothing else works until one exists.

---

### 2.2 Terminals and benches — the four that share a base coat

#### Storage Terminal

> §4.4 — the block you actually use the network from.

| | |
| --- | --- |
| **Chips** | 1 |
| **Model** | `vs_cube_faced` — full cube, oriented |
| **Overlay** | `overlay/terminal.png`, **front only** |
| **Textures** | `block/base.png` (tinted) + `overlay/terminal.png` |
| **Slim form** | none — you stand at it |

**Shaped** · `recipe/storage_terminal.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Planks     │     Chest     │    Planks     │
├───────────────┼───────────────┼───────────────┤
│    Planks     │ Storage Chip  │    Planks     │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

| Legend | Item | × |
| --- | --- | --- |
| Planks | `#minecraft:planks` | 4 |
| Chest | `minecraft:chest` | 1 |
| Storage Chip | `vstorage:storage_chip` | 1 |

---

#### Crafting Terminal

> §4.5 — the terminal with a 3×3 under it.

| | |
| --- | --- |
| **Chips** | 1 (inherited) |
| **Model** | `vs_cube_faced` — full cube, oriented |
| **Overlay** | `overlay/crafting.png`, **front only** |
| **Textures** | `block/base.png` (tinted) + `overlay/crafting.png` |
| **Slim form** | none |

**Shapeless** · `recipe/crafting_terminal.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Storage Term. │ Crafting Tbl  │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Storage Term. | `vstorage:storage_terminal` | 1 |
| Crafting Tbl | `minecraft:crafting_table` | 1 |

Since §8.2 dropped the fifteen wood variants this is exactly what §12 always claimed — a terminal and a crafting table, having lost the extra plank it only needed to tell cherry from oak.

---

#### Artisan Bench

> §4.6 — the block that lets a network craft, and the four slots that decide how cleverly.

| | |
| --- | --- |
| **Chips** | **3** (1 inherited + 2) |
| **Model** | `vs_cube_faced` — full cube, oriented |
| **Overlay** | `overlay/bench.png`, **front only** |
| **Textures** | `block/base.png` (tinted) + `overlay/bench.png` |
| **Slim form** | none |

**Shapeless** · `recipe/artisan_bench.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Craft. Term.  │  Iron Block   │ Storage Chip  │
├───────────────┼───────────────┼───────────────┤
│ Storage Chip  │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Craft. Term. | `vstorage:crafting_terminal` | 1 |
| Iron Block | `minecraft:iron_block` | 1 |
| Storage Chip | `vstorage:storage_chip` | 2 |

**The most expensive block in the mod by chips.** Its four upgrade slots take the five items in §3.3.

---

#### Salvage Bench

> §4.14 — get something back from worn-out gear, deliberately lossy.

| | |
| --- | --- |
| **Chips** | 1 |
| **Model** | `vs_cube_faced` — full cube, oriented |
| **Overlay** | `overlay/salvage.png`, **front only** |
| **Textures** | `block/base.png` (tinted) + `overlay/salvage.png` |
| **Slim form** | none |

**Shapeless** · `recipe/salvage_bench.json`

```text
┌───────────────┬───────────────┬───────────────┐
│  Iron Block   │  Grindstone   │ Storage Chip  │
├───────────────┼───────────────┼───────────────┤
│     Iron      │     Iron      │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Iron Block | `minecraft:iron_block` | 1 |
| Grindstone | `minecraft:grindstone` | 1 |
| Storage Chip | `vstorage:storage_chip` | 1 |
| Iron | `minecraft:iron_ingot` | 2 |

**Condition:** `vstorage:salvage_enabled` — the recipe does not load without it.

The one block a server can switch off entirely. When `salvageBench.enabled` is false the recipe stops loading, so nobody crafts a block that does nothing.

---

### 2.3 Wireless tier — the amethyst family

#### Resonator

> §4.11 — local wireless range, 32 blocks of it.

| | |
| --- | --- |
| **Chips** | 1 |
| **Model** | `vs_cube_faced_all` — full cube |
| **Overlay** | `overlay/resonator.png`, **all six faces** |
| **Textures** | `block/base.png` (tinted) + `overlay/resonator.png` |
| **Slim form** | none |

**Shapeless** · `recipe/resonator.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Amethyst Blk  │    Copper     │    Copper     │
├───────────────┼───────────────┼───────────────┤
│    Copper     │    Copper     │ Storage Chip  │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Amethyst Blk | `minecraft:amethyst_block` | 1 |
| Copper | `minecraft:copper_ingot` | 4 |
| Storage Chip | `vstorage:storage_chip` | 1 |

No front face on purpose: its range is a sphere, so a front would be pointing at one of six equally wrong answers.

---

#### Beacon Uplink

> §4.11 — whole-dimension range, for as long as its beacon stands.

| | |
| --- | --- |
| **Chips** | 1 (inherited) |
| **Model** | `vs_cube_faced_all` — full cube |
| **Overlay** | `overlay/uplink.png`, **all six faces** |
| **Textures** | `block/base.png` (tinted) + `overlay/uplink.png` |
| **Slim form** | none |

**Shapeless** · `recipe/beacon_uplink.json`

```text
┌───────────────┬───────────────┬───────────────┐
│   Resonator   │ Diamond Block │ Amethyst Blk  │
├───────────────┼───────────────┼───────────────┤
│ Amethyst Blk  │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Resonator | `vstorage:resonator` | 1 |
| Diamond Block | `minecraft:diamond_block` | 1 |
| Amethyst Blk | `minecraft:amethyst_block` | 2 |

**The recipe is the cheap half.** It also needs a working beacon beside it — 164 mineral blocks — which no recipe expresses and which is the actual tier gate.

---

#### Echo Anchor

> §4.11 — across dimensions, which is why it is made of the deep dark.

| | |
| --- | --- |
| **Chips** | 1 |
| **Model** | `vs_cube_faced_all` — full cube |
| **Overlay** | `overlay/anchor.png`, **all six faces** |
| **Textures** | `block/base.png` (tinted) + `overlay/anchor.png` |
| **Slim form** | none |

**Shapeless** · `recipe/echo_anchor.json`

```text
┌───────────────┬───────────────┬───────────────┐
│  Echo Shard   │  Echo Shard   │  Echo Shard   │
├───────────────┼───────────────┼───────────────┤
│  Echo Shard   │ Amethyst Blk  │ Storage Chip  │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Echo Shard | `minecraft:echo_shard` | 4 |
| Amethyst Blk | `minecraft:amethyst_block` | 1 |
| Storage Chip | `vstorage:storage_chip` | 1 |

Echo shards are Ancient City loot only, so this is gated by exploration rather than by materials — the one place in the mod where that is true.

---

### 2.4 Fixtures

#### Tool Link

> §4.10 — one adjacent workstation, opened from any terminal on the network.

| | |
| --- | --- |
| **Chips** | 1 |
| **Model** | `vs_cube_faced_all` — full cube |
| **Overlay** | `overlay/tool_link.png`, **all six faces** |
| **Textures** | `block/base.png` (tinted) + `overlay/tool_link.png` |
| **Slim form** | **Tool Cable** (§2.6) |

**Shapeless** · `recipe/tool_link.json`

```text
┌───────────────┬───────────────┬───────────────┐
│  Iron Block   │ Amethyst Blk  │ Storage Chip  │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Iron Block | `minecraft:iron_block` | 1 |
| Amethyst Blk | `minecraft:amethyst_block` | 1 |
| Storage Chip | `vstorage:storage_chip` | 1 |

One recipe, not one per station — §4.10 exists to reject an enumerated station list. No front face: which neighbour it adopted is decided by which neighbour has a screen.

---

#### Storage Monitor

> §4.8 — one item's count, on a wall. Thin, so a row of them reads as a label board.

| | |
| --- | --- |
| **Chips** | 1 |
| **Model** | `vs_monitor` — plate, `z=14`→`16` |
| **Overlay** | `overlay/monitor.png`, **the two large faces** |
| **Textures** | `block/base.png` (tinted) + `overlay/monitor.png` |
| **Slim form** | none — already thin |

**Shaped** · `recipe/storage_monitor.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Planks     │  Glass Pane   │    Planks     │
├───────────────┼───────────────┼───────────────┤
│    Planks     │ Storage Chip  │    Planks     │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

| Legend | Item | × |
| --- | --- | --- |
| Planks | `#minecraft:planks` | 4 |
| Glass Pane | `minecraft:glass_pane` | 1 |
| Storage Chip | `vstorage:storage_chip` | 1 |

**Its edge faces sample only a 2-pixel strip of `base.png`**, so on this block alone the base coat's outer two rows and columns are the whole frame. The count and the assigned item are drawn over the overlay every frame by `StorageMonitorRenderer` — keep the centre of `overlay/monitor.png` quiet.

---

#### Armory Rack

> §4.13 — dense storage for the non-stackables.

| | |
| --- | --- |
| **Chips** | **0** |
| **Model** | `vs_cube_faced` — full cube, oriented |
| **Overlay** | `overlay/rack.png`, **front only** |
| **Textures** | `block/base.png` (tinted) + `overlay/rack.png` |
| **Slim form** | none |

**Shaped** · `recipe/armory_rack.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Planks     │  Iron Nugget  │    Planks     │
├───────────────┼───────────────┼───────────────┤
│  Iron Nugget  │     Chest     │  Iron Nugget  │
├───────────────┼───────────────┼───────────────┤
│    Planks     │  Iron Nugget  │    Planks     │
└───────────────┴───────────────┴───────────────┘
```

| Legend | Item | × |
| --- | --- | --- |
| Planks | `#minecraft:planks` | 4 |
| Iron Nugget | `minecraft:iron_nugget` | 4 |
| Chest | `minecraft:chest` | 1 |

**The only block in the mod whose recipe contains no chip**, and so the only one not gated on the network at all. §12 says it should have one; see §5.

---

#### Backpack Dock

> §4.9 — one container item, on the network, and visibly in it.

| | |
| --- | --- |
| **Chips** | 1 |
| **Model** | `vs_dock` — bracket: back plate, two arms, shelf |
| **Overlay** | `overlay/dock.png`, **the plate's inner face** |
| **Textures** | `block/base.png` (tinted) + `overlay/dock.png` |
| **Slim form** | none |

**Shaped** · `recipe/backpack_dock.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Leather    │    Planks     │    Leather    │
├───────────────┼───────────────┼───────────────┤
│    Planks     │     Chest     │    Planks     │
├───────────────┼───────────────┼───────────────┤
│               │ Storage Chip  │               │
└───────────────┴───────────────┴───────────────┘
```

| Legend | Item | × |
| --- | --- | --- |
| Leather | `minecraft:leather` | 2 |
| Planks | `#minecraft:planks` | 3 |
| Chest | `minecraft:chest` | 1 |
| Storage Chip | `vstorage:storage_chip` | 1 |

The pack itself is rendered by `BackpackDockRenderer` at two-thirds size, three pixels into the bracket — no texture involved. `overlay/dock.png` is what you see *behind* it through the gap, so it must read with a backpack sitting in front of it.

---

### 2.5 Automation nodes — the only blocks that move items on their own

#### Import Node

> §4.7 — pulls from the container it faces into the network.

| | |
| --- | --- |
| **Chips** | 1 |
| **Model** | `vs_cube_faced` — full cube, `ROTATION_FACING` |
| **Overlay** | `overlay/import.png`, front — **any of six** |
| **Textures** | `block/base.png` (tinted) + `overlay/import.png` |
| **Slim form** | **Import Cable** (§2.6) |

**Shapeless** · `recipe/import_node.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Hopper     │ Storage Chip  │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Hopper | `minecraft:hopper` | 1 |
| Storage Chip | `vstorage:storage_chip` | 1 |

---

#### Export Node

> §4.7 — pushes from the network into the container it faces.

| | |
| --- | --- |
| **Chips** | 1 |
| **Model** | `vs_cube_faced` — full cube, `ROTATION_FACING` |
| **Overlay** | `overlay/export.png`, front — **any of six** |
| **Textures** | `block/base.png` (tinted) + `overlay/export.png` |
| **Slim form** | **Export Cable** (§2.6) |

**Shapeless** · `recipe/export_node.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Dropper    │ Storage Chip  │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Dropper | `minecraft:dropper` | 1 |
| Storage Chip | `vstorage:storage_chip` | 1 |

---

#### Stock Node

> §4.7 — keeps a target count of each of several things in the container it faces.

| | |
| --- | --- |
| **Chips** | 1 |
| **Model** | `vs_cube_faced` — full cube, `ROTATION_FACING` |
| **Overlay** | `overlay/stock.png`, front — **any of six** |
| **Textures** | `block/base.png` (tinted) + `overlay/stock.png` |
| **Slim form** | **Stock Cable** (§2.6) |

**Shapeless** · `recipe/stock_node.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Dropper    │ Storage Chip  │  Comparator   │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Dropper | `minecraft:dropper` | 1 |
| Storage Chip | `vstorage:storage_chip` | 1 |
| Comparator | `minecraft:comparator` | 1 |

Because these three use `ROTATION_FACING` their overlay is seen from directly above and below as well as from the side — the four-way blocks' fronts never are. Draw all three with no up direction.

---

### 2.6 Cables (§4.16) — six blocks, no art of their own

Every cable is the slim form of a block that already exists, and **converts one for one in both
directions**. Twelve recipes, not one of them a cost: §4.16's whole argument is that a Link Cable *is* a
Storage Link, so it wears the link's marking on a six-pixel core rather than earning art of its own.

**Every functional linking or IO block has a cable form, and nothing else does** — not the hub, not
either terminal, not the benches, the rack, the monitor or the wireless blocks. Those are things you
stand at or look at; a cable is something a run passes through.

#### Cable

> The slim form of the **Storage Trim**. Same strength, same sound, same tool — only the shape differs.

| | |
| --- | --- |
| **Chips** | 0 — the cost was paid on the Storage Trim |
| **Model** | `vs_cable` — six-pixel core, an arm per connected face |
| **Overlay** | _none_ |
| **Textures** | `block/base.png` (tinted) |

**Shapeless** · to the cable · `recipe/cable_from_block.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Storage Trim  │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Storage Trim | `vstorage:storage_trim` | 1 |

**Shapeless** · and back again · `recipe/storage_trim_from_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│     Cable     │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Cable | `vstorage:cable` | 1 |

---

#### Link Cable

> The slim form of the **Storage Link**. Same strength, same sound, same tool — only the shape differs.

| | |
| --- | --- |
| **Chips** | 0 — the cost was paid on the Storage Link |
| **Model** | `vs_cable_faced_all` — six-pixel core, an arm per connected face |
| **Overlay** | `overlay/link.png`, all six of the core |
| **Textures** | `block/base.png` (tinted) + `overlay/link.png` |

**Shapeless** · to the cable · `recipe/link_cable_from_block.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Storage Link  │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Storage Link | `vstorage:storage_link` | 1 |

**Shapeless** · and back again · `recipe/storage_link_from_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│  Link Cable   │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Link Cable | `vstorage:link_cable` | 1 |

---

#### Tool Cable

> The slim form of the **Tool Link**. Same strength, same sound, same tool — only the shape differs.

| | |
| --- | --- |
| **Chips** | 0 — the cost was paid on the Tool Link |
| **Model** | `vs_cable_faced_all` — six-pixel core, an arm per connected face |
| **Overlay** | `overlay/tool_link.png`, all six of the core |
| **Textures** | `block/base.png` (tinted) + `overlay/tool_link.png` |

**Shapeless** · to the cable · `recipe/tool_cable_from_block.json`

```text
┌───────────────┬───────────────┬───────────────┐
│   Tool Link   │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Tool Link | `vstorage:tool_link` | 1 |

**Shapeless** · and back again · `recipe/tool_link_from_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│  Tool Cable   │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Tool Cable | `vstorage:tool_cable` | 1 |

---

#### Import Cable

> The slim form of the **Import Node**. Same strength, same sound, same tool — only the shape differs.

| | |
| --- | --- |
| **Chips** | 0 — the cost was paid on the Import Node |
| **Model** | `vs_cable_faced` — six-pixel core, an arm per connected face |
| **Overlay** | `overlay/import.png`, the core's front |
| **Textures** | `block/base.png` (tinted) + `overlay/import.png` |

**Shapeless** · to the cable · `recipe/import_cable_from_block.json`

```text
┌───────────────┬───────────────┬───────────────┐
│  Import Node  │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Import Node | `vstorage:import_node` | 1 |

**Shapeless** · and back again · `recipe/import_node_from_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Import Cable  │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Import Cable | `vstorage:import_cable` | 1 |

---

#### Export Cable

> The slim form of the **Export Node**. Same strength, same sound, same tool — only the shape differs.

| | |
| --- | --- |
| **Chips** | 0 — the cost was paid on the Export Node |
| **Model** | `vs_cable_faced` — six-pixel core, an arm per connected face |
| **Overlay** | `overlay/export.png`, the core's front |
| **Textures** | `block/base.png` (tinted) + `overlay/export.png` |

**Shapeless** · to the cable · `recipe/export_cable_from_block.json`

```text
┌───────────────┬───────────────┬───────────────┐
│  Export Node  │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Export Node | `vstorage:export_node` | 1 |

**Shapeless** · and back again · `recipe/export_node_from_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Export Cable  │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Export Cable | `vstorage:export_cable` | 1 |

---

#### Stock Cable

> The slim form of the **Stock Node**. Same strength, same sound, same tool — only the shape differs.

| | |
| --- | --- |
| **Chips** | 0 — the cost was paid on the Stock Node |
| **Model** | `vs_cable_faced` — six-pixel core, an arm per connected face |
| **Overlay** | `overlay/stock.png`, the core's front |
| **Textures** | `block/base.png` (tinted) + `overlay/stock.png` |

**Shapeless** · to the cable · `recipe/stock_cable_from_block.json`

```text
┌───────────────┬───────────────┬───────────────┐
│  Stock Node   │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Stock Node | `vstorage:stock_node` | 1 |

**Shapeless** · and back again · `recipe/stock_node_from_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│  Stock Cable  │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Stock Cable | `vstorage:stock_cable` | 1 |

---

## 3. Items

### 3.1 Tools

#### Tuner

> Reveals what a facaded block really is, and pairs blocks that need pairing.

| | |
| --- | --- |
| **Stack** | 1 |
| **Texture** | `item/tuner.png` |
| **Art** | drawn |

**Shapeless** · `recipe/tuner.json`

```text
┌───────────────┬───────────────┬───────────────┐
│     Iron      │   Amethyst    │     Stick     │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Iron | `minecraft:iron_ingot` | 1 |
| Amethyst | `minecraft:amethyst_shard` | 1 |
| Stick | `minecraft:stick` | 1 |

---

#### Paint Brush

> §8.3 — dye, facade and per-face overlay hiding. The cheapest tool in the mod, because appearance costs nothing else.

| | |
| --- | --- |
| **Stack** | 1 |
| **Texture** | `item/paint_brush.png` |
| **Art** | ⚠ **placeholder** — a generated brush shape |

**Shapeless** · `recipe/paint_brush.json`

```text
┌───────────────┬───────────────┬───────────────┐
│     Stick     │    Copper     │     Wool      │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Stick | `minecraft:stick` | 1 |
| Copper | `minecraft:copper_ingot` | 1 |
| Wool | `#minecraft:wool` | 1 |

A scroll wheel on it opens the face screen (§8.3), which is worth knowing before repricing it: it is not a decoration tool, it is the whole cosmetic system's only entry point.

---

#### Storage Manual

> The in-game manual, with an index and refusal reasons in red.

| | |
| --- | --- |
| **Stack** | 1 |
| **Texture** | `item/storage_manual.png` |
| **Art** | drawn |

**Shapeless** · `recipe/storage_manual.json`

```text
┌───────────────┬───────────────┬───────────────┐
│     Book      │ Storage Chip  │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Book | `minecraft:book` | 1 |
| Storage Chip | `vstorage:storage_chip` | 1 |

---

#### Config Card

> Copies one block's settings to another.

| | |
| --- | --- |
| **Stack** | 16 |
| **Texture** | `item/config_card.png` |
| **Art** | drawn |

**Shapeless** · yields **4** · `recipe/config_card.json`

```text
┌───────────────┬───────────────┬───────────────┐
│     Paper     │     Paper     │     Paper     │
├───────────────┼───────────────┼───────────────┤
│     Paper     │ Storage Chip  │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Paper | `minecraft:paper` | 4 |
| Storage Chip | `vstorage:storage_chip` | 1 |

Four per craft and stacks to sixteen — the only item in the mod priced as a consumable.

---

### 3.2 Wireless terminals

#### Wireless Terminal

> §4.12 — the terminal, in your hand, inside a Resonator's radius or an Uplink's dimension.

| | |
| --- | --- |
| **Stack** | 1 |
| **Texture** | `item/wireless_terminal.png` |
| **Art** | drawn |

**Shapeless** · `recipe/wireless_terminal.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Storage Term. │  Ender Pearl  │ Amethyst Blk  │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Storage Term. | `vstorage:storage_terminal` | 1 |
| Ender Pearl | `minecraft:ender_pearl` | 1 |
| Amethyst Blk | `minecraft:amethyst_block` | 1 |

---

#### Wireless Crafting Terminal

> §4.12 — an upgrade of the plain one, deliberately not a parallel branch.

| | |
| --- | --- |
| **Stack** | 1 |
| **Texture** | `item/wireless_crafting_terminal.png` |
| **Art** | ⚠ **placeholder** — byte-for-byte copy of `wireless_terminal.png` |

**Shapeless** · `recipe/wireless_crafting_terminal.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Wireless Trm  │ Crafting Tbl  │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Wireless Trm | `vstorage:wireless_terminal` | 1 |
| Crafting Tbl | `minecraft:crafting_table` | 1 |

**The two sit in the same hotbar and are currently the same sprite.** This is the single worst art problem in the mod: it is not an approximation, it is the wrong picture.

---

### 3.3 Crafting upgrades — the Artisan Bench's four slots

#### Sub-recipe Upgrade

> Lets the planner craft an ingredient it is missing rather than giving up.

| | |
| --- | --- |
| **Max in bench** | 1 |
| **Texture** | `item/sub_recipe_upgrade.png` |
| **Art** | drawn |

**Shapeless** · `recipe/sub_recipe_upgrade.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Storage Chip  │     Book      │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Storage Chip | `vstorage:storage_chip` | 1 |
| Book | `minecraft:book` | 1 |

---

#### Substitution Upgrade

> Lets the planner take any member of a tag where the recipe named one item.

| | |
| --- | --- |
| **Max in bench** | 1 |
| **Texture** | `item/substitution_upgrade.png` |
| **Art** | drawn |

**Shapeless** · `recipe/substitution_upgrade.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Storage Chip  │     Lapis     │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Storage Chip | `vstorage:storage_chip` | 1 |
| Lapis | `minecraft:lapis_lazuli` | 1 |

---

#### Speed Upgrade

> More crafts per tick.

| | |
| --- | --- |
| **Max in bench** | **3** |
| **Texture** | `item/speed_upgrade.png` |
| **Art** | drawn |

**Shapeless** · `recipe/speed_upgrade.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Storage Chip  │ Redstone Blk  │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Storage Chip | `vstorage:storage_chip` | 1 |
| Redstone Blk | `minecraft:redstone_block` | 1 |

The only stackable upgrade, so its price is paid up to three times — and at a redstone block each it is already the second-dearest.

---

#### Bulk Upgrade

> Bigger batches per craft.

| | |
| --- | --- |
| **Max in bench** | 1 |
| **Texture** | `item/bulk_upgrade.png` |
| **Art** | drawn |

**Shapeless** · `recipe/bulk_upgrade.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Storage Chip  │     Chest     │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Storage Chip | `vstorage:storage_chip` | 1 |
| Chest | `minecraft:chest` | 1 |

---

#### Workstation Upgrade

> Lets the bench drive an adjacent workstation.

| | |
| --- | --- |
| **Max in bench** | 1 |
| **Texture** | `item/workstation_upgrade.png` |
| **Art** | drawn |

**Shapeless** · `recipe/workstation_upgrade.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Storage Chip  │  Iron Block   │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Storage Chip | `vstorage:storage_chip` | 1 |
| Iron Block | `minecraft:iron_block` | 1 |

Five upgrades, five identical shapes: chip + one vanilla item. The second ingredient runs from a book to an iron block — roughly 9× — for four slots that gate broadly equal value. See §6.

---

### 3.4 Compat

#### Backpack Terminal Upgrade

> Puts the terminal inside a Sophisticated backpack.

| | |
| --- | --- |
| **Stack** | — |
| **Texture** | `item/backpack_terminal_upgrade.png` |
| **Art** | drawn |

**Shapeless** · `recipe/backpack_terminal_upgrade.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Upgrade Base  │ Storage Chip  │   Amethyst    │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend | Item | × |
| --- | --- | --- |
| Upgrade Base | `#vstorage:upgrade_base` | 1 |
| Storage Chip | `vstorage:storage_chip` | 1 |
| Amethyst | `minecraft:amethyst_shard` | 1 |

**Condition:** `neoforge:mod_loaded` (`sophisticatedcore`) — the recipe does not load without it.

`#vstorage:upgrade_base` is `sophisticatedbackpacks:upgrade_base` + `sophisticatedstorage:upgrade_base`, both optional — so with neither mod present the tag is empty and the recipe cannot be crafted even if the mod-loaded condition somehow passed.

---

## 4. Uncraft recipes (§4.15)

Not crafting-table recipes — these are `vstorage:uncraft`, the Salvage Bench's data-driven half. Nine files, all
the same shape:

| Input | Output | Tier material returned |
| --- | --- | --- |
| `minecraft:netherite_axe` | `minecraft:diamond_axe` | `minecraft:netherite_ingot` |
| `minecraft:netherite_boots` | `minecraft:diamond_boots` | `minecraft:netherite_ingot` |
| `minecraft:netherite_chestplate` | `minecraft:diamond_chestplate` | `minecraft:netherite_ingot` |
| `minecraft:netherite_helmet` | `minecraft:diamond_helmet` | `minecraft:netherite_ingot` |
| `minecraft:netherite_hoe` | `minecraft:diamond_hoe` | `minecraft:netherite_ingot` |
| `minecraft:netherite_leggings` | `minecraft:diamond_leggings` | `minecraft:netherite_ingot` |
| `minecraft:netherite_pickaxe` | `minecraft:diamond_pickaxe` | `minecraft:netherite_ingot` |
| `minecraft:netherite_shovel` | `minecraft:diamond_shovel` | `minecraft:netherite_ingot` |
| `minecraft:netherite_sword` | `minecraft:diamond_sword` | `minecraft:netherite_ingot` |

Every one carries `neoforge:conditions: [vstorage:salvage_enabled]` and
`blocked_by: [minecraft:container, minecraft:bundle_contents]` — a shulker box with contents is never salvaged,
which is §5.6 (reject, never void) applied to a block whose whole job is destroying items.

**This is the entire uncraft table.** Nothing below netherite has a row, so the bench's data-driven half covers
exactly one tier. That needs a verdict during the rebalance: either netherite-only is the design, or the diamond
and iron tiers are simply missing.

---

## 5. Where the recipes and the spec disagree

`OVERVIEW §12` is the design table; the grids above are what ships. Five rows have drifted, and each needs a
decision — change the recipe, or change §12. Neither is the wrong answer; leaving them disagreeing is.

| Thing | §12 says | Ships as | Effect |
| --- | --- | --- | --- |
| **Import Node** | Storage Link + hopper | hopper + Chip | Cheaper by a copper block + an iron ingot |
| **Export Node** | Storage Link + dropper | dropper + Chip | Same |
| **Stock Node** | Export Node + comparator | dropper + Chip + comparator | Same net materials, but no longer a *tier above* Export — it is a sibling now |
| **Storage Monitor** | Storage Link + item frame + glass pane | 4 planks + glass pane + Chip | Much cheaper, and no longer reads as link-derived |
| **Armory Rack** | 4 planks + 2 Fe + Chip + 2 sticks | 4 planks + 4 iron nuggets + chest | **The only block with no chip at all**, so the only one not gated on the network |

The nodes are the big one. §12's version makes every IO block *a Storage Link plus a vanilla mover*, which is a
clean story — every point where items enter or leave is visibly a link underneath — and costs about 10 copper and
an iron ingot more each. The shipped version is a hopper with a chip in it, which is cheaper and says less.

---

## 6. Cost, sorted cheapest first

Everything reduced to raw materials. Chests and crafting tables expanded to planks; vanilla intermediates left
whole where they have a cost story of their own (grindstone, hopper, dropper, comparator, beacon).

| Thing | Raw cost | Chips |
| --- | --- | --- |
| Storage Trim ×8 | 6 copper + 1 redstone + 1 iron nugget | 0 |
| Cable, Link/Tool/Import/Export/Stock Cable | free — a conversion, not a craft | 0 |
| Paint Brush | 1 stick + 1 copper + 1 wool | 0 |
| Tuner | 1 iron + 1 amethyst + 1 stick | 0 |
| **Storage Chip** | 1 amethyst + 1 copper + 1 redstone | — |
| Config Card ×4 | 4 paper | 1 |
| Storage Manual | 1 book | 1 |
| Armory Rack | 12 planks + 4 iron nuggets | **0** |
| Storage Monitor | 4 planks + 1 glass pane | 1 |
| Storage Terminal | 12 planks | 1 |
| Sub-recipe / Substitution upgrade | 1 book / 1 lapis | 1 |
| Crafting Terminal | 16 planks | 1 |
| Bulk upgrade | 8 planks | 1 |
| Backpack Dock | 11 planks + 2 leather | 1 |
| Import / Export Node | 1 hopper / 1 dropper | 1 |
| Stock Node | 1 dropper + 1 comparator | 1 |
| Speed upgrade | 9 redstone | 1 |
| Storage Link | 9 copper + 1 iron | 1 |
| Workstation upgrade | 9 iron | 1 |
| Resonator | 4 amethyst + 4 copper | 1 |
| Tool Link | 9 iron + 4 amethyst | 1 |
| Salvage Bench | 11 iron + 1 grindstone | 1 |
| Network Hub | 9 iron + 9 redstone | **2** |
| Wireless Terminal | 12 planks + 1 ender pearl + 4 amethyst | 1 |
| Wireless Crafting Terminal | + 4 planks on the above | 1 |
| Echo Anchor | 4 echo shards + 4 amethyst | 1 |
| Artisan Bench | 16 planks + 9 iron | **3** |
| Beacon Uplink | 9 diamonds + 12 amethyst + 4 copper **+ a standing beacon** | 1 |

### What this column says about progression

**Chips are the mod's only tier signal, and they run 0 → 1 → 2 → 3.** Twenty of twenty-three blocks sit at
exactly one. Only the Network Hub (2) and the Artisan Bench (3) are above it; Storage Trim, the six cables and
the Armory Rack are below.

Three tiers across twenty-three blocks is flat. If a felt progression is wanted, this is the column where it is
missing — and the two obvious handles are the chip's own price (it moves all 21 recipes at once) and giving the
late blocks a second or third chip the way the Hub and the Bench already have.

**Three of the five upgrades cost almost nothing.** Book, lapis and eight planks against nine redstone and nine
iron, for slots that gate broadly equal value — and Speed, the dearest but one, is the only one you buy three of.

**The Beacon Uplink's recipe is not its price.** The beacon beside it is 164 mineral blocks; the crafting grid
asks for a diamond block and some amethyst. Anyone reading the recipe alone will misjudge that tier badly.

---

## 7. Texture worklist

### 7.1 Block textures — 17 files, every one a placeholder

There is **one base coat plus sixteen role overlays**, and a new block costs exactly one new file. `base.png` is
the old `storage_trim.png` unchanged; each overlay is the pixels of an old decorated face minus that block's own
plain side. That derivation is why the opacity column is the useful signal: **an overlay that came out nearly
opaque is not a decoration, it is the old texture with a hole punched in it.**

| File | Block(s) | Faces | Opacity | Draw order |
| --- | --- | --- | --- | --- |
| `overlay/monitor.png` | Storage Monitor | the two large faces | **100%** | **1st** — no base coat shows through at all. Keep the centre quiet: a count and an item are drawn over it every frame |
| `overlay/anchor.png` | Echo Anchor | all six | **100%** | **2nd** — same problem, no split has happened yet |
| `overlay/bench.png` | Artisan Bench | front | **79%** | **3rd** |
| `overlay/hub.png` | Network Hub | all six | 62% | |
| `overlay/uplink.png` | Beacon Uplink | all six | 59% | must not be mistakable for `resonator` — one has a radius, the other works anywhere |
| `overlay/tool_link.png` | Tool Link, Tool Cable | all six | 56% | |
| `overlay/resonator.png` | Resonator | all six | 56% | see `uplink` |
| `overlay/terminal.png` | Storage Terminal | front | 55% | one of the four that share a base coat exactly |
| `overlay/crafting.png` | Crafting Terminal | front | 55% | same four |
| `overlay/salvage.png` | Salvage Bench | front | 45% | same four |
| `overlay/import.png` | Import Node, Import Cable | front — **any of six** | 44% | seen from directly above and below |
| `overlay/export.png` | Export Node, Export Cable | front — **any of six** | 44% | same |
| `overlay/stock.png` | Stock Node, Stock Cable | front — **any of six** | 44% | same |
| `overlay/dock.png` | Backpack Dock | the plate's inner face | 41% | a backpack renders in front of it |
| `overlay/rack.png` | Armory Rack | front | 33% | |
| `overlay/link.png` | Storage Link, Link Cable | all six | 14% | the thinnest, and correctly so |
| `block/base.png` | **every block in the mod** | all six, tinted `tintindex: 0` | — | **last, once the recipes settle** — it is the whole set at once, and redrawing it redraws everything |

### 7.2 Rules that constrain the art

- **Draw the base coat undyed** — greyscale or near it. It carries the tint index and the dye is multiplied over
  it at render time; a base coat that is already strongly coloured cannot be dyed convincingly.
- **Overlays carry no tint** and are the half allowed to be saturated. A dyed terminal tints its frame and keeps
  its screen the colour it was drawn. That split is the entire point.
- **Leave alpha in every overlay.** Full coverage kills the base coat, kills the dye, and kills every facade
  underneath — the block goes back to owning its whole appearance, which is what §8.1 undid.
- **The overlay is where a block's identity lives.** Terminal, Crafting Terminal, Artisan Bench and Salvage
  Bench share a base coat *exactly*. Nothing else tells them apart, at 16×16, with alpha, over a background they
  do not control, from eight blocks away.
- **`base.png`'s outer two rows and columns are the Storage Monitor's frame edge.** That border has to work as a
  frame as well as as part of a full face.
- **Storage Trim and the plain Cable have no overlay.** Base coat only — which is what wiring should look like
  and what makes a facade read best.

### 7.3 Item textures — 13 files, 2 knowingly wrong

| File | Status |
| --- | --- |
| `item/wireless_crafting_terminal.png` | ⚠ **byte-for-byte copy of `wireless_terminal.png`.** The two sit in the same hotbar and must be distinguishable at a glance. The worst art problem in the mod |
| `item/paint_brush.png` | ⚠ a crude generated brush shape. Reads as a brush and as nothing else in the mod — enough to test with, not enough to ship |
| `item/storage_chip.png` | drawn |
| `item/storage_manual.png` | drawn |
| `item/tuner.png` | drawn |
| `item/config_card.png` | drawn |
| `item/wireless_terminal.png` | drawn |
| `item/backpack_terminal_upgrade.png` | drawn |
| `item/sub_recipe_upgrade.png` | drawn — the five upgrades must be told apart in a four-slot row |
| `item/substitution_upgrade.png` | drawn — same |
| `item/speed_upgrade.png` | drawn — same |
| `item/bulk_upgrade.png` | drawn — same |
| `item/workstation_upgrade.png` | drawn — same |

### 7.4 Model work proposed but not built (`TEXTURES.md` §4)

None of these needs a new texture.

| Block | Proposal | Cost |
| --- | --- | --- |
| Storage Monitor | recess the frame and float the item a pixel proud, like an item frame, so a wall of them reads across a room | template edit |
| Artisan Bench, Salvage Bench | a raised top and visible legs, so they read as furniture rather than as cubes with a picture of a workbench on one side | 1 new template + 2 models |
| Backpack Dock | **done** — `vs_dock`, plus the pack rendered inside it | — |
| Storage Trim | **leave it a cube, deliberately.** It is placed by the hundred, it takes facades, and its job is to be quiet. Depth would fight every facade and cost a mesh per trim | — |

---

## 8. Where to change what

| Change | File | Then |
| --- | --- | --- |
| A recipe | `src/main/java/vstorage/data/VSRecipes.java` | `./gradlew runServerData`, commit `src/generated/` |
| A block's material, hardness, sound | `src/main/java/vstorage/registry/VSBlocks.java` | `./gradlew compileJava` |
| An item's stack size | `src/main/java/vstorage/registry/VSItems.java` | `./gradlew compileJava` |
| Which template or overlay a block uses | `src/main/java/vstorage/data/VSModels.java` | `./gradlew runData`, commit `src/generated/` |
| A template's geometry | `src/main/resources/assets/vstorage/models/block/vs_*.json` | nothing — hand-written, not generated |
| A texture | `src/main/resources/assets/vstorage/textures/{block,block/overlay,item}/` | nothing — no datagen involved |
| The design table these are measured against | `docs/OVERVIEW.md` §12 | update §5 above |

⚠ **Never run datagen with a dev client open.** Phase 2 lost three test results to it: the client had the new
generated data and the old compiled classes, `minecraft:mineable/pickaxe` failed to load entirely, and nothing in
the world could be mined.
