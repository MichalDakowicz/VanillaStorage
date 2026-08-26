# Every block and item: recipe grid, legend, textures

One page for the two jobs it exists for: **rebalancing the recipes** and **drawing the art**. Every
entry below carries its own 3×3 grid and its own legend, so nothing has to be looked up elsewhere.
Generated from `src/generated/server/data/vstorage/recipe/`, `registry/VSBlocks.java`,
`registry/VSItems.java`, `data/VSModels.java` and `docs/TEXTURES.md` — if it disagrees with those, it is
out of date.

|                      |                                                          |
| -------------------- | -------------------------------------------------------- |
| **Registered**       | 23 blocks, 13 items — 36 things                          |
| **Recipes**          | 55 files: 46 crafting, 9 `vstorage:uncraft`              |
| **Textures**         | 30 files: 1 base coat, 16 role overlays, 13 item sprites |
| **Block-item icons** | none needed — every block item uses its own block model  |

Grids read left to right, top to bottom. A blank cell is an empty slot. **Shapeless recipes are drawn
in a grid too**, filled from the top left, and labelled as shapeless — the positions mean nothing there.

### How a recipe is shaped

The grids are not arbitrary. **Every block is a full, mirrored 3×3, and each position means the same thing
everywhere in the mod** — so a player who has crafted two of these can read the third out of JEI without
reading the tooltip, and so that repricing one tier is a column edit rather than a hunt.

| Position          | What goes there           | Why                                                                                                                              |
| ----------------- | ------------------------- | -------------------------------------------------------------------------------------------------------------------------------- |
| **Centre**        | what the block **is**     | the grindstone in the Salvage Bench, the crafter in the Artisan Bench, the Storage Terminal inside the Crafting Terminal         |
| **Top middle**    | what it **does**          | the one ingredient that names the function — a hopper pulls, a comparator reads a count, an echo shard reaches another dimension |
| **Left / right**  | the paired signal, **×2** | always symmetric, so the recipe is the same in a mirror and nobody crafts it backwards                                           |
| **Bottom middle** | the **Storage Chip**      | fourteen of the sixteen chipped blocks put it here, so it is where a reader learns to look for the tier                          |
| **Corners, ×4**   | the **tier dial**         | see below                                                                                                                        |

**The corners are the price.** They carry no meaning beyond cost, which is exactly what makes them the handle to
turn: Cable → copper nugget → copper ingot → iron ingot → amethyst block → Storage Chip, cheapest to dearest.

The Cable rung is the one that does something other than cost. **Swap a recipe's four copper corners for four
plain Cables and you get four slim blocks instead of one cube** — which is the whole of §2.6, and the reason the
five functional cables need no invented recipes of their own. Because the corners never carried meaning, changing
them cannot change what the block does; it can only change how much of it you get and how thick it is.

| Corner             | Blocks wearing it                                                                        | Reads as                          |
| ------------------ | ---------------------------------------------------------------------------------------- | --------------------------------- |
| **Cable**          | the five functional cables                                                               | slim — four out instead of one    |
| **Copper nugget**  | Storage Trim                                                                             | throwaway — placed by the hundred |
| **Copper ingot**   | both terminals, both benches, Resonator, Tool Link, Monitor, Rack, Dock, the three nodes | the working tier                  |
| **Iron ingot**     | Storage Link                                                                             | one step up                       |
| **Amethyst block** | Beacon Uplink, Echo Anchor                                                               | the wireless late game            |
| **Storage Chip**   | Network Hub                                                                              | the top, and it is alone there    |

**The chip leaves the bottom slot in exactly four places, and each one says something.** The Storage Link and
the Storage Terminal put it in the **centre**, because those two blocks are a chip with a frame around it and
bottom-middle would have claimed the frame was the block. The Network Hub's four go in the **corners**, because
the corner is the tier dial and the Hub is the whole of the top tier. The Artisan Bench's two go on the
**flanks**, because the crafter has already taken the centre. Nothing else moves it, and a reader who checks the
bottom slot first will be right fourteen times out of sixteen.

Three more things the shape cannot say. **The Storage Trim is the one block with no function to name** — no
chip, no identity ingredient, four copper blocks around a redstone, which is what wiring should look like. **The
plain Cable does not use the position rule at all**, because it is not priced like a block: it is six copper in
two columns around a redstone for sixteen, the vanilla rail shape, and a bulk recipe has no room for a tier dial
in its corners (§2.6). And **items are not shaped like blocks**: the two hand tools are a vanilla tool column, the two wireless terminals a column
and a plus, and anything that is a chip plus one vanilla partner stays shapeless, because a two-ingredient shape
is a pattern nobody should have to learn.

### Find a thing

|                        |                                                                                                                                                                       |
| ---------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Core**               | [Storage Chip](#storage-chip) · [Storage Trim](#storage-trim) · [Storage Link](#storage-link) · [Network Hub](#network-hub)                                           |
| **Terminals, benches** | [Storage Terminal](#storage-terminal) · [Crafting Terminal](#crafting-terminal) · [Artisan Bench](#artisan-bench) · [Salvage Bench](#salvage-bench)                   |
| **Wireless**           | [Resonator](#resonator) · [Beacon Uplink](#beacon-uplink) · [Echo Anchor](#echo-anchor)                                                                               |
| **Fixtures**           | [Tool Link](#tool-link) · [Storage Monitor](#storage-monitor) · [Armory Rack](#armory-rack) · [Backpack Dock](#backpack-dock)                                         |
| **Nodes**              | [Import Node](#import-node) · [Export Node](#export-node) · [Stock Node](#stock-node)                                                                                 |
| **Cables**             | [Cable](#cable) · [Link Cable](#link-cable) · [Tool Cable](#tool-cable) · [Import Cable](#import-cable) · [Export Cable](#export-cable) · [Stock Cable](#stock-cable) |
| **Tools**              | [Tuner](#tuner) · [Paint Brush](#paint-brush) · [Storage Manual](#storage-manual) · [Config Card](#config-card)                                                       |
| **Wireless items**     | [Wireless Terminal](#wireless-terminal) · [Wireless Crafting Terminal](#wireless-crafting-terminal)                                                                   |
| **Upgrades**           | [Sub-recipe](#sub-recipe-upgrade) · [Substitution](#substitution-upgrade) · [Speed](#speed-upgrade) · [Bulk](#bulk-upgrade) · [Workstation](#workstation-upgrade)     |
| **Compat**             | [Backpack Terminal Upgrade](#backpack-terminal-upgrade)                                                                                                               |
| **Analysis**           | [§5 spec drift](#5-where-the-recipes-and-the-spec-disagree) · [§6 cost sorted](#6-cost-sorted-cheapest-first) · [§7 texture worklist](#7-texture-worklist)            |

---

## 1. The one shared component

### Storage Chip

> The single gate the whole mod is priced in. **31 of the 46 crafting recipes take at least one**, so this recipe is the master dial: change it and the entire curve moves with it.

|             |                                                                                                                 |
| ----------- | --------------------------------------------------------------------------------------------------------------- |
| **Stack**   | 64                                                                                                              |
| **Texture** | `item/storage_chip.png`                                                                                         |
| **Art**     | drawn                                                                                                           |
| **Used by** | 31 recipes — the 21 blocks that are neither the Storage Trim nor the plain Cable, and ten of the thirteen items |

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

| Legend   | Item                       | ×   |
| -------- | -------------------------- | --- |
| Amethyst | `minecraft:amethyst_shard` | 1   |
| Copper   | `minecraft:copper_ingot`   | 1   |
| Redstone | `minecraft:redstone`       | 1   |

Three different vanilla lines in one item: amethyst (a geode), copper (surface ore), redstone (depth). That is deliberate — it means no single branch of early progression gets you a network on its own.

---

## 2. Blocks

### 2.1 Network core — the three you cannot skip

#### Storage Trim

> §3.2 — the wiring. Placed by the hundred, so it is the cheapest thing in the mod and a plain full cube to compute.

|               |                           |
| ------------- | ------------------------- |
| **Chips**     | 0                         |
| **Model**     | `vs_cube` — full cube     |
| **Overlay**   | _none_                    |
| **Textures**  | `block/base.png` (tinted) |
| **Slim form** | **Cable** (§2.6)          |

**Shaped** · yields **4** · `recipe/storage_trim.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Nugget     │    Copper     │    Nugget     │
├───────────────┼───────────────┼───────────────┤
│    Copper     │   Redstone    │    Copper     │
├───────────────┼───────────────┼───────────────┤
│    Nugget     │    Copper     │    Nugget     │
└───────────────┴───────────────┴───────────────┘
```

| Legend   | Item                      | ×   |
| -------- | ------------------------- | --- |
| Copper   | `minecraft:copper_block`  | 4   |
| Nugget   | `minecraft:copper_nugget` | 4   |
| Redstone | `minecraft:redstone`      | 1   |

Four per craft is what makes a wall of it affordable. It is also the block a facade reads best on, because it has no overlay of its own to compete with the donor.

---

#### Storage Link

> §4.2 — one per cluster; adopts the whole touching mass of chests and barrels it is placed against.

|               |                                                |
| ------------- | ---------------------------------------------- |
| **Chips**     | 1 per craft — **½ a block**                    |
| **Model**     | `vs_cube_faced_all` — full cube                |
| **Overlay**   | `overlay/link.png`, **all six faces**          |
| **Textures**  | `block/base.png` (tinted) + `overlay/link.png` |
| **Slim form** | **Link Cable** (§2.6)                          |

**Shaped** · yields **2** · `recipe/storage_link.json`

```text
┌───────────────┬───────────────┬───────────────┐
│     Iron      │     Copper    │     Iron      │
├───────────────┼───────────────┼───────────────┤
│    Chest      │ Storage Chip  │    Chest      │
├───────────────┼───────────────┼───────────────┤
│     Iron      │     Copper    │     Iron      │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                     | ×   |
| ------------ | ------------------------ | --- |
| Copper       | `minecraft:copper_block` | 2   |
| Storage Chip | `vstorage:storage_chip`  | 1   |
| Iron         | `minecraft:iron_ingot`   | 4   |
| Chest        | `#chest`                 | 2   |

`overlay/link.png` is the thinnest overlay in the set at 14% coverage — nearly all base coat, which is right for a block that is mostly wiring.

---

#### Network Hub

> §4.1 — the anchor, and the only configuration surface. Exactly one per network.

|               |                                               |
| ------------- | --------------------------------------------- |
| **Chips**     | **4**                                         |
| **Model**     | `vs_cube_faced_all` — full cube               |
| **Overlay**   | `overlay/hub.png`, **all six faces**          |
| **Textures**  | `block/base.png` (tinted) + `overlay/hub.png` |
| **Slim form** | none — you stand at it                        |

**Shaped** · `recipe/network_hub.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Storage Chip  │   Diamond     │ Storage Chip  │
├───────────────┼───────────────┼───────────────┤
│ Redstone Blk  │    Copper     │ Redstone Blk  │
├───────────────┼───────────────┼───────────────┤
│ Storage Chip  │   Amethyst    │ Storage Chip  │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                       | ×   |
| ------------ | -------------------------- | --- |
| Storage Chip | `vstorage:storage_chip`    | 4   |
| Redstone Blk | `minecraft:redstone_block` | 2   |
| Copper       | `minecraft:copper_block`   | 1   |
| Diamond      | `minecraft:diamond`        | 1   |
| Amethyst     | `minecraft:amethyst_block` | 1   |

**The dearest block in the mod by chips, and alone at that tier.** Four of them, one in each corner, which is the whole progression curve stated in one recipe: nothing in the mod works until a hub exists, so the hub is allowed to cost four times what anything else does.

---

### 2.2 Terminals and benches — the four that share a base coat

#### Storage Terminal

> §4.4 — the block you actually use the network from.

|               |                                                    |
| ------------- | -------------------------------------------------- |
| **Chips**     | 1                                                  |
| **Model**     | `vs_cube_faced` — full cube, oriented              |
| **Overlay**   | `overlay/terminal.png`, **front only**             |
| **Textures**  | `block/base.png` (tinted) + `overlay/terminal.png` |
| **Slim form** | none — you stand at it                             |

**Shaped** · `recipe/storage_terminal.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Copper     │     Chest     │    Copper     │
├───────────────┼───────────────┼───────────────┤
│    Redstone   │ Storage Chip  │    Redstone   │
├───────────────┼───────────────┼───────────────┤
│    Copper     │   Comparator  │     Copper    │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                     | ×   |
| ------------ | ------------------------ | --- |
| Copper       | `minecraft:copper_ingot` | 4   |
| Chest        | `#chest`                 | 1   |
| Storage Chip | `vstorage:storage_chip`  | 1   |
| Redstone     | `minecraft:redstone`     | 2   |
| Comparator   | `minecraft:comparator`   | 1   |

---

#### Crafting Terminal

> §4.5 — the terminal with a 3×3 under it.

|               |                                                    |
| ------------- | -------------------------------------------------- |
| **Chips**     | **2** (1 inherited + 1)                            |
| **Model**     | `vs_cube_faced` — full cube, oriented              |
| **Overlay**   | `overlay/crafting.png`, **front only**             |
| **Textures**  | `block/base.png` (tinted) + `overlay/crafting.png` |
| **Slim form** | none                                               |

**Shaped** · `recipe/crafting_terminal.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Copper     │ Crafting Tbl  │    Copper     │
├───────────────┼───────────────┼───────────────┤
│    Redstone   │ Storage Term. │    Redstone   │
├───────────────┼───────────────┼───────────────┤
│    Copper     │ Storage Chip  │     Copper    │
└───────────────┴───────────────┴───────────────┘
```

| Legend        | Item                        | ×   |
| ------------- | --------------------------- | --- |
| Storage Term. | `vstorage:storage_terminal` | 1   |
| Crafting Tbl  | `#crafting_table`           | 1   |
| Copper        | `minecraft:copper_ingot`    | 4   |
| Storage Chip  | `vstorage:storage_chip`     | 1   |
| Redstone      | `minecraft:redstone`        | 2   |

---

#### Artisan Bench

> §4.6 — the block that lets a network craft, and the four slots that decide how cleverly.

|               |                                                 |
| ------------- | ----------------------------------------------- |
| **Chips**     | **2**                                           |
| **Model**     | `vs_cube_faced` — full cube, oriented           |
| **Overlay**   | `overlay/bench.png`, **front only**             |
| **Textures**  | `block/base.png` (tinted) + `overlay/bench.png` |
| **Slim form** | none                                            |

**Shaped** · `recipe/artisan_bench.json`

```text
┌───────────────┬───────────────┬───────────────┐
│  Copper       │ Redstone Blk. │  Copper       │
├───────────────┼───────────────┼───────────────┤
│ Storage Chip  │    Crafter    │  Storage Chip │
├───────────────┼───────────────┼───────────────┤
│  Copper       │  Iron Block   │  Copper       │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                       | ×   |
| ------------ | -------------------------- | --- |
| Copper       | `minecraft:copper_ingot`   | 4   |
| Redstone Blk | `minecraft:redstone_block` | 1   |
| Storage Chip | `vstorage:storage_chip`    | 2   |
| Crafter      | `minecraft:crafter`        | 1   |

A crafter in the middle, which is the honest answer to what an Artisan Bench is — and it no longer eats a Crafting Terminal on the way, because §12's chain (Terminal → Crafting Terminal → Bench) meant a player who wanted the bench had to craft two screens they would then wall up behind it. Its four upgrade slots take the five items in §3.3.

---

#### Salvage Bench

> §4.14 — get something back from worn-out gear, deliberately lossy.

|               |                                                   |
| ------------- | ------------------------------------------------- |
| **Chips**     | 1                                                 |
| **Model**     | `vs_cube_faced` — full cube, oriented             |
| **Overlay**   | `overlay/salvage.png`, **front only**             |
| **Textures**  | `block/base.png` (tinted) + `overlay/salvage.png` |
| **Slim form** | none                                              |

**Shaped** · `recipe/salvage_bench.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Copper     │  Iron Block   │    Copper     │
├───────────────┼───────────────┼───────────────┤
│     Iron      │    Anvil      │     Iron      │
├───────────────┼───────────────┼───────────────┤
│    Copper     │ Storage Chip  │    Copper     │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                     | ×   |
| ------------ | ------------------------ | --- |
| Copper       | `minecraft:copper_ingot` | 4   |
| Iron Block   | `minecraft:iron_block`   | 1   |
| Anvil        | `minecraft:anvil`        | 1   |
| Iron         | `minecraft:iron_ingot`   | 2   |
| Storage Chip | `vstorage:storage_chip`  | 1   |

**Condition:** `vstorage:salvage_enabled` — the recipe does not load without it.

The one block a server can switch off entirely. When `salvageBench.enabled` is false the recipe stops loading, so nobody crafts a block that does nothing.

---

### 2.3 Wireless tier — the amethyst family

#### Resonator

> §4.11 — local wireless range, 32 blocks of it.

|               |                                                     |
| ------------- | --------------------------------------------------- |
| **Chips**     | 1                                                   |
| **Model**     | `vs_cube_faced_all` — full cube                     |
| **Overlay**   | `overlay/resonator.png`, **all six faces**          |
| **Textures**  | `block/base.png` (tinted) + `overlay/resonator.png` |
| **Slim form** | none                                                |

**Shaped** · `recipe/resonator.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Copper     │   Amethyst    │    Copper     │
├───────────────┼───────────────┼───────────────┤
│   Amethyst    │ Amethyst Blk  │   Amethyst    │
├───────────────┼───────────────┼───────────────┤
│    Copper     │ Storage Chip  │    Copper     │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                       | ×   |
| ------------ | -------------------------- | --- |
| Copper       | `minecraft:copper_ingot`   | 4   |
| Amethyst     | `minecraft:amethyst_shard` | 3   |
| Amethyst Blk | `minecraft:amethyst_block` | 1   |
| Storage Chip | `vstorage:storage_chip`    | 1   |

No front face on purpose: its range is a sphere, so a front would be pointing at one of six equally wrong answers.

---

#### Beacon Uplink

> §4.11 — whole-dimension range, for as long as its beacon stands.

|               |                                                  |
| ------------- | ------------------------------------------------ |
| **Chips**     | **2** (1 inherited + 1)                          |
| **Model**     | `vs_cube_faced_all` — full cube                  |
| **Overlay**   | `overlay/uplink.png`, **all six faces**          |
| **Textures**  | `block/base.png` (tinted) + `overlay/uplink.png` |
| **Slim form** | none                                             |

**Shaped** · `recipe/beacon_uplink.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Amethyst Blk  │  Diamond Blk  │ Amethyst Blk  │
├───────────────┼───────────────┼───────────────┤
│    Diamond    │   Resonator   │    Diamond    │
├───────────────┼───────────────┼───────────────┤
│ Amethyst Blk  │ Storage Chip  │ Amethyst Blk  │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                       | ×   |
| ------------ | -------------------------- | --- |
| Amethyst Blk | `minecraft:amethyst_block` | 4   |
| Diamond Blk  | `minecraft:diamond_block`  | 1   |
| Diamond      | `minecraft:diamond`        | 2   |
| Resonator    | `vstorage:resonator`       | 1   |
| Storage Chip | `vstorage:storage_chip`    | 1   |

Eleven diamonds and twenty-three amethyst shards makes this the dearest recipe in the mod by raw material — and it is **still the cheap half**, because it also needs a working beacon beside it, 164 mineral blocks that no recipe expresses and that is the actual tier gate.

---

#### Echo Anchor

> §4.11 — across dimensions, which is why it is made of the deep dark.

|               |                                                  |
| ------------- | ------------------------------------------------ |
| **Chips**     | 1                                                |
| **Model**     | `vs_cube_faced_all` — full cube                  |
| **Overlay**   | `overlay/anchor.png`, **all six faces**          |
| **Textures**  | `block/base.png` (tinted) + `overlay/anchor.png` |
| **Slim form** | none                                             |

**Shaped** · `recipe/echo_anchor.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Amethyst Blk  │  Echo Shard   │ Amethyst Blk  │
├───────────────┼───────────────┼───────────────┤
│  Echo Shard   │  Echo Shard   │  Echo Shard   │
├───────────────┼───────────────┼───────────────┤
│ Amethyst Blk  │ Storage Chip  │ Amethyst Blk  │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                       | ×   |
| ------------ | -------------------------- | --- |
| Amethyst Blk | `minecraft:amethyst_block` | 4   |
| Echo Shard   | `minecraft:echo_shard`     | 4   |
| Storage Chip | `vstorage:storage_chip`    | 1   |

Echo shards are Ancient City loot only, so this is the one block in the mod gated by exploration rather than by mining — four shards you cannot farm, in a cross around a fifth. The four amethyst block corners are what puts it in the wireless family rather than in the fixtures.

---

### 2.4 Fixtures

#### Tool Link

> §4.10 — one adjacent workstation, opened from any terminal on the network.

|               |                                                     |
| ------------- | --------------------------------------------------- |
| **Chips**     | 1                                                   |
| **Model**     | `vs_cube_faced_all` — full cube                     |
| **Overlay**   | `overlay/tool_link.png`, **all six faces**          |
| **Textures**  | `block/base.png` (tinted) + `overlay/tool_link.png` |
| **Slim form** | **Tool Cable** (§2.6)                               |

**Shaped** · `recipe/tool_link.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Copper     │   Amethyst    │    Copper     │
├───────────────┼───────────────┼───────────────┤
│     Iron      │  Iron Block   │     Iron      │
├───────────────┼───────────────┼───────────────┤
│    Copper     │ Storage Chip  │    Copper     │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                       | ×   |
| ------------ | -------------------------- | --- |
| Copper       | `minecraft:copper_ingot`   | 4   |
| Amethyst     | `minecraft:amethyst_shard` | 1   |
| Iron         | `minecraft:iron_ingot`     | 2   |
| Iron Block   | `minecraft:iron_block`     | 1   |
| Storage Chip | `vstorage:storage_chip`    | 1   |

One recipe, not one per station — §4.10 exists to reject an enumerated station list. No front face: which neighbour it adopted is decided by which neighbour has a screen.

---

#### Storage Monitor

> §4.8 — one item's count, on a wall. Thin, so a row of them reads as a label board.

|               |                                                   |
| ------------- | ------------------------------------------------- |
| **Chips**     | 1                                                 |
| **Model**     | `vs_monitor` — plate, `z=14`→`16`                 |
| **Overlay**   | `overlay/monitor.png`, **the two large faces**    |
| **Textures**  | `block/base.png` (tinted) + `overlay/monitor.png` |
| **Slim form** | none — already thin                               |

**Shaped** · `recipe/storage_monitor.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Copper     │  Glass Pane   │    Copper     │
├───────────────┼───────────────┼───────────────┤
│     Iron      │  Item Frame   │     Iron      │
├───────────────┼───────────────┼───────────────┤
│    Copper     │ Storage Chip  │    Copper     │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                     | ×   |
| ------------ | ------------------------ | --- |
| Copper       | `minecraft:copper_ingot` | 4   |
| Glass Pane   | `minecraft:glass_pane`   | 1   |
| Iron         | `minecraft:iron_ingot`   | 2   |
| Item Frame   | `minecraft:item_frame`   | 1   |
| Storage Chip | `vstorage:storage_chip`  | 1   |

**Its edge faces sample only a 2-pixel strip of `base.png`**, so on this block alone the base coat's outer two rows and columns are the whole frame. The count and the assigned item are drawn over the overlay every frame by `StorageMonitorRenderer` — keep the centre of `overlay/monitor.png` quiet.

---

#### Armory Rack

> §4.13 — dense storage for the non-stackables.

|               |                                                |
| ------------- | ---------------------------------------------- |
| **Chips**     | 1                                              |
| **Model**     | `vs_cube_faced` — full cube, oriented          |
| **Overlay**   | `overlay/rack.png`, **front only**             |
| **Textures**  | `block/base.png` (tinted) + `overlay/rack.png` |
| **Slim form** | none                                           |

**Shaped** · `recipe/armory_rack.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Copper     │  Iron Block   │    Copper     │
├───────────────┼───────────────┼───────────────┤
│     Iron      │     Chest     │     Iron      │
├───────────────┼───────────────┼───────────────┤
│    Copper     │ Storage Chip  │    Copper     │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                     | ×   |
| ------------ | ------------------------ | --- |
| Copper       | `minecraft:copper_ingot` | 4   |
| Iron Block   | `minecraft:iron_block`   | 1   |
| Iron         | `minecraft:iron_ingot`   | 2   |
| Chest        | `#chest`                 | 1   |
| Storage Chip | `vstorage:storage_chip`  | 1   |

It has a chip now. It was the only block in the mod whose recipe contained none, and so the only one you could craft and place with no network in the world at all — which cannot be right for a block whose entire function is network storage. See §5.

---

#### Backpack Dock

> §4.9 — one container item, on the network, and visibly in it.

|               |                                                  |
| ------------- | ------------------------------------------------ |
| **Chips**     | 1                                                |
| **Model**     | `vs_dock` — bracket: back plate, two arms, shelf |
| **Overlay**   | `overlay/dock.png`, **the plate's inner face**   |
| **Textures**  | `block/base.png` (tinted) + `overlay/dock.png`   |
| **Slim form** | none                                             |

**Shaped** · `recipe/backpack_dock.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Copper     │    Leather    │    Copper     │
├───────────────┼───────────────┼───────────────┤
│    Leather    │     Chest     │    Leather    │
├───────────────┼───────────────┼───────────────┤
│    Copper     │ Storage Chip  │    Copper     │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                     | ×   |
| ------------ | ------------------------ | --- |
| Copper       | `minecraft:copper_ingot` | 4   |
| Leather      | `minecraft:leather`      | 3   |
| Chest        | `#chest`                 | 1   |
| Storage Chip | `vstorage:storage_chip`  | 1   |

The pack itself is rendered by `BackpackDockRenderer` at two-thirds size, three pixels into the bracket — no texture involved. `overlay/dock.png` is what you see _behind_ it through the gap, so it must read with a backpack sitting in front of it.

---

### 2.5 Automation nodes — the only blocks that move items on their own

#### Import Node

> §4.7 — pulls from the container it faces into the network.

|               |                                                  |
| ------------- | ------------------------------------------------ |
| **Chips**     | 1                                                |
| **Model**     | `vs_cube_faced` — full cube, `ROTATION_FACING`   |
| **Overlay**   | `overlay/import.png`, front — **any of six**     |
| **Textures**  | `block/base.png` (tinted) + `overlay/import.png` |
| **Slim form** | **Import Cable** (§2.6)                          |

**Shaped** · `recipe/import_node.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Copper     │   Redstone    │    Copper     │
├───────────────┼───────────────┼───────────────┤
│     Iron      │    Hopper     │     Iron      │
├───────────────┼───────────────┼───────────────┤
│    Copper     │ Storage Chip  │    Copper     │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                     | ×   |
| ------------ | ------------------------ | --- |
| Copper       | `minecraft:copper_ingot` | 4   |
| Redstone     | `minecraft:redstone`     | 1   |
| Iron         | `minecraft:iron_ingot`   | 2   |
| Hopper       | `minecraft:hopper`       | 1   |
| Storage Chip | `vstorage:storage_chip`  | 1   |

---

#### Export Node

> §4.7 — pushes from the network into the container it faces.

|               |                                                  |
| ------------- | ------------------------------------------------ |
| **Chips**     | 1                                                |
| **Model**     | `vs_cube_faced` — full cube, `ROTATION_FACING`   |
| **Overlay**   | `overlay/export.png`, front — **any of six**     |
| **Textures**  | `block/base.png` (tinted) + `overlay/export.png` |
| **Slim form** | **Export Cable** (§2.6)                          |

**Shaped** · `recipe/export_node.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Copper     │   Redstone    │    Copper     │
├───────────────┼───────────────┼───────────────┤
│     Iron      │    Dropper    │     Iron      │
├───────────────┼───────────────┼───────────────┤
│    Copper     │ Storage Chip  │    Copper     │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                     | ×   |
| ------------ | ------------------------ | --- |
| Copper       | `minecraft:copper_ingot` | 4   |
| Redstone     | `minecraft:redstone`     | 1   |
| Iron         | `minecraft:iron_ingot`   | 2   |
| Dropper      | `minecraft:dropper`      | 1   |
| Storage Chip | `vstorage:storage_chip`  | 1   |

---

#### Stock Node

> §4.7 — keeps a target count of each of several things in the container it faces.

|               |                                                 |
| ------------- | ----------------------------------------------- |
| **Chips**     | **2** (1 inherited + 1)                         |
| **Model**     | `vs_cube_faced` — full cube, `ROTATION_FACING`  |
| **Overlay**   | `overlay/stock.png`, front — **any of six**     |
| **Textures**  | `block/base.png` (tinted) + `overlay/stock.png` |
| **Slim form** | **Stock Cable** (§2.6)                          |

**Shaped** · `recipe/stock_node.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Copper     │  Comparator   │    Copper     │
├───────────────┼───────────────┼───────────────┤
│ Redstone Blk  │  Export Node  │ Redstone Blk  │
├───────────────┼───────────────┼───────────────┤
│    Copper     │ Storage Chip  │    Copper     │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                       | ×   |
| ------------ | -------------------------- | --- |
| Copper       | `minecraft:copper_ingot`   | 4   |
| Comparator   | `minecraft:comparator`     | 1   |
| Redstone Blk | `minecraft:redstone_block` | 2   |
| Export Node  | `vstorage:export_node`     | 1   |
| Storage Chip | `vstorage:storage_chip`    | 1   |

Because these three use `ROTATION_FACING` their overlay is seen from directly above and below as well as from the side — the four-way blocks' fronts never are. Draw all three with no up direction.

---

### 2.6 Cables (§4.16) — six blocks, no art of their own

Every cable is the slim form of a block that already exists — the same marking on a six-pixel core, so a
Link Cable _is_ a Storage Link (§4.16) and earns no art of its own. **What no cable is any more is a recipe-less
mirror of its block.** All six are crafted from materials, and the rule that gets them there is the corner rule
from the top of this page, run backwards:

> **Put a Cable in the corners where a copper ingot would go, and you get four slim ones instead of one cube.**

That is the whole of it. A functional cable's grid is its block's grid with the four copper corners swapped for
four plain Cables and the yield multiplied by four; everything between the corners is untouched, so the two
recipes sit side by side in JEI and read as the same craft at two thicknesses. The corners were always the tier
dial and never carried meaning — this is what that slot is for.

**And the ratio is derived, not chosen.** Four cables come out of the same non-corner materials as one block, so
the conversion between them can only be **four cables to one block, in both directions**. Any other number is
free material: at 2:1 you would craft four cables, convert to two blocks, and have doubled everything but the
corners.

⚠ **The reciprocity is the invariant, not the number 4.** One block in for _n_ cables out means it must take _n_
cables to get the block back. The table this replaces broke that — one block for two cables, one cable back for
one block — which multiplies chips without limit. If a yield changes, both directions change with it.

The **plain Cable is the exception and the primitive**: nothing slimmer exists to put in its corners, so it has
a recipe of its own shape and does not convert with the Storage Trim at all. The five below are built out of it.

**Every functional linking or IO block has a cable form, and nothing else does** — not the hub, not
either terminal, not the benches, the rack, the monitor or the wireless blocks. Those are things you
stand at or look at; a cable is something a run passes through.

#### Cable

> The **Storage Trim's sibling, not its slim form** — same strength, same sound, same tool, same untinted base
> coat, and since neither carries a chip there is nothing to convert between them. It is also the primitive the
> other five cables are crafted out of.

|              |                                                        |
| ------------ | ------------------------------------------------------ |
| **Chips**    | 0 — and no Storage Trim needed either                  |
| **Model**    | `vs_cable` — six-pixel core, an arm per connected face |
| **Overlay**  | _none_                                                 |
| **Textures** | `block/base.png` (tinted)                              |

**Shaped** · yields **16** · `recipe/cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│    Copper     │   Amethyst    │    Copper     │
├───────────────┼───────────────┼───────────────┤
│    Copper     │   Redstone    │    Copper     │
├───────────────┼───────────────┼───────────────┤
│    Copper     │   Amethyst    │    Copper     │
└───────────────┴───────────────┴───────────────┘
```

| Legend   | Item                       | ×   |
| -------- | -------------------------- | --- |
| Copper   | `minecraft:copper_ingot`   | 6   |
| Redstone | `minecraft:redstone`       | 1   |
| Amethyst | `minecraft:amethyst_shard` | 2   |

**This is the vanilla rail recipe with redstone where the stick goes**, and it is deliberate: six ingots in two
columns around a single signal component is the shape Minecraft already uses for _a long run of something you
place by the hundred_, so it needs no explaining. Sixteen out puts a cable at **0.375 copper**, which is the
cheapest block in the mod by an order of magnitude and is the point — §3.2 wants these placed by the hundred and
§10 wants nothing about a big network to feel expensive to build.

**The yield is the dial here, and it is a clean one.** Sixteen is the vanilla answer for wiring (rails, iron bars,
glass panes all yield 16 from six). If it wants to be dearer: **8** halves it to 0.75 copper each — which is
exactly the Storage Trim's _old_ price, before the trim went to copper blocks — and needs no other change. Note
that it is also the corner material for the other five now, so halving it raises all six.

---

#### Link Cable

> The slim form of the **Storage Link**. Same strength, same sound, same tool — only the shape differs.

|              |                                                                  |
| ------------ | ---------------------------------------------------------------- |
| **Chips**    | **⅛** — one chip makes eight of these, against two Storage Links |
| **Model**    | `vs_cable_faced_all` — six-pixel core, an arm per connected face |
| **Overlay**  | `overlay/link.png`, all six of the core                          |
| **Textures** | `block/base.png` (tinted) + `overlay/link.png`                   |

**Shaped** · yields **8** · the Storage Link recipe, with Cables in the corners · `recipe/link_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│     Cable     │  Copper Blk   │     Cable     │
├───────────────┼───────────────┼───────────────┤
│     Chest     │ Storage Chip  │     Chest     │
├───────────────┼───────────────┼───────────────┤
│     Cable     │  Copper Blk   │     Cable     │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                     | ×   |
| ------------ | ------------------------ | --- |
| Cable        | `vstorage:cable`         | 4   |
| Copper Blk   | `minecraft:copper_block` | 2   |
| Chest        | `#chest`                 | 2   |
| Storage Chip | `vstorage:storage_chip`  | 1   |

The Storage Link yields two, so its cable form yields eight — the only one of the five that does. Everything but the corners is the Storage Link's recipe unchanged.

**Shapeless** · yields **4** · from the block · `recipe/link_cable_from_block.json`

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

| Legend       | Item                    | ×   |
| ------------ | ----------------------- | --- |
| Storage Link | `vstorage:storage_link` | 1   |

**Shapeless** · and back again · `recipe/storage_link_from_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│  Link Cable   │  Link Cable   │  Link Cable   │
├───────────────┼───────────────┼───────────────┤
│  Link Cable   │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend     | Item                  | ×   |
| ---------- | --------------------- | --- |
| Link Cable | `vstorage:link_cable` | 4   |

---

#### Tool Cable

> The slim form of the **Tool Link**. Same strength, same sound, same tool — only the shape differs.

|              |                                                                  |
| ------------ | ---------------------------------------------------------------- |
| **Chips**    | **¼** — one chip, four cables                                    |
| **Model**    | `vs_cable_faced_all` — six-pixel core, an arm per connected face |
| **Overlay**  | `overlay/tool_link.png`, all six of the core                     |
| **Textures** | `block/base.png` (tinted) + `overlay/tool_link.png`              |

**Shaped** · yields **4** · the Tool Link recipe, with Cables in the corners · `recipe/tool_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│     Cable     │   Amethyst    │     Cable     │
├───────────────┼───────────────┼───────────────┤
│     Iron      │  Iron Block   │     Iron      │
├───────────────┼───────────────┼───────────────┤
│     Cable     │ Storage Chip  │     Cable     │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                       | ×   |
| ------------ | -------------------------- | --- |
| Cable        | `vstorage:cable`           | 4   |
| Amethyst     | `minecraft:amethyst_shard` | 1   |
| Iron         | `minecraft:iron_ingot`     | 2   |
| Iron Block   | `minecraft:iron_block`     | 1   |
| Storage Chip | `vstorage:storage_chip`    | 1   |

**Shapeless** · yields **4** · from the block · `recipe/tool_cable_from_block.json`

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

| Legend    | Item                 | ×   |
| --------- | -------------------- | --- |
| Tool Link | `vstorage:tool_link` | 1   |

**Shapeless** · and back again · `recipe/tool_link_from_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│  Tool Cable   │  Tool Cable   │  Tool Cable   │
├───────────────┼───────────────┼───────────────┤
│  Tool Cable   │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend     | Item                  | ×   |
| ---------- | --------------------- | --- |
| Tool Cable | `vstorage:tool_cable` | 4   |

---

#### Import Cable

> The slim form of the **Import Node**. Same strength, same sound, same tool — only the shape differs.

|              |                                                              |
| ------------ | ------------------------------------------------------------ |
| **Chips**    | **¼** — one chip, four cables                                |
| **Model**    | `vs_cable_faced` — six-pixel core, an arm per connected face |
| **Overlay**  | `overlay/import.png`, the core's front                       |
| **Textures** | `block/base.png` (tinted) + `overlay/import.png`             |

**Shaped** · yields **4** · the Import Node recipe, with Cables in the corners · `recipe/import_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│     Cable     │   Redstone    │     Cable     │
├───────────────┼───────────────┼───────────────┤
│     Iron      │    Hopper     │     Iron      │
├───────────────┼───────────────┼───────────────┤
│     Cable     │ Storage Chip  │     Cable     │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                    | ×   |
| ------------ | ----------------------- | --- |
| Cable        | `vstorage:cable`        | 4   |
| Redstone     | `minecraft:redstone`    | 1   |
| Iron         | `minecraft:iron_ingot`  | 2   |
| Hopper       | `minecraft:hopper`      | 1   |
| Storage Chip | `vstorage:storage_chip` | 1   |

**This is the cheapest way to own an import face in the mod**, and deliberately so: four of them for one node's materials. §4.16 wants a cable to be the shape you use for a run, so a run has to be cheaper per face than a wall of cubes.

**Shapeless** · yields **4** · from the block · `recipe/import_cable_from_block.json`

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

| Legend      | Item                   | ×   |
| ----------- | ---------------------- | --- |
| Import Node | `vstorage:import_node` | 1   |

**Shapeless** · and back again · `recipe/import_node_from_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Import Cable  │ Import Cable  │ Import Cable  │
├───────────────┼───────────────┼───────────────┤
│ Import Cable  │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend       | Item                    | ×   |
| ------------ | ----------------------- | --- |
| Import Cable | `vstorage:import_cable` | 4   |

---

#### Export Cable

> The slim form of the **Export Node**. Same strength, same sound, same tool — only the shape differs.

|              |                                                              |
| ------------ | ------------------------------------------------------------ |
| **Chips**    | **¼** — one chip, four cables                                |
| **Model**    | `vs_cable_faced` — six-pixel core, an arm per connected face |
| **Overlay**  | `overlay/export.png`, the core's front                       |
| **Textures** | `block/base.png` (tinted) + `overlay/export.png`             |

**Shaped** · yields **4** · the Export Node recipe, with Cables in the corners · `recipe/export_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│     Cable     │   Redstone    │     Cable     │
├───────────────┼───────────────┼───────────────┤
│     Iron      │    Dropper    │     Iron      │
├───────────────┼───────────────┼───────────────┤
│     Cable     │ Storage Chip  │     Cable     │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                    | ×   |
| ------------ | ----------------------- | --- |
| Cable        | `vstorage:cable`        | 4   |
| Redstone     | `minecraft:redstone`    | 1   |
| Iron         | `minecraft:iron_ingot`  | 2   |
| Dropper      | `minecraft:dropper`     | 1   |
| Storage Chip | `vstorage:storage_chip` | 1   |

**Shapeless** · yields **4** · from the block · `recipe/export_cable_from_block.json`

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

| Legend      | Item                   | ×   |
| ----------- | ---------------------- | --- |
| Export Node | `vstorage:export_node` | 1   |

**Shapeless** · and back again · `recipe/export_node_from_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Export Cable  │ Export Cable  │ Export Cable  │
├───────────────┼───────────────┼───────────────┤
│ Export Cable  │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend       | Item                    | ×   |
| ------------ | ----------------------- | --- |
| Export Cable | `vstorage:export_cable` | 4   |

---

#### Stock Cable

> The slim form of the **Stock Node**. Same strength, same sound, same tool — only the shape differs.

|              |                                                                          |
| ------------ | ------------------------------------------------------------------------ |
| **Chips**    | **⅓** — its own chip plus the quarter inside the Export Cable, over four |
| **Model**    | `vs_cable_faced` — six-pixel core, an arm per connected face             |
| **Overlay**  | `overlay/stock.png`, the core's front                                    |
| **Textures** | `block/base.png` (tinted) + `overlay/stock.png`                          |

**Shaped** · yields **4** · the Stock Node recipe, with Cables in the corners · `recipe/stock_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│     Cable     │  Comparator   │     Cable     │
├───────────────┼───────────────┼───────────────┤
│ Redstone Blk  │ Export Cable  │ Redstone Blk  │
├───────────────┼───────────────┼───────────────┤
│     Cable     │ Storage Chip  │     Cable     │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                       | ×   |
| ------------ | -------------------------- | --- |
| Cable        | `vstorage:cable`           | 4   |
| Comparator   | `minecraft:comparator`     | 1   |
| Redstone Blk | `minecraft:redstone_block` | 2   |
| Export Cable | `vstorage:export_cable`    | 1   |
| Storage Chip | `vstorage:storage_chip`    | 1   |

The one place the mirror is not literal: the Stock Node has an **Export Node** in the middle and this has an **Export Cable**, because the slim form of a thing built out of another thing should be built out of that thing's slim form. It is also why this is the only cable whose chip cost is not a clean fraction.

**Shapeless** · yields **4** · from the block · `recipe/stock_cable_from_block.json`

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

| Legend     | Item                  | ×   |
| ---------- | --------------------- | --- |
| Stock Node | `vstorage:stock_node` | 1   |

**Shapeless** · and back again · `recipe/stock_node_from_cable.json`

```text
┌───────────────┬───────────────┬───────────────┐
│  Stock Cable  │  Stock Cable  │  Stock Cable  │
├───────────────┼───────────────┼───────────────┤
│  Stock Cable  │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend      | Item                   | ×   |
| ----------- | ---------------------- | --- |
| Stock Cable | `vstorage:stock_cable` | 4   |

---

## 3. Items

### 3.1 Tools

#### Tuner

> Reveals what a facaded block really is, and pairs blocks that need pairing.

|             |                  |
| ----------- | ---------------- |
| **Stack**   | 1                |
| **Texture** | `item/tuner.png` |
| **Art**     | drawn            |

**Shaped** · `recipe/tuner.json`

```text
┌───────────────┬───────────────┬───────────────┐
│               │   Amethyst    │               │
├───────────────┼───────────────┼───────────────┤
│               │     Iron      │               │
├───────────────┼───────────────┼───────────────┤
│               │     Stick     │               │
└───────────────┴───────────────┴───────────────┘
```

| Legend   | Item                       | ×   |
| -------- | -------------------------- | --- |
| Amethyst | `minecraft:amethyst_shard` | 1   |
| Iron     | `minecraft:iron_ingot`     | 1   |
| Stick    | `minecraft:stick`          | 1   |

---

#### Paint Brush

> §8.3 — dye, facade and per-face overlay hiding. The cheapest tool in the mod, because appearance costs nothing else.

|             |                                             |
| ----------- | ------------------------------------------- |
| **Stack**   | 1                                           |
| **Texture** | `item/paint_brush.png`                      |
| **Art**     | ⚠ **placeholder** — a generated brush shape |

**Shaped** · `recipe/paint_brush.json`

```text
┌───────────────┬───────────────┬───────────────┐
│               │     Wool      │               │
├───────────────┼───────────────┼───────────────┤
│               │    Copper     │               │
├───────────────┼───────────────┼───────────────┤
│               │     Stick     │               │
└───────────────┴───────────────┴───────────────┘
```

| Legend | Item                     | ×   |
| ------ | ------------------------ | --- |
| Wool   | `#minecraft:wool`        | 1   |
| Copper | `minecraft:copper_ingot` | 1   |
| Stick  | `minecraft:stick`        | 1   |

A scroll wheel on it opens the face screen (§8.3), which is worth knowing before repricing it: it is not a decoration tool, it is the whole cosmetic system's only entry point.

---

#### Storage Manual

> The in-game manual, with an index and refusal reasons in red.

|             |                           |
| ----------- | ------------------------- |
| **Stack**   | 1                         |
| **Texture** | `item/storage_manual.png` |
| **Art**     | drawn                     |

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

| Legend       | Item                    | ×   |
| ------------ | ----------------------- | --- |
| Book         | `minecraft:book`        | 1   |
| Storage Chip | `vstorage:storage_chip` | 1   |

---

#### Config Card

> Copies one block's settings to another.

|             |                        |
| ----------- | ---------------------- |
| **Stack**   | 16                     |
| **Texture** | `item/config_card.png` |
| **Art**     | drawn                  |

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

| Legend       | Item                    | ×   |
| ------------ | ----------------------- | --- |
| Paper        | `minecraft:paper`       | 4   |
| Storage Chip | `vstorage:storage_chip` | 1   |

Four per craft and stacks to sixteen — the only item in the mod priced as a consumable.

---

### 3.2 Wireless terminals

#### Wireless Terminal

> §4.12 — the terminal, in your hand, inside a Resonator's radius or an Uplink's dimension.

|             |                              |
| ----------- | ---------------------------- |
| **Stack**   | 1                            |
| **Texture** | `item/wireless_terminal.png` |
| **Art**     | drawn                        |

**Shaped** · `recipe/wireless_terminal.json`

```text
┌───────────────┬───────────────┬───────────────┐
│               │  Ender Pearl  │               │
├───────────────┼───────────────┼───────────────┤
│ Amethyst Blk  │ Storage Term. │ Amethyst Blk  │
├───────────────┼───────────────┼───────────────┤
│               │ Storage Chip  │               │
└───────────────┴───────────────┴───────────────┘
```

| Legend        | Item                        | ×   |
| ------------- | --------------------------- | --- |
| Ender Pearl   | `minecraft:ender_pearl`     | 1   |
| Amethyst Blk  | `minecraft:amethyst_block`  | 2   |
| Storage Term. | `vstorage:storage_terminal` | 1   |
| Storage Chip  | `vstorage:storage_chip`     | 1   |

---

#### Wireless Crafting Terminal

> §4.12 — an upgrade of the plain one, deliberately not a parallel branch.

|             |                                                                   |
| ----------- | ----------------------------------------------------------------- |
| **Stack**   | 1                                                                 |
| **Texture** | `item/wireless_crafting_terminal.png`                             |
| **Art**     | ⚠ **placeholder** — byte-for-byte copy of `wireless_terminal.png` |

**Shaped** · `recipe/wireless_crafting_terminal.json`

```text
┌───────────────┬───────────────┬───────────────┐
│               │ Crafting Tbl  │               │
├───────────────┼───────────────┼───────────────┤
│               │ Wireless Trm  │               │
├───────────────┼───────────────┼───────────────┤
│               │ Storage Chip  │               │
└───────────────┴───────────────┴───────────────┘
```

| Legend       | Item                         | ×   |
| ------------ | ---------------------------- | --- |
| Crafting Tbl | `#crafting_table`            | 1   |
| Wireless Trm | `vstorage:wireless_terminal` | 1   |
| Storage Chip | `vstorage:storage_chip`      | 1   |

**The two sit in the same hotbar and are currently the same sprite.** This is the single worst art problem in the mod: it is not an approximation, it is the wrong picture.

---

### 3.3 Crafting upgrades — the Artisan Bench's four slots

#### Sub-recipe Upgrade

> Lets the planner craft an ingredient it is missing rather than giving up.

|                  |                               |
| ---------------- | ----------------------------- |
| **Max in bench** | 1                             |
| **Texture**      | `item/sub_recipe_upgrade.png` |
| **Art**          | drawn                         |

**Shapeless** · `recipe/sub_recipe_upgrade.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Storage Chip  │   Amethyst    │   Bookshelf   │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend       | Item                       | ×   |
| ------------ | -------------------------- | --- |
| Storage Chip | `vstorage:storage_chip`    | 1   |
| Amethyst     | `minecraft:amethyst_shard` | 1   |
| Bookshelf    | `minecraft:bookshelf`      | 1   |

---

#### Substitution Upgrade

> Lets the planner take any member of a tag where the recipe named one item.

|                  |                                 |
| ---------------- | ------------------------------- |
| **Max in bench** | 1                               |
| **Texture**      | `item/substitution_upgrade.png` |
| **Art**          | drawn                           |

**Shapeless** · `recipe/substitution_upgrade.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Storage Chip  │   Amethyst    │  Lapis Block  │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend       | Item                       | ×   |
| ------------ | -------------------------- | --- |
| Storage Chip | `vstorage:storage_chip`    | 1   |
| Amethyst     | `minecraft:amethyst_shard` | 1   |
| Lapis Block  | `minecraft:lapis_block`    | 1   |

---

#### Speed Upgrade

> More crafts per tick.

|                  |                          |
| ---------------- | ------------------------ |
| **Max in bench** | **3**                    |
| **Texture**      | `item/speed_upgrade.png` |
| **Art**          | drawn                    |

**Shapeless** · `recipe/speed_upgrade.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Storage Chip  │   Amethyst    │ Redstone Blk  │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend       | Item                       | ×   |
| ------------ | -------------------------- | --- |
| Storage Chip | `vstorage:storage_chip`    | 1   |
| Amethyst     | `minecraft:amethyst_shard` | 1   |
| Redstone Blk | `minecraft:redstone_block` | 1   |

The only stackable upgrade, so its price is paid up to three times — and at a redstone block each it is already the second-dearest.

---

#### Bulk Upgrade

> Bigger batches per craft.

|                  |                         |
| ---------------- | ----------------------- |
| **Max in bench** | 1                       |
| **Texture**      | `item/bulk_upgrade.png` |
| **Art**          | drawn                   |

**Shapeless** · `recipe/bulk_upgrade.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Storage Chip  │   Amethyst    │ Copper Block  │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend       | Item                       | ×   |
| ------------ | -------------------------- | --- |
| Storage Chip | `vstorage:storage_chip`    | 1   |
| Amethyst     | `minecraft:amethyst_shard` | 1   |
| Copper Block | `minecraft:copper_block`   | 1   |

---

#### Workstation Upgrade

> Lets the bench drive an adjacent workstation.

|                  |                                |
| ---------------- | ------------------------------ |
| **Max in bench** | 1                              |
| **Texture**      | `item/workstation_upgrade.png` |
| **Art**          | drawn                          |

**Shapeless** · `recipe/workstation_upgrade.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Storage Chip  │   Amethyst    │  Iron Block   │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend       | Item                       | ×   |
| ------------ | -------------------------- | --- |
| Storage Chip | `vstorage:storage_chip`    | 1   |
| Amethyst     | `minecraft:amethyst_shard` | 1   |
| Iron Block   | `minecraft:iron_block`     | 1   |

Five upgrades, five identical shapes: **chip + amethyst shard + one mineral block's worth**. The old set ran from a single book to an iron block, roughly 9× apart, for four slots that gate broadly equal value; the block requirement closes that to about 3×, and the amethyst shard is what makes them read as this mod's upgrades rather than as five unrelated crafts. Speed is still the one you buy three of, so its redstone block is paid three times over. See §6.

---

### 3.4 Compat

#### Backpack Terminal Upgrade

> Puts the terminal inside a Sophisticated backpack.

|             |                                      |
| ----------- | ------------------------------------ |
| **Stack**   | —                                    |
| **Texture** | `item/backpack_terminal_upgrade.png` |
| **Art**     | drawn                                |

**Shapeless** · `recipe/backpack_terminal_upgrade.json`

```text
┌───────────────┬───────────────┬───────────────┐
│ Upgrade Base  │ Storage Chip  │ Amethyst Blk  │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
├───────────────┼───────────────┼───────────────┤
│               │               │               │
└───────────────┴───────────────┴───────────────┘
```

_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._

| Legend       | Item                       | ×   |
| ------------ | -------------------------- | --- |
| Upgrade Base | `#vstorage:upgrade_base`   | 1   |
| Storage Chip | `vstorage:storage_chip`    | 1   |
| Amethyst Blk | `minecraft:amethyst_block` | 1   |

**Condition:** `neoforge:mod_loaded` (`sophisticatedcore`) — the recipe does not load without it.

`#vstorage:upgrade_base` is `sophisticatedbackpacks:upgrade_base` + `sophisticatedstorage:upgrade_base`, both optional — so with neither mod present the tag is empty and the recipe cannot be crafted even if the mod-loaded condition somehow passed.

---

## 4. Uncraft recipes (§4.15)

Not crafting-table recipes — these are `vstorage:uncraft`, the Salvage Bench's data-driven half. Nine files, all
the same shape:

| Input                            | Output                         | Tier material returned      |
| -------------------------------- | ------------------------------ | --------------------------- |
| `minecraft:netherite_axe`        | `minecraft:diamond_axe`        | `minecraft:netherite_ingot` |
| `minecraft:netherite_boots`      | `minecraft:diamond_boots`      | `minecraft:netherite_ingot` |
| `minecraft:netherite_chestplate` | `minecraft:diamond_chestplate` | `minecraft:netherite_ingot` |
| `minecraft:netherite_helmet`     | `minecraft:diamond_helmet`     | `minecraft:netherite_ingot` |
| `minecraft:netherite_hoe`        | `minecraft:diamond_hoe`        | `minecraft:netherite_ingot` |
| `minecraft:netherite_leggings`   | `minecraft:diamond_leggings`   | `minecraft:netherite_ingot` |
| `minecraft:netherite_pickaxe`    | `minecraft:diamond_pickaxe`    | `minecraft:netherite_ingot` |
| `minecraft:netherite_shovel`     | `minecraft:diamond_shovel`     | `minecraft:netherite_ingot` |
| `minecraft:netherite_sword`      | `minecraft:diamond_sword`      | `minecraft:netherite_ingot` |

Every one carries `neoforge:conditions: [vstorage:salvage_enabled]` and
`blocked_by: [minecraft:container, minecraft:bundle_contents]` — a shulker box with contents is never salvaged,
which is §5.6 (reject, never void) applied to a block whose whole job is destroying items.

**This is the entire uncraft table, and the verdict is that netherite-only is a stub rather than a design.**
The bench costs a chip, an iron block, two iron and four copper, and §4.14's pitch is getting something back from
worn-out gear — which nobody reaches for once, at netherite, having already passed every tier where salvage would
have mattered. The ladder wants two more rungs, in the same nine shapes and the same one-material-back form:

| Tier to add | Input                   | Output               | Returns                   |
| ----------- | ----------------------- | -------------------- | ------------------------- |
| Diamond     | `minecraft:diamond_<x>` | `minecraft:iron_<x>` | `minecraft:diamond` ×1    |
| Iron        | `minecraft:iron_<x>`    | — (consumed)         | `minecraft:iron_ingot` ×1 |

That is 18 more files for the nine tool and armour shapes, taking the table from 9 to 27 and the repo from 51
recipe files to 69. **Not written** — the grids above were the ask, and this is a data decision with a
progression consequence (an iron rung makes early salvage worth building, which changes what the bench is for).
Flagging it rather than doing it.

---

## 5. Where the recipes and the spec disagree

**The direction has reversed.** `OVERVIEW §12` used to be the design table and the grids were what had drifted
from it; after this rebalance the grids _are_ the design and **§12 is the stale half — every row of it, not five.**
The replacement table is at the end of this section, ready to paste.

Four of §12's rows were design claims rather than prices, and each needed a verdict rather than a new number.
Decided:

**Nodes are not link-derived — §12 loses.** §12 makes every IO block _a Storage Link plus a vanilla mover_, so
that every point where items enter or leave the network is visibly a link underneath. Good prose, wrong mechanism:
a Storage Link's job is to **adopt the whole touching mass of chests and barrels it is placed against** (§4.2),
and a node's job is to move items through one face. A Link in the recipe promises an adoption that never happens,
and the Tuner will not show one. It is also absurd by materials now that a Link contains a chest — an Import Node
already contains a hopper, which contains a chest, so §12's version puts **two chests in every import**. Nodes are
chip + mover + copper, in the same shape as everything else.

**Stock Node stays a tier above Export — §12 wins.** The one §12 row worth keeping, and the only node that earns
it: Stock is the node that holds target counts and computes deltas (§4.7, `NodeMath`), so it is built from a
finished Export Node plus the comparator that reads a count. Two chips against the other nodes' one, and the two
redstone blocks on its flanks are there to say _this one does arithmetic_.

**Armory Rack gets a chip — §12 wins.** It was the only block in the mod whose recipe contained none, and so the
only one you could craft and place with no network in the world at all. A block whose entire function is network
storage cannot be the one block not gated on the network.

**Storage Monitor takes the item frame but not the Storage Link — split.** §12's item frame is the readable half
and is now in the recipe, because a monitor genuinely _is_ an item frame with a network behind it. The Storage
Link is not, for the same reason as the nodes — and §4.8 has these placed in rows as a label board, so a chest
per monitor would price a label board like a warehouse.

### The replacement for `OVERVIEW §12`

Paste over §12's table. Everything here is what the grids above say; nothing is rounded.

| Item                           | Sketch                                                                                                                                                                |
| ------------------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Storage Chip**               | amethyst shard + copper ingot + redstone                                                                                                                              |
| Storage Trim ×4                | 4 copper blocks + 4 copper nuggets + redstone                                                                                                                         |
| Storage Link ×2                | 2 copper blocks + 4 iron + 2 chests + chip                                                                                                                            |
| **Network Hub**                | **4 chips** + 2 redstone blocks + copper block + diamond + amethyst block                                                                                             |
| Storage Terminal               | chest + chip + comparator + 2 redstone + 4 copper                                                                                                                     |
| Crafting Terminal              | Storage Terminal + crafting table + chip + 2 redstone + 4 copper                                                                                                      |
| Artisan Bench                  | crafter + 2 chips + redstone block + iron block + 4 copper                                                                                                            |
| Salvage Bench                  | grindstone + iron block + 2 iron + chip + 4 copper                                                                                                                    |
| Resonator                      | amethyst block + 3 amethyst shards + chip + 4 copper                                                                                                                  |
| Beacon Uplink                  | Resonator + diamond block + 2 diamonds + 4 amethyst blocks + chip (plus the beacon: 164 mineral blocks)                                                               |
| Echo Anchor                    | 4 echo shards + 4 amethyst blocks + chip                                                                                                                              |
| Tool Link                      | iron block + 2 iron + amethyst shard + chip + 4 copper (one recipe — see §4.10 on why not per station)                                                                |
| Storage Monitor                | item frame + glass pane + 2 iron + chip + 4 copper                                                                                                                    |
| Armory Rack                    | chest + iron block + 2 iron + chip + 4 copper                                                                                                                         |
| Backpack Dock                  | chest + 3 leather + chip + 4 copper                                                                                                                                   |
| Import / Export Node           | hopper / dropper + 2 iron + redstone + chip + 4 copper                                                                                                                |
| Stock Node                     | Export Node + comparator + 2 redstone blocks + chip + 4 copper                                                                                                        |
| Tuner                          | amethyst shard + iron ingot + stick, in a column                                                                                                                      |
| Paint Brush                    | any wool + copper ingot + stick, in a column (§8.3 — still the cheapest tool in the mod)                                                                              |
| Storage Manual                 | book + chip                                                                                                                                                           |
| Config Card ×4                 | 4 paper + chip                                                                                                                                                        |
| Wireless Terminal              | Storage Terminal + ender pearl + 2 amethyst blocks + chip                                                                                                             |
| Wireless Crafting Terminal     | Wireless Terminal + crafting table + chip (§4.12 — an upgrade of the plain one, not a parallel branch)                                                                |
| The five crafting upgrades     | chip + amethyst shard + bookshelf / lapis block / redstone block / copper block / iron block                                                                          |
| Backpack Terminal Upgrade      | Sophisticated upgrade base + chip + amethyst block                                                                                                                    |
| **Cable** (§4.16)              | 6 copper ingots around 1 redstone → **16** — the rail shape, and no conversion with the Storage Trim                                                                  |
| **The five functional cables** | **their block's recipe with Cables in the corners, four out** (the Link's eight), and a 4:1 conversion with the block both ways — Link, Tool Link and the three nodes |

§12's closing line — _"Trims are deliberately cheap. The real gates are the hub, the Tool Links, and the beacon
tier"_ — is now half true and needs rewriting with it. The hub and the beacon tier are still the gates; the Tool
Link is no dearer than the Salvage Bench; and trims are **not** cheap any more. See §6.

---

## 6. Cost, sorted cheapest first

Everything reduced to raw materials. Chests and crafting tables expanded to planks; vanilla intermediates left
whole where they have a cost story of their own (grindstone, hopper, dropper, comparator, crafter, item frame,
bookshelf, beacon). A chip is one amethyst + one copper + one redstone on top of whatever the row says.

| Thing                      | Raw cost                                                                     | Chips          |
| -------------------------- | ---------------------------------------------------------------------------- | -------------- |
| **Cable ×16**              | 6 copper + 1 redstone — **0.375 copper each**                                | 0              |
| Import Cable ×4            | 4 Cable + 2 iron + 1 redstone + 1 hopper                                     | 1 (**¼ each**) |
| Export Cable ×4            | 4 Cable + 2 iron + 1 redstone + 1 dropper                                    | 1 (**¼ each**) |
| Link Cable ×8              | 4 Cable + 18 copper + 16 planks                                              | 1 (**⅛ each**) |
| Tool Cable ×4              | 4 Cable + 11 iron + 1 amethyst                                               | 1 (**¼ each**) |
| Stock Cable ×4             | 4 Cable + 18 redstone + 1 comparator + 1 Export Cable                        | 1 (**⅓ each**) |
| Paint Brush                | 1 stick + 1 copper + 1 wool                                                  | 0              |
| Tuner                      | 1 stick + 1 iron + 1 amethyst                                                | 0              |
| **Storage Chip**           | 1 amethyst + 1 copper + 1 redstone                                           | —              |
| Config Card ×4             | 4 paper                                                                      | 1 (¼ each)     |
| Storage Manual             | 1 book                                                                       | 1              |
| Sub-recipe upgrade         | 1 bookshelf + 1 amethyst                                                     | 1              |
| Bulk upgrade               | 9 copper + 1 amethyst                                                        | 1              |
| Substitution upgrade       | 9 lapis + 1 amethyst                                                         | 1              |
| Speed upgrade              | 9 redstone + 1 amethyst                                                      | 1 (**×3**)     |
| Workstation upgrade        | 9 iron + 1 amethyst                                                          | 1              |
| Backpack Dock              | 4 copper + 8 planks + 3 leather                                              | 1              |
| Storage Monitor            | 4 copper + 2 iron + 1 glass pane + 1 item frame                              | 1              |
| Export Node                | 4 copper + 2 iron + 1 redstone + 1 dropper                                   | 1              |
| Storage Terminal           | 4 copper + 8 planks + 2 redstone + 1 comparator                              | 1              |
| Import Node                | 4 copper + 2 iron + 1 redstone + 1 hopper                                    | 1              |
| Resonator                  | 4 copper + 7 amethyst                                                        | 1              |
| Backpack Terminal Upgrade  | 1 Sophisticated upgrade base + 4 amethyst                                    | 1              |
| **Storage Trim ×4**        | **36 copper** + 4 copper nuggets + 1 redstone                                | 0              |
| **Storage Link ×2**        | **18 copper** + 4 iron + 16 planks                                           | 1 (**½ each**) |
| Armory Rack                | 4 copper + 11 iron + 8 planks                                                | 1              |
| Salvage Bench              | 4 copper + 11 iron + 1 grindstone                                            | 1              |
| Tool Link                  | 4 copper + 11 iron + 1 amethyst                                              | 1              |
| Crafting Terminal          | 8 copper + 12 planks + 4 redstone + 1 comparator                             | **2**          |
| Artisan Bench              | 4 copper + 9 iron + 9 redstone + 1 crafter                                   | **2**          |
| Stock Node                 | 8 copper + 2 iron + 20 redstone + 1 dropper + 1 comparator                   | **2**          |
| Wireless Terminal          | 4 copper + 8 planks + 2 redstone + 1 comparator + 8 amethyst + 1 ender pearl | **2**          |
| Echo Anchor                | 16 amethyst + 4 echo shards **+ an Ancient City**                            | 1              |
| Wireless Crafting Terminal | + 4 planks on the Wireless Terminal                                          | **3**          |
| **Network Hub**            | 9 copper + 18 redstone + 4 amethyst + 1 diamond                              | **4**          |
| **Beacon Uplink**          | 4 copper + 23 amethyst + 11 diamonds **+ a standing beacon**                 | **2**          |

### What this column says about progression

**The chip curve now runs 0 → ⅛ → ¼ → ⅓ → ½ → 1 → 2 → 4.** Before the rebalance twenty of twenty-three blocks
sat at exactly one chip and the doc's complaint here was that three tiers across twenty-three blocks is flat.
There are eight steps now — the cables opened up everything below one — and the top one still has exactly one
occupant:

| Chips | What sits there                                                                                                                   |
| ----- | --------------------------------------------------------------------------------------------------------------------------------- |
| **0** | Storage Trim, plain Cable                                                                                                         |
| **⅛** | Link Cable — the cheapest way to own anything on the network                                                                      |
| **¼** | Tool Cable, Import Cable, Export Cable                                                                                            |
| **⅓** | Stock Cable                                                                                                                       |
| **½** | Storage Link — one chip, two blocks                                                                                               |
| **1** | Storage Terminal, Salvage Bench, Resonator, Echo Anchor, Tool Link, Monitor, Armory Rack, Backpack Dock, Import Node, Export Node |
| **2** | Crafting Terminal, Artisan Bench, Beacon Uplink, Stock Node                                                                       |
| **4** | **Network Hub**, alone                                                                                                            |

**Every cable is a quarter of its cube, and that is the design rather than a discount.** §4.16's argument is
that a cable is the shape you use for a _run_ and a cube is the shape you use for a _point_, so a run has to be
cheaper per face or nobody would ever build one. Four out of the same non-corner materials is what makes a
hundred-block import bus affordable, and it is also what fixes the conversion at 4:1 (§2.6). The plain Cable is
the only one that pays nothing, because the Storage Trim it stands beside pays nothing either.

The Hub being alone at 4 is the point: it is the one block nothing works without (§4.1), so it should be the one
recipe a player has to save up for, and the four chips in its corners say so at a glance in JEI.

**Copper is the mod's structural material, iron the mid tier, amethyst and diamond the late one.** Every working
block has four copper in its corners; the blocks that hold or move things add iron; the wireless family is priced
in amethyst blocks and the Uplink in diamonds. Redstone is reserved for the things that _signal_ — the terminals'
flanks, the nodes' top slot, and both blocks that do arithmetic (the Hub's redstone blocks, the Stock Node's).

**⚠ The Storage Trim is the biggest change in this sheet, and it wants a second look.** It went from 6 copper
ingots for eight trims to four copper blocks for four — **0.75 copper each to 9 copper each, twelve times
dearer**. §3.2 has these placed by the hundred and both §12 and §7.4 call them deliberately cheap and deliberately
quiet; a hundred-trim run is now a hundred copper blocks. Copper is abundant enough in 26.x that this may be
exactly the intended answer — bulk copper is what copper is for — but it is the one row where the price and the
stated design intent point in opposite directions. If it should come back down, the handle is the corner dial:
copper **ingots** in the edges instead of blocks, keeping the ×4 yield, puts it at 1.25 copper each.

**The upgrades are equalised.** All five are now a mineral block's worth plus a chip plus an amethyst, so the
spread is about 3× (a bookshelf against nine iron) rather than the 9× it was (one book against nine iron). Speed
is still the only stackable one, so its nine redstone is paid three times for a full bench.

**The Beacon Uplink's recipe is still not its price**, and it is now the dearest recipe in the mod by raw
material as well — eleven diamonds and twenty-three amethyst shards, on top of a beacon's 164 mineral blocks.
Anyone reading the grid alone will still misjudge that tier, but at least the grid no longer undersells it.

**Two blocks are gated by something no grid can show.** The Echo Anchor needs four echo shards, which are Ancient
City loot and cannot be farmed; the Beacon Uplink needs a beacon standing beside it. Those are the only two
places in the mod where the gate is not a material, and both are in the wireless family.

---

## 7. Texture worklist

### 7.1 Block textures — 17 files, every one a placeholder

There is **one base coat plus sixteen role overlays**, and a new block costs exactly one new file. `base.png` is
the old `storage_trim.png` unchanged; each overlay is the pixels of an old decorated face minus that block's own
plain side. That derivation is why the opacity column is the useful signal: **an overlay that came out nearly
opaque is not a decoration, it is the old texture with a hole punched in it.**

| File                    | Block(s)                   | Faces                          | Opacity  | Draw order                                                                                                            |
| ----------------------- | -------------------------- | ------------------------------ | -------- | --------------------------------------------------------------------------------------------------------------------- |
| `overlay/monitor.png`   | Storage Monitor            | the two large faces            | **100%** | **1st** — no base coat shows through at all. Keep the centre quiet: a count and an item are drawn over it every frame |
| `overlay/anchor.png`    | Echo Anchor                | all six                        | **100%** | **2nd** — same problem, no split has happened yet                                                                     |
| `overlay/bench.png`     | Artisan Bench              | front                          | **79%**  | **3rd**                                                                                                               |
| `overlay/hub.png`       | Network Hub                | all six                        | 62%      |                                                                                                                       |
| `overlay/uplink.png`    | Beacon Uplink              | all six                        | 59%      | must not be mistakable for `resonator` — one has a radius, the other works anywhere                                   |
| `overlay/tool_link.png` | Tool Link, Tool Cable      | all six                        | 56%      |                                                                                                                       |
| `overlay/resonator.png` | Resonator                  | all six                        | 56%      | see `uplink`                                                                                                          |
| `overlay/terminal.png`  | Storage Terminal           | front                          | 55%      | one of the four that share a base coat exactly                                                                        |
| `overlay/crafting.png`  | Crafting Terminal          | front                          | 55%      | same four                                                                                                             |
| `overlay/salvage.png`   | Salvage Bench              | front                          | 45%      | same four                                                                                                             |
| `overlay/import.png`    | Import Node, Import Cable  | front — **any of six**         | 44%      | seen from directly above and below                                                                                    |
| `overlay/export.png`    | Export Node, Export Cable  | front — **any of six**         | 44%      | same                                                                                                                  |
| `overlay/stock.png`     | Stock Node, Stock Cable    | front — **any of six**         | 44%      | same                                                                                                                  |
| `overlay/dock.png`      | Backpack Dock              | the plate's inner face         | 41%      | a backpack renders in front of it                                                                                     |
| `overlay/rack.png`      | Armory Rack                | front                          | 33%      |                                                                                                                       |
| `overlay/link.png`      | Storage Link, Link Cable   | all six                        | 14%      | the thinnest, and correctly so                                                                                        |
| `block/base.png`        | **every block in the mod** | all six, tinted `tintindex: 0` | —        | **last, once the recipes settle** — it is the whole set at once, and redrawing it redraws everything                  |

### 7.2 Rules that constrain the art

- **Draw the base coat undyed** — greyscale or near it. It carries the tint index and the dye is multiplied over
  it at render time; a base coat that is already strongly coloured cannot be dyed convincingly.
- **Overlays carry no tint** and are the half allowed to be saturated. A dyed terminal tints its frame and keeps
  its screen the colour it was drawn. That split is the entire point.
- **Leave alpha in every overlay.** Full coverage kills the base coat, kills the dye, and kills every facade
  underneath — the block goes back to owning its whole appearance, which is what §8.1 undid.
- **The overlay is where a block's identity lives.** Terminal, Crafting Terminal, Artisan Bench and Salvage
  Bench share a base coat _exactly_. Nothing else tells them apart, at 16×16, with alpha, over a background they
  do not control, from eight blocks away.
- **`base.png`'s outer two rows and columns are the Storage Monitor's frame edge.** That border has to work as a
  frame as well as as part of a full face.
- **Storage Trim and the plain Cable have no overlay.** Base coat only — which is what wiring should look like
  and what makes a facade read best.

### 7.3 Item textures — 13 files, 2 knowingly wrong

| File                                  | Status                                                                                                                                                        |
| ------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `item/wireless_crafting_terminal.png` | ⚠ **byte-for-byte copy of `wireless_terminal.png`.** The two sit in the same hotbar and must be distinguishable at a glance. The worst art problem in the mod |
| `item/paint_brush.png`                | ⚠ a crude generated brush shape. Reads as a brush and as nothing else in the mod — enough to test with, not enough to ship                                    |
| `item/storage_chip.png`               | drawn                                                                                                                                                         |
| `item/storage_manual.png`             | drawn                                                                                                                                                         |
| `item/tuner.png`                      | drawn                                                                                                                                                         |
| `item/config_card.png`                | drawn                                                                                                                                                         |
| `item/wireless_terminal.png`          | drawn                                                                                                                                                         |
| `item/backpack_terminal_upgrade.png`  | drawn                                                                                                                                                         |
| `item/sub_recipe_upgrade.png`         | drawn — the five upgrades must be told apart in a four-slot row                                                                                               |
| `item/substitution_upgrade.png`       | drawn — same                                                                                                                                                  |
| `item/speed_upgrade.png`              | drawn — same                                                                                                                                                  |
| `item/bulk_upgrade.png`               | drawn — same                                                                                                                                                  |
| `item/workstation_upgrade.png`        | drawn — same                                                                                                                                                  |

### 7.4 Model work proposed but not built (`TEXTURES.md` §4)

None of these needs a new texture.

| Block                        | Proposal                                                                                                                                                              | Cost                      |
| ---------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------- |
| Storage Monitor              | recess the frame and float the item a pixel proud, like an item frame, so a wall of them reads across a room                                                          | template edit             |
| Artisan Bench, Salvage Bench | a raised top and visible legs, so they read as furniture rather than as cubes with a picture of a workbench on one side                                               | 1 new template + 2 models |
| Backpack Dock                | **done** — `vs_dock`, plus the pack rendered inside it                                                                                                                | —                         |
| Storage Trim                 | **leave it a cube, deliberately.** It is placed by the hundred, it takes facades, and its job is to be quiet. Depth would fight every facade and cost a mesh per trim | —                         |

---

## 8. Where to change what

| Change                                      | File                                                                      | Then                                               |
| ------------------------------------------- | ------------------------------------------------------------------------- | -------------------------------------------------- |
| A recipe                                    | `src/main/java/vstorage/data/VSRecipes.java`                              | `./gradlew runServerData`, commit `src/generated/` |
| A block's material, hardness, sound         | `src/main/java/vstorage/registry/VSBlocks.java`                           | `./gradlew compileJava`                            |
| An item's stack size                        | `src/main/java/vstorage/registry/VSItems.java`                            | `./gradlew compileJava`                            |
| Which template or overlay a block uses      | `src/main/java/vstorage/data/VSModels.java`                               | `./gradlew runData`, commit `src/generated/`       |
| A template's geometry                       | `src/main/resources/assets/vstorage/models/block/vs_*.json`               | nothing — hand-written, not generated              |
| A texture                                   | `src/main/resources/assets/vstorage/textures/{block,block/overlay,item}/` | nothing — no datagen involved                      |
| The design table these are measured against | `docs/OVERVIEW.md` §12                                                    | update §5 above                                    |

⚠ **Never run datagen with a dev client open.** Phase 2 lost three test results to it: the client had the new
generated data and the old compiled classes, `minecraft:mineable/pickaxe` failed to load entirely, and nothing in
the world could be mined.
