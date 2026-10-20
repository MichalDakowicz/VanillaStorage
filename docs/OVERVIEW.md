# Vanilla Storage — Design Overview

**Mod id:** `vstorage` · **Display name:** Vanilla Storage
**Target:** Minecraft 26.2 (Java) / NeoForge 26.2.x · single-player + dedicated server
**Genre:** vanilla-styled logistics — networked storage access, no tech-mod framing

---

## 1. Pitch

Tom's Simple Storage gives you a terminal and wires. Refined Storage gives you a real logistics
network but replaces your chests with drives, energy, and machines.

Vanilla Storage sits deliberately in between: **the network capability of Refined Storage, the
vanilla physicality of Tom's.** Storage stays chests, barrels, and Sophisticated Storage limited
barrels sitting in a room. Containers that touch each other are already one storage cluster; a
single link block puts the whole cluster on the network; trims bridge clusters that stand apart.
One terminal searches, withdraws, deposits, and crafts against all of it — with real insert and
extract routing, priorities, filters, and a configuration screen you never have to walk to.

### Non-goals (hard rules)

| Not in the mod | Why |
| --- | --- |
| Energy / power / FE | Breaks vanilla feel, adds a second progression system |
| Storage disks / cells / "disk space" | Capacity must be the containers you actually built |
| Machines, processing chains, multiblocks | That is AE2/RS territory |
| Channels / bandwidth bookkeeping | Punishes building, no fun payoff |
| Glowing sci-fi textures | Art direction is vanilla 16×: wood, copper, iron |
| Wrench-walking to configure **settings** | All tuning happens in one screen (§6). Sole exception: the Tuner cuts and restores a cable's connections (§4.16), which is *topology* rather than a setting — where wiring runs cannot be edited from a list of clusters, because the answer is a place |

Unlimited range and cross-dimension access are **in scope**, but gated behind a real vanilla
build cost — see §4.11.

### Pillars

1. **Vanilla materially** — wood, iron, copper, redstone, amethyst, beacons. No new ore, no tiers.
2. **Powerful logically** — priorities, filters, sub-recipe crafting, remote tool blocks.
3. **Zero-config default that is already correct** — drawer-first insert works out of the box.
4. **One configuration surface** — the Hub screen, visual and clickable, never a handheld wrench.
5. **It should look like it shipped with the game** — trim-style camouflage, wood variants, dyes.
6. **It must never be the reason a server lags** — see §10.

---

## 2. Feature comparison

| Capability | Tom's Simple Storage | Refined Storage | **Vanilla Storage** |
| --- | --- | --- | --- |
| Storage medium | real containers | disks / cells | **real containers, auto-clustered** |
| Energy | none | required | **none** |
| Wiring per container | one connector per container | one per drive | **one link per touching cluster** |
| Per-inventory priority | global / trim only | per-drive | **per-cluster insert *and* extract priority, drag-ordered in GUI** |
| Item reserves | no | no | **per-item, network-wide, with confirm-to-break** |
| Auto-routing (drawer-first) | no | partial | **yes — two-pass, container-type defaults** |
| Autocrafting | no | full patterns + machines | **upgrade-gated, vanilla recipes, player picks the sub-recipe path** |
| Remote workstations | no | no | **Tool Links: furnace, anvil, enchanting table… opened from anywhere** |
| Wireless | yes | yes (energy) | **local by default; unlimited + cross-dimension via beacon uplink** |
| Non-stackable storage | plain chests | plain disks | **Armory Rack: 54 tools/armour per block, terminal groups them** |
| Worn-out gear | vendor trash | vendor trash | **Salvage Bench: player-chosen, durability-scaled partial return, disableable** |
| Surplus upgraded gear | — | — | **Uncraft by tier: step backpacks and storage blocks down one tier at a time** |
| Cosmetics | none | none | **trim-click camouflage, 12 wood families, 16 dyes** |
| Backpack integration | no | no | **Sophisticated backpack upgrade — thin terminal beside the backpack UI** |

---

## 3. Core concepts

### 3.1 Clusters — containers are the wiring

**Any two containers that share a block face are the same cluster.** A 40-chest wall, a barrel
stack, a drawer bank — one contiguous mass, no per-container blocks, no 3×3×3 box, no size limit.

- One **Storage Link** anywhere on a cluster puts the entire cluster on the network.
- Clusters grow and shrink as you build. Place a chest against the wall and it joins; break it and
  it leaves. No re-linking, no re-configuring.
- **Exclusion** is explicit and per-container: right-click a container with the **Tuner** to mark
  it excluded (subtle red corner marker while holding the Tuner, invisible otherwise). Excluded
  containers do not join clusters, do not propagate adjacency, and are ignored by all routing.
  This is the only thing the handheld tool does to storage — no settings live on it.
- Cluster membership rule is a datapack tag, so "does a shulker box count as a cluster member"
  stays configurable per pack.

### 3.2 Trims — bridging clusters

**Storage Trim** joins clusters that do not touch, and joins clusters to the hub and terminals.

- **A trim is a full block, one per block position.** No thin parts, no multiple trims sharing a
  space, no multipart geometry — place it like any other block and it links whatever it touches.
  Storage rooms are built out of solid blocks, which is exactly why it stays cheap to compute (§10).
- **Facadeable** (§8): right-click it with any block and it wears that block's texture, so a trim run
  through a wall reads as the wall. The Tuner reveals every facaded trim while held.
- Waterloggable, no redstone behaviour, **no block-entity ticker**.
- Dye tinting, 16 colours. Optional network toggle `colorSegregation` makes differently-coloured
  trims refuse to connect — clean sub-networks with no new concept to learn (§13, Q4).

### 3.3 Network

A **network** is one connected graph of clusters, trims, and access blocks, anchored by exactly one
**Network Hub**. No hub → inert. Two hubs on one graph → both flag a conflict (red outline, chat
warning, no partial function); failures are never silent.

- **A network holds its own chunks loaded** (`network.forceLoadChunks`, on by default): every wiring
  block, every container a link has adopted, and the beacon of any Beacon Uplink on it. A base you
  walk away from therefore keeps working — real counts in the terminal, automation still running, the
  uplink still up. Chunks are held **without natural mob spawning**, so a storage room does not become
  a mob farm while you are away, and the total is capped by `network.maxForcedChunks` (default 512),
  with `/vstorage graph` printing what is held against that cap.
  - *This reverses the original design, which force-loaded nothing.* The honest-but-offline behaviour
    is still one config switch away, and turning `forceLoadChunks` off restores it exactly: nodes
    participate only while their chunk is loaded, and offline clusters stay listed with **last-known
    contents, greyed out**, excluded from extraction and insertion, labelled "offline — chunk not
    loaded". What changed the decision is that a logistics network which only works while you stand
    in it is not doing the job the mod exists for.
  - Anything past the cap goes offline exactly as it used to, and the server log says so once.
- Soft caps (server config, generous): `maxClustersPerNetwork = 512`, unlimited trim length.
  These exist for server admins, not as progression.

---

## 4. Blocks and items

### 4.1 Network Hub — one per network, and the only config surface

The brain, and the screen where the entire network is tuned. See §6 for the UI in detail.

### 4.2 Storage Link

One per cluster. Placed against any container; adopts that container's whole cluster. Shows the
cluster's item count on hover (Jade/WTHIT) and a faint particle outline of cluster bounds while the
Tuner is held. Facadeable. All of its settings — priority, filters, mode — are edited in the Hub
screen, not on the block.

Compatible containers: anything exposing an item-handler capability — vanilla chests, barrels,
shulkers, hoppers, droppers, furnace-likes(*), Sophisticated Storage barrels/chests/**limited
barrels**, Iron Chests, third-party blocks. `vstorage:blacklisted_containers` excludes blocks that
must never be networked.

(*) furnace-likes default to Read-only so fuel is never drained by routing.

### 4.3 Storage Trim

See §3.2. The slim, cuttable form of the same wiring is §4.16.

### 4.4 Storage Terminal

The main UI (§7). Wood-variant frames. Facadeable back face so it sits flush in a wall.

### 4.5 Crafting Terminal

Terminal plus a 3×3 grid backed by the network: ingredients pulled from the network, results pushed
back. JEI/EMI recipe transfer fills the grid from network contents. Shift-click crafts at most one output
stack in whole recipe runs; shift-double-click crafts as many as materials and destination space allow,
bounded to 64 recipe runs per request (§10). Backpack crafting uses the same amounts. Favourites bar for
your eight most-used recipes.

Recipe transfer replaces the previous pattern, reusing its real inputs before taking from the player's
inventory and network. Unused old inputs return to storage; an incomplete replacement leaves the grid intact.

**A section of its own** *(round 5)*: a header, a well, and the long arrow into the result, rather than nine
slots floating between the item grid and the inventory with nothing saying where the network ended and the
workbench began. Two small buttons sit between the 3×3 and the arrow, because both are gestures nobody would
guess:

- **Clear** empties the grid back into the network. It exists because the grid persists across a close —
  emptying it used to be a side effect of shutting the screen, and a behaviour a player relied on cannot simply
  vanish.
- **Refill** tops every *occupied* slot up to a full stack from the network. A recipe laid out one item per slot
  crafts exactly once, and the only way to shift-craft it forty times was to drag each ingredient in by hand.
  Occupied slots only: an empty slot is part of the pattern, not a gap to be filled. A player may spend a
  reserve doing this (§5.3) — it is the planner's automated jobs that have to ask.

### 4.6 Artisan Bench + crafting upgrades (the RS-adjacent part)

Place an Artisan Bench on the network and terminals gain a **Craft** button on any item craftable
from network contents using **vanilla recipes**. No patterns to encode, no processing chains, no
fluids.

**The crafting planner** (this is the fun part you asked for):

- Request "32 torches" → the planner resolves a recipe tree and shows it as a clickable diagram.
- In **Craft mode**, select an item already listed in the terminal, drag an item from JEI onto the network
  grid, or press **+** on a JEI crafting recipe. JEI selections work even when the output and its immediate
  ingredients are absent from storage. Recipe transfer opens a preview with that root recipe selected;
  ingredients come from the network and its enabled sub-recipes when the player presses **Craft**.
  These gestures also work in the Backpack Terminal Upgrade.
- **Craft means craft.** The request itself is always made, even when the network already holds the item: asking
  for 32 torches while 64 sit in a chest queues 32 new ones. Stock satisfies *ingredients*, which is the whole
  value of a planner — it uses the iron you have rather than mining more — but the thing you typed a number into
  is an instruction to produce, not a request to end up owning that many. The first version satisfied the root
  from stock too, so the Craft button did nothing at all for anything you already had.
- The amount is a **typed field** as well as a stepper, so a plan for 384 of something is one entry rather than
  six clicks of shift-64.
- Every node is coloured: green = in stock, amber = must be crafted, red = dead end. The root is therefore
  always amber or red, never green.
- Where an amber item has **more than one vanilla recipe**, the node shows the alternatives as
  chips ("planks ← oak log / birch log / bamboo"), with in-stock counts on each. Click to choose
  the path. Choices are remembered per player as preferences for next time.
- Red nodes tell you exactly what is missing and how much.
- Nothing runs until you press **Craft** and confirm the summarised plan.

Requested autocraft outputs appear at the top of the currently open terminal or backpack terminal once the
job first produces them. Newer outputs lead; intermediate ingredients retain the selected sort. Search still
filters all rows. These display pins survive a network resync and end when the terminal is reopened.

**Upgrades** (crafted items slotted into the Artisan Bench, capacity 4 by default):

| Upgrade | Effect |
| --- | --- |
| **Sub-recipe Upgrade** | Unlocks tree depth beyond 1 — i.e. the whole multi-step planner above. Without it the bench only does one-step crafts |
| **Substitution Upgrade** | Auto-picks alternate paths when the preferred one is short, instead of stopping and asking |
| **Speed Upgrade** ×3 | Each cuts per-step craft time (default 20 ticks → 4 ticks at three upgrades) |
| **Bulk Upgrade** | Raises the per-job item cap and lets jobs queue while you walk away |
| **Workstation Upgrade** | Lets the planner use **Tool Link** blocks (§4.10) — furnace smelting, blasting, smithing, stonecutting — as recipe steps |

Server config: `artisanBench.enabled`, `maxDepth` (default 6, hard cap 16), `maxJobsPerNetwork`,
`allowWorkstationSteps`.

Workstation recipe steps require the Workstation Upgrade, `allowWorkstationSteps`, and a loaded matching
station adopted by a Tool Link on the same network. Supported recipe paths are smelting (furnace), blasting
(blast furnace), smoking (smoker), stonecutting, and smithing transforms. Smithing trims and other menus with
input-dependent results are not fixed-output planner paths.

Cooking uses the **real furnace**, including its fuel and vanilla cooking time; Speed Upgrades shorten bench
steps, not furnace recipes. Load fuel normally or write a fuel list to the Tool Link with a Config Card. A
fuel-only list works: the requested recipe supplies the input. Fuel draws respect reserves independently of
the recipe-ingredient confirmation. During a cook the feeder keeps supplying fuel, but leaves the job's input
and result alone. A busy furnace is not overwritten. Cancelling a job, breaking its link, or restarting leaves
in-flight items in the furnace; a recipe reload cancels old schedules rather than reusing their option ids.

### 4.7 Automation nodes (no energy — fixed rate, hopper-flavoured)

- **Import Node** — pulls from the container it faces into the network. 8 items per operation, one
  operation per 8 ticks (config). Ghost-slot filter, round-robin toggle.
- **Export Node** — pushes filtered network items into the container it faces.
- **Stock Node** — "keep 64 iron ingots in this chest"; with an Artisan Bench it crafts to maintain
  stock.
  - **Per row, with the node's amount as the default** *(round 5 — this replaces the single amount this section
    used to promise)*. "Keep 64 torches and 16 diamonds here" is one Stock Node in every player's head and was
    two in the mod. The header's number is what every row starts at; a row that wants something else carries its
    own stepper. Stored as a list parallel to the filter's items, optional and empty by default, so a node or a
    Config Card written before this reads back as "every row on the single amount" — which is what it did.
- Redstone modes on all three: Always / High / Low / Pulse.
- **The node's rate is on its own screen** *(round 5)*: "8 items every 0.4s", in the title row. Both numbers are
  server config, which the client is never told (§13.6), so "why is this node slow" was a question only the
  server's config file could answer.
- **Which face of the container a node reaches through** — Facing (the block it points at, the default and the
  only behaviour before round 4), Top, Side, or Bottom. *(Added in round 4: "works but make it better by
  allowing to input into the top slot also".)* It matters because vanilla maps a furnace's three slots onto
  three faces — top is the input, a side is the fuel, the bottom is the result — so a Stock Node beside a
  furnace could previously only ever reach its **fuel** slot, whichever way it was turned. Faces rather than
  slot indices deliberately: a slot number would work for a vanilla furnace and break for every modded smelter
  that numbers its slots differently, while faces are the contract every container already implements for
  hoppers. A container that treats all its faces alike ignores the setting.
- **Config Card** — carries four independent setups rather than one. Right-click it in the air to choose the
  active slot, or sneak-scroll while holding it to cycle the four; the active slot is what the usual
  right-click-on-node gesture reads and writes. Empty slots stay in their numbered places rather than shifting
  when another one is written or cleared, so a player can reliably learn “my import setup is slot 1.” Cards from
  before the four-slot version open with their old setup in slot 1.

### 4.8 Storage Monitor

Wall-mounted, item-frame-thin. Live network count for one item, rendered in world. **Left-click
withdraws one, sneak-left-click a stack**, right-click deposits, sneak-right-click assigns the item.
Camouflageable frame.

*One rather than a stack is a correction, not a caprice.* This section used to say a left-click took a stack, and
a monitor is a block you punch to grab something on the way past — a whole stack every time meant you could not
take one arrow without putting sixty-three back. The stack is still one gesture away, behind the modifier the
rest of the mod uses for "more of it".

### 4.9 Backpack Dock

Holds **one container item** and puts its contents on the network. The docked pack joins the cluster
the dock is standing in, at default priority **−20 / −20**, so it is searched and drawn from like any
chest and is never where a deposit lands first (§5.5).

**Open-ended by rule, not by mod.** A block qualifies for a Tool Link when it provides a menu
(§4.10); an *item* qualifies for a dock when it exposes an item handler — vanilla's
`Capabilities.Item.ITEM`. That covers Sophisticated's backpacks with no compatibility patch, every
modded container item the day it ships, and vanilla shulker boxes and bundles, which is what lets the
block do something in a world with no third-party mod installed at all. The
`vstorage:undockable` tag is the exception list rather than the allow list. One item per dock: an
item-access handler reports its contents multiplied by the number of items in the slot, so two packs
in one dock would report twice the contents of one and routing would act on a number that is not
true.

**No screen and no menu**, on pillar 4's reasoning and on the Tool Link's precedent — everything a
dock has to be told is one filter, and a **Config Card** is already how a setup travels. Four
gestures:

| Gesture | What it does |
| --- | --- |
| Right-click with a dockable item | Docks it (one item, the rest stays in your hand) |
| Right-click with a Config Card | Reads or writes the stock list, exactly as at an automation node (§4.7) |
| Right-click with an empty hand | **Stock from network** — fills the pack from the list, and says what happened |
| Sneak-right-click, empty hand | Takes the pack back |

- **Stocking is asked for, never scheduled.** A dock that topped its pack up on a timer would be an
  Export Node with extra steps, and it would mean a level with docks in it doing work every tick for a
  block whose job is to be ready when you walk past (§10).
- Only the filter's **explicit item entries** count, the same rule the Stock Node and the station
  feeder follow (§4.7, §4.10): `#logs` names no particular thing to take on an expedition, and
  resolving a tag would mean reading the whole network to guess.
- **Reserves are a floor here, not a prompt.** §5.3 lets a player spend a reserve with a
  confirmation; a stocking press moves many items at once, so a per-item dialog would be a stream of
  them. Taking the conservative half instead means a press can never quietly eat the iron you were
  keeping.
- An **empty dock is still a cluster member** (`vstorage:cluster_members`), so taking your pack out
  does not cut the chest wall it stands in half. It simply contributes no slots while empty.
- Breaking the dock drops the pack beside it rather than inside the dock item: a dock you could pocket
  with a full backpack in it would be a bag of holding, which is a different block from this one.

### 4.10 Tool Link — remote workstations (deliberately expensive)

A link block that adopts **exactly one** adjacent workstation block. Strictly 1 : 1 — no cluster
propagation, no chaining, one Tool Link per station.

**The supported list is open-ended, by rule rather than by enumeration: if the block has a UI, it can
be linked and opened remotely.** Concretely, a block qualifies when its state provides a menu
(vanilla's `MenuProvider` path) — which covers furnace, blast furnace, smoker, anvil, smithing table,
enchanting table, grindstone, stonecutter, loom, cartography table, brewing stand, beacon, **and any
modded workstation that opens a screen**, with no compatibility patch from us. A campfire has no UI,
so it cannot be linked and cannot be opened; if a mod gives campfires a screen, it starts working
automatically. The `vstorage:unlinkable_stations` tag exists for pack authors who want exceptions.

- Any terminal (including wireless) lists linked stations **inside its item grid**. Inventory slots remain
  usable while the list is open. Choosing a vanilla station places its native controls in the crafting section
  between the network item grid and a separate player inventory card. The TerminalMenu remains open and delegates
  slot operations to the real vanilla menu backed by the linked block, so the enchanting table still counts its
  bookshelves and the anvil still costs levels. Native controls draw inside a scrollable workstation section;
  player inventory clicks reach the delegated menu. Modded screens retain the native-menu side-pane composite.
  The Tool Link rail draws only loaded, linked stations. Network item clicks withdraw onto the cursor. Vanilla
  page switches preserve cursor position, held stack, item search and scroll. If a modded screen fills both side
  margins, its pane collapses to an Items letter at the screen edge until clicked.
- Furnace-likes gain network feeding: pull input and fuel from the network, push output back, with
  a filter. This is the one place the mod touches a machine, and only because you asked for it — **a
  Tool Link with no feed filter does nothing at all**, the same asymmetry an Export Node has (§4.7).
  The filter is written with a **Config Card**, because the Tool Link has no screen and the card is
  already how a setup travels; only its explicit item entries count, and each one goes to the fuel
  slot or the input slot depending on whether the level considers it fuel. The three moves reach the
  station from above, from the side and from below, which is the hopper convention every furnace-like
  already implements — so a modded smelter is fed correctly without anybody knowing which slot number
  its input is.
- **XP-producing stations claim, they do not drop.** A remote grindstone (or furnace) cannot throw
  orbs at a player who is 400 blocks away, so the Tool Link banks the XP and the station's screen
  grows a **Collect XP** button showing the stored amount. Disenchanting for XP is therefore a
  grindstone operation, exactly as in vanilla — confirmed manual salvage can invoke a linked grindstone first (§4.14).
- **Banked XP cap: 1,395 points** (`toolLink.xpBankCap`) — exactly the experience of levels 0→30, so
  a full enchantment's worth always fits and you are never punished for disenchanting one good item
  before walking home. When the bank is full the station refuses further XP-producing operations with
  "XP bank full — claim it first" rather than voiding the experience. **What "refuses" means in practice:
  the orbs the station made are left in the world where it made them**, so the experience still exists and can
  be collected by walking there — the operation itself is not blocked, because a grindstone's take is vanilla's
  own code and stopping it half way would be worse than letting it finish. Whole orbs only: an orb's value is
  fixed when it is created, so one that would overflow the cap is left rather than split. Banked XP persists across
  restarts and is dropped as orbs if the Tool Link is broken.
- **Furnace XP uses the real smelting ledger**, including smokers and blast furnaces and output removed by
  automation. Opening a remote furnace, an already-open menu's output change, taking output, or pressing Collect
  banks earned XP once with vanilla rounding and recipe awards. Collection retires that furnace's ledger, so
  output pickup and repeat claims cannot pay it again. A claim first makes room in the bank; overflow remains as
  real XP orbs beside the furnace. This uses menu events, not furnace tickers or network scans.
- Cost matches the power: iron block + amethyst block + Storage Chip, and `maxToolLinksPerNetwork`
  (default 12) in config.
  - *An earlier draft priced in "the station's own material" as well, which cannot be built.* The supported
    station list is open-ended **by rule** — anything with a menu qualifies, modded blocks included — so there is
    no set of recipes to write: a material-per-station recipe can only exist for stations somebody has enumerated,
    which is the design this section exists to reject. One recipe, and the gate is the amethyst block and the
    per-network cap.
- **Native modded menus have a 64-block reach limit**. Their active menu still checks
  `block_interaction_range`, so the composite grants temporary reach and refuses more than 64 blocks. Vanilla
  pages stay inside TerminalMenu and do not need that reach grant. The linked station still has to be in a loaded
  chunk and on the terminal's network.
- Remote use requires the station's chunk to be loaded. With `network.forceLoadChunks` on (the
  default) a linked station on the network is held loaded like everything else; with it off, offline
  stations grey out with "chunk not loaded".

Switching manual workstation pages or successfully transferring a different crafting recipe returns displaced
inputs to the terminal network first, then inventory, then the floor if both refuse (§5.6). This includes
backpack workstation pages. Generated results are never returned as inputs. Persistent furnace/brewing
inventories remain in their blocks so leaving their page does not interrupt processing.

### 4.11 Wireless: Resonator, and the Beacon Uplink

Three tiers, all without energy — you pay in build, not in batteries.

| Tier | Requirement | Range |
| --- | --- | --- |
| **Local** | **Resonator** block on the network | 32-block radius per Resonator, same dimension |
| **Unlimited (in-dimension)** | **Beacon Uplink** block on the network, within 16 blocks of an **active full-pyramid beacon** (4 layers, 164 mineral blocks, clear sky) | whole dimension |
| **Cross-dimension** | Beacon Uplink as above, plus an **Echo Anchor** (echo shards + amethyst block) on the network, and the player carrying a linked Wireless Terminal | all dimensions |

- The uplink validates its beacon cheaply and on a slow timer (`wireless.uplinkCheckInterval`,
  default 100 ticks), never per tick — a beacon sixteen blocks away has no way to notify us, so the
  timer is the mechanism rather than an event. Break the pyramid or block the sky and, within that
  interval, the terminal falls back to local range with a clear message: "Uplink offline — beacon
  obstructed". Right-clicking the uplink asks it the same question.
- **The beacon's chunk is held loaded** along with the rest of the network (§3.3), because an uplink
  whose beacon is standing but unloaded is an uplink that fails exactly when you are far enough away
  to need it.
- Every tier is switchable in server config (`wireless.local/unlimited/crossDimension`), so pack
  authors can cap it wherever they like.
- No durability, no charging, no fuel. Build the beacon, keep it standing.

### 4.12 Items

| Item | Function |
| --- | --- |
| **Tuner** | Holds no settings. Reveals facades (§8) and network wiring while held, outlines cluster bounds, toggles container exclusion, shows conflict markers — and **cuts or restores a cable's connections** (§4.16), which is the one thing in the mod a handheld configures. It also **takes a cable off in one swing** (left-click), while everything else in the mod is mined normally. It no longer gates painting: that is the Paint Brush's job |
| **Paint Brush** | Appearance, and only appearance, and **the only way to change any of it**. What happens is decided by the other hand: a block facades, a dye recolours, an empty hand toggles the clicked face's overlay, and sneak strips the facade. See §8.3 |
| **Config Card** | Four whole node setups — filter, redstone mode, round-robin, stock amount — stored in data components. Reusable across Import/Export/Stock nodes, the Backpack Dock (§4.9) and the Tool Link's feed filter (§4.10). Right-click in air chooses a slot; sneak-scroll cycles; right-click reads or writes; sneak always reads |
| **Wireless Terminal** | Full terminal in hand; right-click a hub to link. Range per §4.11. While its screen is open it **stays in its slot**: it cannot be picked up, shift-clicked or Deposit-All'd into the network, thrown, or swapped out by a number key or the offhand key — the screen runs on it, so moving it could only close the screen or bury the terminal in the storage it opens |
| **Wireless Crafting Terminal** | The same, with §4.5's 3×3 under it. Closing it returns the grid to the network, then to you (§5.6) |
| **Storage Chip** | Shared crafting component (amethyst + copper + redstone) so the whole family reads as one set |
| **Storage Manual** | The guide book (§11) |

**Opening without a held item.** Controls → Vanilla Storage includes **Open wireless terminal** and
**Open backpack terminal (full screen)**, both defaulting to **V** and independently rebindable.
They operate in-world with no screen open. The wireless key prefers a linked terminal in the selected hand,
then offhand, then the rest of inventory, then active Curios slots, then a backpack with an enabled linked
terminal upgrade. A shared press sends one opening request. The backpack-only binding remains available
when assigned separately. The server checks ownership and normal
wireless reach; it never accepts a network link from the key packet. The source inventory slot stays locked
until close, and its identity is rechecked through resize and while workstation pages are active.

### 4.13 Armory Rack — dense storage for non-stackables

Tools, weapons, armour, and other max-stack-1 items are the worst thing that can happen to a chest
room: 200 items, 200 slots, all identical-looking, none stackable. The Armory Rack is the answer.

- **54 slots in one block** — a double chest's worth of gear in a single block, because tool and
  armour hoards get genuinely huge — and it accepts **only items with a max stack size of 1**; the filter is
  inherent to the block, not configured. It is a rack, not a magic box: no compression, no hidden
  capacity, just a purpose-built cabinet.
- **Container items are excluded**: shulker boxes and bundles are max-stack-1 by nature but are
  storage, not gear, and letting them in would turn a rack into 54 nested inventories. The rule is
  "max stack size 1 **and** carries no container contents", plus the `vstorage:armory_rack_denied`
  tag for anything else a pack wants kept out. Rejected items route onward normally — nothing is lost,
  a shulker just goes to a chest like it always did.
- Default priority **+25 insert / +25 extract**, so routing sends every tool and every piece of
  armour to racks first and only spills into chests once racks are full. Zero configuration needed,
  same as the drawer case.
- Wood-variant frames. **Not facadeable**, unlike the wiring blocks: §8's list is the deliberate one, and a
  rack is furniture you want to recognise rather than a thing you want to hide — the whole point of the block is
  that a wall of them reads as an armoury. *This section used to promise a camouflageable back face and §8 never
  listed one; §8 wins.*
- **Still to do:** the model showing the last few items placed (a sword, a bow, a helmet on pegs). The block is a
  static model today, so a wall of racks does read as a wall of identical blocks, which is the problem this bullet
  was for. Listed here rather than quietly dropped because it is the difference between a cabinet and a crate.
- Cluster-compatible like any container, so racks next to chests are one cluster with the rack's
  hard filter doing the sorting for you.
- Variant idea for Phase 5: a wide **Display Rack** that shows all its contents on the block face
  for trophy walls, at lower slot count.

**Terminal support matters as much as the block.** The terminal **collapses non-stackables into one
grouped entry** — "Iron Pickaxe ×12 ▸" — expandable to the individual items with durability bars,
enchantments, and custom names. Sort and search extend to match: `!damaged`, `>50%`,
`*mending`, `#sword`, and "sort by durability". A hundred looted swords stop being a hundred rows.

### 4.14 Salvage Bench — get something back from worn-out gear

Optional, disableable, and deliberately lossy: feed it a used tool and get part of its crafting
materials back, scaled by remaining durability.

**Return formula**

```
return(item) = for each material ingredient in the item's vanilla crafting recipe:
                 count × partsPerUnit × durabilityFraction × efficiency
               rounded per config (floor by default), in parts,
               then handed back as whole items plus the parts left over

durabilityFraction = remaining durability / max durability
efficiency         = config, default 0.75     (never 1.0 — see below)
partsPerUnit       = the material's smallest unit, found from recipes: 9 for an ingot with a nugget,
                     1 for anything without one
```

An iron pickaxe costs 3 ingots, which is 27 nuggets. Undamaged it salvages for
`27 × 1.0 × 0.75 = 20.25 → 20` nuggets, handed back as **2 ingots and 2 nuggets**; half-worn,
`27 × 0.5 × 0.75 = 10.125 → 10`, which is **1 ingot and 1 nugget**. Its sticks have no smaller unit,
so they come back whole or not at all: one stick undamaged, none half-worn. **Crafting then
salvaging is a loss at every durability level, for every item** — that invariant is a CI test, not a
hope, and it is what keeps the block from becoming an infinite-material loop. In parts it reads the
same way: three ingots can come back as at most 26 nuggets, never 27.

*(Changed after the planner fix of September 2026, at the user's request: "return more than is returned
currently, and when 1 is too much return in nuggets". It used to round in whole items at a default of
0.5, so an undamaged iron pickaxe was one ingot and a half-worn one was nothing.)*

**Parts are found, not listed.** A material's smaller unit is whatever it round-trips with in the
loaded recipes: N of one item craft into one of it, **and** one of it crafts back into N of that item.
Iron and gold ingots have nuggets by that rule, an iron block has ingots, and a diamond has nothing —
the diamond block only goes one way from the diamond's side. Four string make wool but wool does not
make string, so string is not a part of wool. A modded metal with nuggets needs nothing from us. One
step only: a block's remainder comes back in ingots, not nuggets.

**The scrap floor — a worn item always returns something.** *(Changed in round 4 at the user's
request: the old behaviour was refusing the item with "Too worn to return anything", and the report
said "there should be no case as such".)* When every ingredient rounds to zero, the bench returns
**one part** of one ingredient: **the smallest part first** — a nugget, where a material has one —
**then the cheapest** ingredient the item cost more than one of. A nearly-dead iron pickaxe gives a
nugget; a nearly-dead diamond pickaxe, whose diamonds have no part, gives a stick, not a third of its
diamonds. This does not weaken the loss invariant, which is per-ingredient and strict: one nugget out
of 27, or one stick out of two, is still a loss.

The refusal still exists, but it is a property of the **recipe** rather than of the item's
durability: if nothing the item cost can come back as a single part without handing back the whole
of that ingredient, the bench says so. Flint and steel used to be the example; its ingot now has a
nugget, so it returns one. An item of single ingredients with no parts — one of this, one of that,
none of them metal — is still refused.

**Rules that keep it honest**

- Materials come from the item's own recipe, so it works for modded tools with no per-item table.
- `efficiency < 1.0` is enforced in code; setting it to 1 or higher clamps to 0.99.
- `vstorage:unsalvageable` tag blocks the obvious abuse cases and irreplaceables (elytra, totem,
  shulker-related, anything a pack author adds). Items with no crafting recipe return nothing.
- **Renamed items are refused. Enchantments require a grindstone.** Manual salvage and uncraft may
  automatically disenchant through an adopted grindstone on the same active network. Preview warns
  before confirmation; native grindstone rules, hooks and XP payout apply, with XP banked on that
  grindstone's Tool Link for collection. Without a linked grindstone, enchanted items remain refused.
  Automation can do the same only with that bench's explicit **Grind first** option enabled. **Curses are the
  exception**: a grindstone strips everything *except* curses, so "use a grindstone first" is
  impossible advice for a cursed item and refusing it would make it permanently unsalvageable. An
  item carrying curses and nothing else is treated as unenchanted — nothing is lost by it, since a
  curse has no XP value at a grindstone and cannot be moved to another item. Driven by the
  `#minecraft:curse` tag, so a modded curse counts too. Disenchanting and its
  XP payout stay a grindstone operation, remote grindstones included, where the XP is claimed with a
  button (§4.10). Salvage itself adds no XP.
- **Upgrade and trim materials come back in full, not scaled.** Vanilla cannot recover them, so
  losing them to a durability multiplier would feel like a punishment:
  - **Armour trim (decoration)** — the trim material is always returned, at 100%, regardless of
    durability. Smithing *templates* are **not** returned: `salvage.returnTemplates = false` by
    default, since templates are duplicable in vanilla, with the config there for packs that disagree.
  - **Tier upgrade material** — a netherite item always returns its **netherite ingot** in full, and
    the diamond-tier base materials underneath are then scaled by durability × efficiency as usual.
    Same rule for any modded tier material the recipe used.
  - So nothing in the mod ever eats a netherite ingot or a trim, and nothing about that is profitable
    either: the recoverable part is exactly what you put in, never more.
- Manual use always confirms with a preview: "Iron Pickaxe (47% durability) → 1 iron ingot.
  Salvage?" Nothing is consumed before you click.

**The Salvage screen — the player picks, always**

Salvaging is a decision made in its own dedicated menu, never a thing that quietly happens to your
gear. The bench's screen has three panes:

- **Left — candidates.** Everything salvageable, browsable from the network as well as from your
  inventory, grouped like the terminal's non-stackable rows, sorted by durability by default.
  Filters for "damaged only", "below X%", item type, and "in network / in inventory".
- **Middle — the queue.** Click an item to add it. Each queued row shows the item, its durability
  bar, and the exact yield. Remove rows, clear all, or shift-click to queue every match.
- **Right — the outcome.** Totals for the whole queue ("7 items → 4 iron ingots, 2 sticks,
  1 diamond"), plus warnings in plain language for anything refused ("2 items skipped: enchanted").
  One **Salvage** button, one confirmation, and only then is anything consumed. Results go to the
  network through normal routing, or to your inventory if the bench is offline.

Nothing in this flow has a default that destroys an item you did not click. There is no
"salvage everything" button.

**Automation, optional and protected** (off at each bench by default)

The bench can also act as a network node, for players who want a mob-farm loot pipeline:

- The server permission `salvageBench.automation` defaults to true; administrators can forbid it. Each
  bench still starts off with an empty allow list and grinding disabled. Existing explicit server config
  values remain authoritative and the Auto screen reports when the server has disabled the feature.
- **Allow list / Block list** is a visible button. An empty allow list processes nothing; an explicitly
  selected empty block list processes all eligible damaged gear. Entries are ghost filters by item type,
  removable by clicking, with search and network picker on a separate row. Clearing the filter pauses Auto.
- The selected **per-bench** durability threshold controls execution. 100% includes all damaged items;
  fresh damage-0 items are still refused. There is no second hidden server 10% limit.
- **Grind first** starts off. Enabling it allows eligible enchanted loot to use an adopted native grindstone
  on the same network before salvage. XP is banked on its Tool Link, with **Claim XP** directly in Auto;
  overflow remains real orbs at the grindstone. Preview awards nothing. Missing/unlinked grindstones leave
  enchanted loot refused. Native hooks and curses remain native behavior.
- Hard refusals no filter can override: renamed, trimmed, damage-0 items, anything in the
  unsalvageable tag, any stack carrying your keep list's mark or in `vstorage:never_deposit` (§7), and any
  backpack (§4.15 is manual-only).
- Redstone modes and a per-block on/off switch.
- Authoritative readiness reports server permission, off state, missing allow-list entries, offline network,
  waiting redstone and no eligible preview items. The screen shows next input and material yield, ready count,
  hover skip reasons, XP and actual processed count/last input. Progress and settings survive reload.
- Automation attempts at most 32 cached resources per operation and retains its cursor across catalog
  refreshes, so many protected items cannot starve later valid loot. Preview resolves at most 128 resources
  while the screen is open. Network and adopted-station resolution remain cached.

### 4.15 Uncrafting by tier — backpacks and other upgrade chains

Wandering mobs drop Sophisticated backpacks, and a chest full of surplus iron backpacks is dead
weight. The Salvage screen gains an **Uncraft** mode for items that were built by *upgrading* rather
than by crafting from raw materials: it steps the item **down exactly one tier** and returns part of
what that tier cost.

```
netherite backpack → diamond backpack + netherite ingot (in full — tier material, never scaled)
diamond  backpack → gold     backpack + (diamond upgrade materials × efficiency)
gold     backpack → iron     backpack + (gold    upgrade materials × efficiency)
iron     backpack → leather  backpack + (iron    upgrade materials × efficiency)
leather  backpack → leather + string        (base-tier teardown — the backpack is consumed)
```

Base tier does not survive: a leather backpack tears down into leather and string and is gone, so a
pile of mob-dropped backpacks reduces all the way to raw materials rather than leaving a floor of
useless leather backpacks behind.

Chainmail armour also has explicit base teardown recipes. Helmet/chestplate/leggings/boots use material
costs of 45/72/63/36 iron nuggets, scaled by durability and configured efficiency. At the default 0.75
efficiency and floor rounding, undamaged pieces return 33/54/47/27 nuggets. Nearly broken pieces return
one nugget. These explicit base costs also make chainmail useful to ordinary and automated salvage despite
having no vanilla crafting recipe. No iron armour successor is created.

- **One click, one tier.** Queue the same backpack four times to walk it down to base — each step is
  its own confirmed row with its own yield, so you can stop at any tier you actually want.
- **Contents and upgrades are never destroyed.** Manual Uncraft warns when a Sophisticated backpack contains
  items or installed upgrades. Confirming automatically unloads both before stepping down one tier or tearing
  down the base backpack. They go to the network, then the player's inventory, then the floor if both are full;
  configured void sinks cannot consume these returns. Preview never changes contents. The empty lower-tier
  backpack and materials follow afterward, so capacity never shrinks around stored items.
  Linked-storage endpoints must be unlinked through their owning mod first; Uncraft refuses them without
  resolving or changing their shared group inventory.
  - Generic container components still use the existing refusal and **Move contents to network** action.
    Sophisticated backpack contents and upgrades live behind their storage UUID, so their optional wrapper
    adapter reads and unloads the native handlers, including hidden inventory slots. Other modded chains can
    name protected component IDs in `blocked_by`; those remain refusals until safely emptied by their own adapter.
- Efficiency and rounding follow §4.14 — including its tier-material rule, so netherite (or any modded
  tier material) always comes back whole while the ordinary materials are lossy. Upgrade-then-downgrade
  loops still never pay.
- Also applies to the **Sophisticated Storage tier chain** (netherite → diamond → gold → iron →
  vanilla barrel/chest), for the same reason: found and surplus storage blocks become useful again.

**Datapack-driven, not hardcoded.** The tier chains live in a `vstorage:uncraft` datapack recipe
type — `{input, output, tier_material[], returns[], blocked_by[], efficiency?}` — so Sophisticated's chains ship as data files, pack
authors can add chains for any modded gear, and removing the data file removes the behaviour. Nothing
about this feature requires Sophisticated to be installed; with it absent, the chains simply do not
load and the Uncraft tab shows only whatever chains other packs define.

**Fully disableable**: `salvageBench.enabled = false` in server config makes the block inert and its
recipe unavailable; the whole feature can also be removed by datapack. Pack authors who consider it
too generous lose nothing else in the mod.

---

### 4.16 Cables — the slim wiring, and the one thing the Tuner configures

*Planned from the start and lost out of this document somewhere along the way; restored in round 4 with the
decisions that were open at the time.*

A **cable** is a Storage Trim that is thin instead of a full cube. Same wiring, same network, same rules — the
difference is that a run of them across a room reads as a line rather than as a row of blocks, and that a cable's
connections can be **cut**.

**Cables and trims are one system.** A cable touching a trim is connected; a build can be trims through the walls
and cables across the room and it is one network. Trims stay the full-block option because they are the ones you
facade into a wall; cables are the ones you want to see.

**Every functional linking or IO block has a cable form**, and nothing else does:

| Cable form | Of |
| --- | --- |
| Cable | Storage Trim (§4.3) — plain wiring |
| Link Cable | Storage Link (§4.2) |
| Import Cable / Export Cable / Stock Cable | The three automation nodes (§4.7) |
| Tool Cable | Tool Link (§4.10) |

Deliberately **not** the Network Hub, either terminal, the benches, the rack, the monitor or the wireless blocks.
Those are things you stand at or look at; a cable is something a run passes through. Every cable form takes a
facade (§8) exactly as its block form does, and a facaded cable draws the donor block whole — a cable you hid is
hidden.

**The Tuner cuts and restores connections.** Right-click a cable's face with the Tuner and the link to the
neighbour on that side is severed; right-click the same face again and it is restored. That is the whole of it,
and it is the only thing in the mod a handheld tool configures — see the qualified non-goal in §1. The reason it
has to be a tool is that the thing being configured is *a place*: "these two runs must not join" is not a
sentence the Hub's list of clusters can express, because neither run is a cluster.

- **Cutting really splits the network** if that face was the only path between the two halves (§3.3). Each half
  then needs its own hub, and each half's terminal says so — the existing hubless and two-hub states already
  cover it.
- **There is no "restore all six" gesture.** *(Round 4, explicitly: "no restore all six, it will be annoying
  because sometimes you need to be shifting to access the pipe".)* Sneak is needed to reach a cable you are
  standing on top of, so sneak cannot also mean something else here. Restoring a face is right-clicking that
  face again.
- **An import, export or stock cable keeps its target from placement**, exactly as the block form does, so the
  Tuner never has to re-point one. Cutting a connection and choosing a target are different jobs and only the
  first needs a tool.
- **The Tuner also takes a cable off in one swing.** *(Round 4, asked for with the cables themselves: "add a
  wrench that could unlink and break them instant with a right click, normanlly breakable too but needs time".)*
  By hand a cable takes as long as the block it is the thin form of; with the Tuner it comes away at once, and it
  drops. **Left-click, not right-click** — right-click is the cut gesture above, and one button cannot mean both
  "sever this join" and "take the whole block". Cables only: a Tuner that instant-mined every block of ours would
  empty a base by accident.

**Why this is not a second logistics system.** Cables carry nothing. The network is still adjacency (§3.3) and
still has no channels, no bandwidth and no throughput of its own; a cut face is one bit of saved state that the
connectivity walk reads, and an uncut cable is indistinguishable from a trim to every other part of the mod. The
non-goals in §1 stand untouched.

**How it is built, because two of the choices are visible from inside the game.**

- **Each cable form is its own block class extending the full block's**, so a Link Cable *is* a
  `StorageLinkBlock` and an Import Cable *is* an automation node — same block entity, same filter, same rate,
  same Config Card, same placement rule. "Same wiring, no new logic" is therefore true by construction rather
  than by two implementations agreeing.
- **A cable's arms are not on its blockstate.** Which of the six it reaches on is worked out per position when a
  chunk is meshed and when something collides with it. Six connection booleans would have been the idiomatic
  answer and it costs about 23,000 extra blockstates across the six forms, because our blocks already carry a dye
  and the automation cables a six-way facing on top of it — close to doubling the whole game's blockstate count
  for something no rule ever reads (§10).
- **What each side draws is decided by what is next to it** *(the user's Blockbench models, `models/pipe_*`)*:
  - **an arm into another cable is plain**, and the two arms meet at the block boundary with no frame line, so a
    run of cables reads as one continuous line — every face samples the borderless base-coat field at its own
    position, and the field tiles;
  - **an arm into anything else gets a collar** (`pipe_arm`): a raised rim 1.25 pixels deep and seven across,
    standing where that block's border would be, with a **dark mouth on its open face** — the side pressed
    against the block. A cable wearing a facade counts as anything else, since it is drawn as a full block;
  - **a cable with a role shows it on the arm's last two pixels before the collar**: a band of the role's colour
    (amethyst Link, brass Tool, green Import, amber Export, blue Stock). A Link or Tool Cable has one at every
    collar; an Import, Export or Stock Cable only at its front, where it reaches its container, so the band also
    says which way it points. **The band is the whole of a cable's identity**: the core used to wear each block
    form's role mark as well, and the user had it removed so every cable "matches visually" — on an automation
    cable it sat on the face its own arm covers anyway. The inventory icons are a length of pipe between two
    collars, wearing the band inside both;
  - **a side with no arm is the core's plain face.** *(The first build put the dark mouth there instead — on every
    face the pipe ran into and stopped — which was the wrong reading of "on the empty side make a dark entrance
    point": the empty side was the collar's open face.)*

  All of it is one model per cable form carrying every variant, filtered at mesh time exactly like the arms
  (`cosmetic.CableLook`); nothing is on the blockstate.
- **The arm is a hint, not the wiring.** It reaches our own blocks and anything in
  `vstorage:cluster_members`, because that is what can be answered from a blockstate on a mesh thread. Cluster
  membership in code is more generous than that — "anything exposing an item handler, unless blacklisted" (§4.2)
  — so a modded container that advertises a handler without joining the tag is networked and draws no arm. That
  is the safe direction of the two: the cable understates what it reaches, and holding the Tuner (§8.4) answers
  the question properly.
- **A facaded cable is a full cube to walk into as well as to look at**, because a cable you can walk through is
  not hidden, it is a trap.
- **A cable converts to and from its block form one for one, both ways** (§12). Not "thin uses less material":
  a cable is the same wiring, so pricing it below a trim would say it is worse, and any other ratio makes the
  pair a loop worth running — three cables back to a trim and out again to four is a copper duplicator, which a
  mod whose non-goals include machines should not ship by accident.

## 5. Routing: priorities, filters, reserves

### 5.1 Insert algorithm

```
candidates = clusters where mode allows insert
           && filter accepts stack
           && capacity guard not breached
           && (not sticky || cluster already contains stack.item)

PASS 1 — top-up:   candidates that ALREADY contain the item and can merge into
                   an existing non-full slot
PASS 2 — new home: candidates with a free slot

within each pass, sort by:
   insertPriority DESC
   then fewest free slots remaining   (fill up, don't smear)
        [config: most-free instead, for round-robin spreading]
   then stable cluster id            (deterministic, no target flicker)
```

**Why drawer-first needs no configuration:** limited barrels and drawers already contain their
item, so Pass 1 finds them before any chest is considered. Chests only receive items with no drawer
home. Priorities then order the candidates *within* each pass. `strict.noTopUpPass` (§13.6) disables
the top-up pass for players who want blunt control, and that is the only thing that switch does.

**The pass order is deliberately not negotiable by priority, and round 4 confirmed it.** The test plan's row 103
asserted the opposite — "priority wins over the top-up pass" — and the user rejected that expectation rather
than the behaviour: *"shouldnt top up is topup, topup in combination with priority if 2 different clusters have
the same item"*. That is exactly this algorithm: the top-up pass decides **whether** a cluster is a candidate at
all in pass 1, and priority decides **which** of the clusters that already hold the item wins. The plan's row was
wrong, the code and this section were right, and no code changed. Recorded here because a wrong expectation in a
test plan produces the same wrong result every round until somebody writes down which side was mistaken.

### 5.2 Extract algorithm

```
candidates = clusters where mode allows extract && filter accepts

sort by:
   extractPriority DESC
   then extractStrategy:
        CONSOLIDATE (default) — partial stacks first, so storage self-tidies
        DRAIN_FULL            — fullest cluster first
        NEAREST               — shortest trim distance from the terminal in use
   then stable cluster id
```

Insert and extract priorities are independent fields, so drawers can be insert-first *and*
extract-first, or split. Classic setup: drawers +20/+20, chests 0/0, shulker archive −10/−50,
overflow chest −100/0.

**The Priority ladder can write them mirrored.** *(Round 4, at the user's request.)* §6 tab 2's axis button
has a fourth position, **Mirrored**, where setting insert to 10 sets extract to −10 in the same edit. The
argument for it is the user's own: *"if you have a cluster that holds a set item and it overflows, why take
items from the correct to store cluster if it would be better to empty the overflow first"*. The cluster you
most want a stack to land in is the one you least want it taken out of, and the overflow chest that receives
last should be drained first — so the two numbers are usually each other's negation, and expressing that used
to mean two passes over the same ladder with the axis flipped between them.

Mirrored around **zero**, not around the ladder's own middle. Zero is a fixed point a player can reason
about and the sign carries the meaning — positive is eager, negative is reluctant; the middle of the ladder
moves every time a cluster is added, so the same drag would mean something different next week. The derived
number is drawn in copper rather than white, so a number the screen worked out never looks like one the
player typed.

### 5.3 Item Reserves — per item, network-wide

Reserves live on the **item**, not on a container, and are edited in one table in the Hub screen:

| Item | Reserve | Behaviour |
| --- | --- | --- |
| Iron ingot | 128 | Automation (Export/Stock nodes, crafting jobs) may never take the network below 128 |
| Oak log | 64 | Same |

- Automation nodes (Export, Stock) treat a reserve as a hard floor and silently route around it.
- **Crafting jobs may dip into a reserve, but only with your confirmation.** The planner shows it in
  the plan — "needs 40 iron ingots; 16 of them come out of your 128 reserve" — and the Craft button
  requires the extra confirm. Cancel and the job simply does not start. Automated stock-keeping jobs
  never get this permission; only a job you personally confirmed does.
- **A player may always break a reserve manually.** Withdrawing past the floor pops a confirmation:
  "This takes iron ingots below your reserve of 128 (would leave 96). Withdraw anyway?" with
  Confirm / Cancel and a "don't ask again this session" checkbox.
- Reserved amounts are shown in the terminal as a dimmed sub-count under the item ("1,024 · 128
  reserved").

### 5.4 Per-cluster settings (all edited in the Hub screen)

| Setting | Meaning |
| --- | --- |
| Insert priority / Extract priority | Independent integers, drag-ordered in the GUI |
| Mode | Both / Insert only / Extract only / Read-only |
| Filter | Whitelist or blacklist; items, `#tags`, `@modid`; component-sensitive toggle |
| Capacity guard | Leave N slots free so hoppers and players still have room |
| Sticky | Accept only items already present — turns a chest into "the arrows chest" |
| Group | Inherit from a named Cluster Group |
| Void overflow | Explicit, off by default, double confirmation — for cobble sinks |

Priorities and mode are edited on the Hub's **Priority ladder** (§6, tab 2); everything else on this table — the
filter, the capacity guard, sticky, void overflow and the extract strategy of §5.2 — on its **Cluster** tab,
which acts on whichever row the ladder last selected. Void overflow's double confirmation is a chip that arms and
asks for a second click rather than a dialog, and it disarms itself after two seconds.

### 5.5 Container-type defaults (ships pre-tuned)

| Container | Insert | Extract | Note |
| --- | --- | --- | --- |
| **Armory Rack** | **+25** | **+25** | tools and armour never touch a chest while rack space exists |
| Sophisticated Storage **limited barrel** (drawer) | **+20** | **+20** | drawer-first out of the box |
| Sophisticated Storage barrel / chest (upgraded) | +10 | +10 | high capacity |
| Vanilla barrel / chest / trapped chest | 0 | 0 | baseline |
| Shulker box | −10 | −50 | archive, not working storage |
| Backpack Dock | −20 | −20 | mobile storage |
| Furnace-likes, brewing stands | read-only | read-only | never auto-touched |

Tag-driven (`vstorage:priority/drawer_like`, `/bulk`, `/archive`), so other mods' drawers get
correct behaviour by joining a tag — no code change.

### 5.6 Safety

- Every sort ends on a stable id → no oscillation or flapping targets.
- Items no candidate accepts are **rejected, never voided** (unless an explicit Void Overflow
  cluster exists). Failed terminal deposits stay on your cursor.
- Routing is inspectable: drop an item into the Hub's **Flow** tab (§6, tab 3) and it answers where the
  next insert would go and why ("Drawer bank — top-up pass, priority 20"), and the same panel in reverse
  answers where a withdrawal would come from.
  - *This used to promise a per-cluster breakdown on hover in the terminal, and that was never possible:*
    the terminal syncs a network-wide aggregate with no per-cluster breakdown, on §10's budget at 50k items
    and eight open terminals — the same reason Cluster order is not a sort (§7). A tooltip cannot show a
    number that was deliberately not sent. Flow answers it properly, per item, on demand.

---

## 6. The Hub screen — one place, clickable, visual

Everything configurable lives here. No wrench, no walking, no per-block screens.

**Round 5's layout pass.** The Hub is two cards now — its own, and the player's inventory as a card of its own
(§7) — and two of its tabs changed shape:

- **The Priority ladder's rows are two lines.** Name and group on top; how many containers, how many item types
  and how full in slots underneath, with the fill bar and its percentage stacked at the right. Those three facts
  were a tooltip, which is the wrong place for anything a list exists to compare: you cannot compare things you
  have to hover one at a time. It costs a visible row — seven instead of eight — and that is the right way
  round, because a list of eight rows you have to hover is one row shown eight times.
- **Diagnostics opens with three figures**, not fourteen identical ones: scan cost per tick, the last scanning
  tick, and structural rebuilds per minute, each with a bar against §10's own budget. Scan cost is what anybody
  opens this tab to find out, and it should not have to be found among thirteen other rows.

**Tab 1 — Map.** A live 2D graph of the network: cluster nodes sized by slot count, trims as edges,
terminals and nodes as icons, hub at centre. Nodes are colour-coded by fill (green → amber → red)
and greyed when offline. Click a node to select it; the inspector panel opens on the right. Ctrl-
click "show in world" fires a particle beam to the real block. Pan, zoom, and a search box that
highlights matching clusters.

**Tab 2 — Priority ladder.** The core of intuitive configuration: a vertical list of clusters
ordered by insert priority, **drag to reorder** — the numbers are written for you. Two columns
(insert ladder, extract ladder) with a link toggle to keep them in sync. Each row shows container
type icon, item count, fill bar, mode chips, and filter summary. Multi-select with shift, then set
mode/filter/group for all selected at once.

**Tab 3 — Flow.** "Where does this go?" — type or drop an item and the map animates the routing
decision: which clusters are candidates, which pass wins, which is chosen, and *why*, as a
readable chain ("Drawer bank wins: top-up pass, priority 20, 3 free slots"). The same panel run in
reverse answers "where would this come from?". This makes priority tuning a thing you can see
instead of guess.

**Tab 4 — Reserves.** The per-item reserve table from §5.3, with add-by-search and live counts.

**Tab 5 — Groups.** Named Cluster Groups ("Drawers", "Bulk", "Overflow"): set priority, filter, and
mode once; assign by drag, or by "assign every cluster matching this container type". Solves the
50-drawer problem in two clicks.

**Tab 6 — Diagnostics.** Slots used/total, scan cost per tick in ms, structural rebuilds per
minute, conflicts, offline clusters, uplink/beacon status, Tool Link status, crafting job queue.
A row for a feature this network is not using is **absent rather than zero** — an empty row reads as a
broken feature — so a base with no Tool Link, no jobs and no wireless sees the first five and no more.

**Picking an item, anywhere one is picked.** A filter, a reserve and an automation whitelist are all written by
naming an item, and the two ways to name one — click it in your inventory, drag it out of a recipe viewer — both
fail for the ordinary case, which is an item that is *on the network* and not in your hands. So every place an
item can be picked (the Hub's Filter and Reserves tabs, a node's filter list, the Salvage Bench's automation
list) also offers **the network's own items, searchable**, using §7's search vocabulary unchanged.

The list is one question and one answer rather than a subscription: a picker is open for seconds inside a screen
whose subject is something else, so charging every open Hub for a live item stream would break §10 for a feature
nobody is looking at most of the time. A count in a picker may therefore be a second or two stale — which is
cosmetic, because the click that follows is planned server-side against the real index. An empty list always
comes with the network's status, so "nothing here" and "no hub here" are never the same message.

Every tab is keyboard-navigable, every value has a tooltip explaining it, and every destructive
action (void overflow, exclusion, clearing a group) confirms first.

---

## 7. Terminal UX

Vanilla 16× sprite work, standard container screens, and every ergonomic detail Tom's is missing.

**The screen is several detached tiles, not one panel** *(round 5)*. The mod's own card, the player's inventory
card, an icon rail down the left with the equipment card under it, and the scrollbar's card with the workstation
tiles under it each carry their own vanilla frame, and each ends where its own content ends:

- **Two cards, not one slab.** One panel meant one width governed both halves — a nine-wide grid gave the
  inventory a strip with fourteen pixels of nothing in it, a sixteen-wide grid gave it a hundred and forty.
  The inventory card is nine slots wide whatever the grid does, centered beneath the content panel.
  The Hub uses the same centered card; terminal equipment and keep controls follow its edges when resized.
  Real item slots and their drawn frames share the same geometry. A slot's item origin is one pixel inside
  its 18px cell, so visible inventory and armour/offhand cells have equal opposing margins.
  Inventory cells draw their own recessed frames in the mod's panel palette; a resource pack replacing
  Minecraft's container-slot sprite does not replace these frames.
- **The icon rail** carries help, sort, craft mode and quick deposit. Every one of them already existed; they
  were crowded into the panel's top row, competing with the title and the search box, and quick deposit was a
  keybind with nothing on screen saying so. *(The reference layout has seven tiles. A settings tile and a jobs
  tile are deliberately not built: the settings are client config with no screen of ours to open, and craft
  mode already opens the planner. A Workstations tile was built and then removed at the user's request, once the
  stations became side tabs of their own — a rail tile opening a list of the same stations was a second road to
  a place already one click away.)* The rail's tiles are drawn as the same bevelled tiles as the side tabs rather
  than as vanilla buttons, and craft mode shows as its tile **pressed in**.
- **The scrollbar is its own card**, outside the grid's well, so the well contains exactly the list.
- **Side tabs for Crafting and Tool Link workstations** (§4.10), under the scrollbar. A Crafting Terminal keeps
  its 3×3 as the selected first tab. Linked-station tabs fill the column down to the Inventory card, then a
  **second column** beside it *(user's call: "that will be enough for most users")*; only when both are full
  does the last slot become an overflow tile that pages through the rest, and the mouse wheel scrolls them too.
  The second column stands outside the width the menu fixes before the station list arrives, so the screen
  tells JEI about it and JEI's list moves out of its way. A plain terminal with Tool Links has a Terminal return
  tab; one without Tool Links keeps its compact layout. The terminal asks for the list once when it opens, so
  the shortcuts appear at once. *(The Workstations list view, which also showed empty and unloaded links, had
  only the rail tile to open it; with the tile gone it is unreachable, and whether to delete it or hang it on the
  overflow tile is open.)* Player inventory remains clickable. Clicking a linked vanilla station opens its
  inline page; its native title, frame and duplicate player inventory are clipped so the station controls
  occupy the crafting well. Modded stations use the composite side pane (§4.10). Clicking the first tab returns to crafting
  or the plain terminal's workstation chooser.
- **Keep-list icons sit flush beside the Inventory card.** A gold helmet keeps worn armour, a diamond pickaxe
  keeps the hotbar, and a torch keeps the offhand during quick deposit. **A chosen tile is pressed in** — a
  darker face with its shadow on the top and left, and its icon darkened with it — here and on every side tab.
  It replaced a blue edge on the chosen tile and a dimmed icon on the unchosen one; the user found the blue
  edges did not match the rest of the screen, and the dimming read the other way round from "pressed means on".
  Plain terminals offset Tool Link shortcuts one column to clear these controls.
- **A status strip** under the grid: how many of the network's item types you are looking at, and chips for the
  conditions that change what the grid means — a filter is on, part of the network is unreachable, a bench is
  present.
- **Armour and the offhand**, in a narrow card under the icon rail — the one change in the round that is a new
  capability rather than a new arrangement of an old one. A terminal could not swap armour before. It earns the
  exception because the terminal is the screen you stand at to reorganise, and "close the terminal, open the
  inventory, drag the chestplate, reopen the terminal" is four steps for the thing the screen in front of you is
  already about. Five slots in one well, labelled by vanilla's own empty-slot outlines rather than by a header:
  the card has to fit inside the inventory card's height or the whole composition grows and the item grid loses
  a row. Shift-clicking one deposits it into the network like any other slot, and the keep list's **A** and
  **O** letters protect them from quick deposit exactly as they always did.
- The **resize grip** moved to the mod card's bottom-right corner, since the scrollbar it used to sit under is
  no longer there.

- Scrollable grid, **resizable** 3–12 rows × 9–16 columns by dragging the corner; layout saved per
  player.
  - **Default 8 × 9, clamped to the window.** The default is deliberately taller than the 240 pixels vanilla
    guarantees a screen, because the old 5-row default made "scroll" the first thing anybody did with any
    terminal. The screen measures the window on open and asks for the tallest grid that fits, so a small window
    or a large GUI scale gets a shorter terminal rather than a panel whose resize grip hangs below the bottom
    edge — with the grip out of reach there would be no gesture left to shrink it with. On a 1080p screen at the
    scale Minecraft picks for it that lands on 6 rows, and on a Crafting Terminal on the 3-row floor: the
    crafting section's own header and well cost a row, which is the price of it reading as a bench rather than
    as a short shelf of the network. The clamp only ever shrinks: growing back when the window is enlarged
    would overwrite a size the player chose by hand. *(Added round 5.)*
- Search bar, syntax: text, `@modid`, `#tag`, `$tooltip`, `>count`, `!negate`. The button above the scrollbar,
  beside search, cycles **both ways (↔), separate (×), Terminal → JEI (→), JEI → Terminal (←)**. Its tooltip
  states the active direction. The choice is shared by standalone and backpack terminals and saved locally.
  Selecting an incoming mode adopts JEI's query immediately; outgoing mode publishes the terminal's query.
  Incoming changes never echo back, and separate mode leaves both searches independent.
  - **Both of those are client options** (`vstorage-client.toml`, `[terminal]`): `searchAutoFocus` and
    `jeiSearchMode`, both ways by default. The legacy `jeiSearchSync=false` still preserves separate searches;
    the button updates both settings together. Client rather than server because neither changes a rule or costs the server
    anything — and an auto-focused box swallows every keypress, the space bar quick deposit is bound to included,
    which is a real reason to want it off. *(Added in round 4; the auto-focus toggle had been described here
    since the first draft and never built.)*
- Sort by Name / Count / Mod, direction toggle, persisted in client config as one shared preference for full
  terminals and backpack terminal tabs. Both controls save immediately; every opening path and game restart
  restores the chosen mode and direction. The direction is what gives a-z and z-a, and the
  arrow is on the button so it can be found. **Descending shows ▲ and ascending ▼** — the arrow points at
  where the biggest value sits. It was the other way round until the user reported the arrows as backwards.
  - *Recently added and Durability were in this list and are gone (round 4, at the user's request).* Recently
    added could only ever mean "recent as far as this screen has seen" — the ordinals came from the deltas the
    open terminal watched arrive — so a terminal you just opened put everything in one bucket, and it was
    reported as "doesnt work but its also unneded". Durability worked but answered a question the Salvage Bench
    answers better and in the place you act on it: §4.14's candidates pane *is* that sort, permanently. Five
    entries on a single cycling button also cost four presses to get back to Name.
  - *Cluster order was in this list and has been removed.* It would need every row to carry which cluster it
    lives in, and the terminal deliberately syncs a network-wide aggregate with no per-cluster breakdown — §10's
    budget, at 50k items and eight open terminals, is the reason the aggregate is all that is sent. A sort order
    is not worth that. The Hub's Flow tab (§6) answers "where would this come from" properly, per item, on
    demand.
- **Non-stackables collapse into grouped rows** ("Diamond Sword ×7 ▸") with durability bars and
  enchantment icons on expand; search extends to `*enchantment`, `>50%`, `!damaged`, `#sword`. Ten
  looted stone axes take one row, not ten.
- **Quick deposit** (`Space`): dumps your inventory into the network through the routing rules —
  and respects a **Keep List** you control:
  - Always-keep toggles: hotbar, offhand, armour, and anything in `vstorage:never_deposit`.
  - **Slot locks:** shift-right-click a player-inventory position in the full terminal or backpack terminal
    to reserve/release it. A gold corner and tooltip show the reservation, including the corner on an empty
    reserved slot. Locks live on the player, never on an item: fireworks retain exactly the same components
    as a Sophisticated refill filter and merge into one stack. Protection remains through depletion, refill,
    wear and replacement; moving an item away leaves its old position reserved. Identical items in other
    positions remain unprotected. Locks persist across reconnects and respawn. Legacy component marks
    migrate to their original player positions and are removed from the items; old type pins still work
    until the lock gesture converts one into a single slot reservation.
  - A quick-deposit key already held when opening the screen must be released and pressed again. Key repeats
    never trigger another dump, including when Inventory Move keeps Jump active while opening the terminal.
  - **From a backpack:** deposits everything *except* what the backpack's own memory slots claim,
    so an adventuring loadout refills itself and the loot goes to the network. Works from the
    Sophisticated backpack UI too (§9).
  - Preview on hover: a ghost count of what would move, before you press it.
- Withdraw: click = stack, right = half, **ctrl = exactly one**, middle = max stack, shift = to inventory,
  drag-split. Reserve breaks confirm (§5.3).
  - Holding Shift freezes item positions in both terminal grids while stock counts continue updating.
    Depleted cells stay empty and cannot withdraw a different item. Release Shift to apply sorting, new items,
    recent crafting pins and count-based search changes. Explicit search, sort or group changes rebuild immediately.
  - *Ctrl was added in round 4*: the list above had no way to take a single item, so the smallest amount the
    grid would hand you was half a stack. The gestures are also listed on **every cell's tooltip** now — five
    gestures, one of them modifier-only, written down nowhere was how "there is no way to take 1 item" got
    reported about a grid that has one.
- Tooltips show the total held, and how much of it is currently offline. **Not a per-cluster breakdown** —
  see the note in §5.6: the terminal is sent an aggregate and has no per-cluster numbers to show. The Hub's
  Flow tab (§6, tab 3) is where "which cluster" is answered.
  Item-grid counts use a smaller font scale fitted to sixteen pixels including shadow, measured against the
  active resource-pack font. K/M/B/T/Q/E abbreviations cover every count; tooltips retain the full exact count.
- Empty states that say what to do ("No hub found — place a Network Hub and connect it with trims").
- Chest-open sound on deposit; subtle item-fly particles from terminal toward the receiving cluster
  (`routingParticles`, on) so routing reads at a glance.
- Rebindable keys: quick deposit is a mapping in Controls under **Vanilla Storage**, defaulting to Space.
- Full keyboard navigation and narration strings. **Not built.** The item grid is not made of vanilla slots
  (§10), so vanilla's own slot narration cannot cover it and this has to be written rather than inherited.

---

## 8. Cosmetics: one base coat, faces, facades, dyes, joins

*Rewritten in round 4. The three decisions behind it were the user's, and they change this section more than
anything since the first draft: **one base coat for the whole mod**, appearance comes from **facades only**, and
a **Paint Brush** owns it.*

### 8.1 A block is a base coat plus a face

Every block's texture used to be its whole appearance, fifteen times over — a Storage Terminal's front was a
picture of a frame *and* a screen, once per frame material. That is 405 files, and thirty more for every block
added.

It is now two layers, composited by the model:

| Layer | What it is | How many |
| --- | --- | --- |
| **Base coat** | The frame every block in the mod shares. One texture. | **1** |
| **Face overlay** | A 16×16 with alpha saying what this block *is* — a screen, a grid, arrows, a rack. | **one per role** |

A decorated face gets two quads at the same coordinates rather than one: the base coat, then the overlay a hair
proud of it. Vanilla does exactly this for a lit furnace's front. It costs one extra quad per decorated face,
which is nothing against a chunk mesh, and it replaces 405 block textures with one shared base coat and small
role overlays. A new network block costs **one** overlay file instead of thirty.

Three things fall out of the split that could not be done before it:

- **A facade replaces the base coat and leaves the overlay.** A terminal disguised as oak planks still has its
  screen on the front, so a camouflaged wall stays usable instead of becoming a puzzle.
- **A face can be hidden.** "Hide this face" means "do not draw this overlay" — see §8.3. With one flat texture
  per face there was nothing to hide separately.
- **A cable is one overlay and a slim model** (§4.16) rather than a new texture set.

**A block is baked with the faces it is designed with, and hiding is subtraction.** A block you stand at carries
its overlay on its model's front; a block with no front to point at — a link, the hub, the Tool Link, the three
wireless blocks — carries it on all six. Hiding a face removes a quad the model already baked; it never adds one.
The alternative was six booleans on the blockstate, which multiplies every block in the mod by 64 and, with a
facing and a dye already on there, puts the automation nodes past six thousand states each. Baking the natural set
is also what lets a block's inventory icon be its own model, since an icon is drawn with no position to look a
per-block face mask up for.

One consequence to state, because it is the one thing this arrangement cannot do: the **multi-sided** option
described in §8.3 — a decoration on several sides of a block that has one front — needs quads that were never
baked, so it is not available. It is a face-screen feature and it waits with the face screen.

### 8.2 Wood variants are gone; facades are the whole system

*(Round 4: "remove scroll type changeing, replace with trimming fully".)* The fifteen frame materials and the
sneak-scroll that cycled them are **removed**. `WoodVariant` is off the blockstate, the loot function that copied
it is gone, and appearance is facades and dyes.

The reasoning is that variants were a second appearance system competing with facades, and facades win on every
axis: more choices, no scrolling, and they already worked on every block. Two consequences worth stating:

- **An existing world's blocks change appearance once, on load**, falling back to the base coat. Nothing breaks;
  they were only ever a texture.
- **Sneak-scroll becomes free again**, which the Config Card (§4.12) is already using and which §8.3's Paint
  Brush took up in round 5. Two features competing for one gesture was going to be a problem shortly regardless;
  three of them share it now, and they share it by *which item is in your main hand*, which is the only
  disambiguation a player can see. **The removal took the whole listener with it and nobody noticed for a
  round** — the Config Card's cycling is documented in §4.12 and had simply stopped existing. Round 5 put it
  back.

Dyes stay. Sixteen colours multiplied over one base coat is the cheap axis, and it survives the split untouched.

### 8.3 The Paint Brush

Appearance is one item's job now, and it is not the Tuner's. *(Round 4: the Tuner becomes the cable wrench,
§4.16.)* **Every appearance change in the mod needs the brush in hand** — there is no bare-handed gesture left,
which is round 3's request taken literally: *"changing color and texture should be done while using a tool, not by
hand, it's hard to do anything with a block in your hand"*.

**Sneak-scroll while holding the brush chooses what a click does.** *(Round 5.)* Round 4 shipped a brush whose
gestures were decided entirely by the other hand, which was the right rule and used every click the brush had —
and §8.3's face screen needed one more. So the fifth gesture is not a click at all: it is the wheel, the same
input §4.12's Config Card uses for its slots. The mode is on the brush's tooltip and on the actionbar as you
scroll, so it is still a thing you can see rather than a thing to be told.

| Mode | Right-click one of our blocks | Other hand |
| --- | --- | --- |
| **Wear a block** *(default)* | Wear that block's appearance as a facade | The donor block; it is spent |
| **Recolour** | Recolour it (§8.2 — dyes stay) | The dye; it is spent |
| **Faces** | Open the **face screen** for that block | — |
| any | **Sneak**-right-click strips the facade; the donor pops out | — |
| any | With a copy armed from the face screen: paste its faces here | — |

The other hand still supplies the material, because a dye or a donor is a thing you have to be holding either
way. What changed for a player who never touches the wheel is that the brush now says what it wanted instead of
guessing: a dye in hand while the wheel is on *Wear a block* is a sentence, not a spent dye.

**The empty-hand face toggle is gone**, and it is the one real loss in the change: clicking the face you meant
was one click and it is now two. What it buys is a screen that can show all six faces at once — which the
gesture never could — and the only place the copy-from scopes could have lived.

Facadeable: cables and trims, Storage and Tool Links, the three nodes, terminal back faces, the hub and the
wireless blocks — and every cable form of those (§4.16). Not the Storage Monitor: it is a two-pixel plate whose
whole front is the screen, so there is no frame there for a donor to replace. Not the Armory Rack or the Backpack
Dock either — their own faces are what make a room of them read as a gear room.

**Blocks with a block entity cannot be donors.** A facade is a picture and a chest is not one; it is also exactly
the block somebody is most likely to be holding when they reach for something to paint with, and eating it to
paint a wall is not a trade anybody agreed to.

**Rendering** samples the donor block's baked quads, preserving biome tint and connected-texture behaviour where
the donor supports it. A whole storage wall can read as plain oak planks.

**Hiding a face hides the overlay only.** The base coat stays, so the block is still a block, just an anonymous
one *(round 4: "hide the overlay")*. Drawing nothing at all was the alternative and it was rejected: it looks
like a hole in a wall and it stops the block being a full cube for lighting.

**The face screen** *(round 5)*. Opened by the brush with its wheel on *Faces*. It draws a **net of the cube**
rather than a list of six rows — six named rows are six things to read and a net is one glance — with the back
face on a row of its own, since a net cannot show it. Turning a face off applies immediately; there is no OK
button, because the block is right there behind the screen.

It also carries **copy faces onto**, in three scopes:

| Scope | What it reaches |
| --- | --- |
| The next block I click | Arms the brush. The next of our blocks you right-click gets these faces. |
| Everything touching | Every block of the same kind reachable through touching blocks of that kind. |
| Everything on this network | Every block of the same kind on the same network (§6). |

**A copy carries the faces and nothing else** — not the facade, not the dye. Two reasons, and either alone
would settle it. A facade costs the donor block and a dye costs the dye, so a copy that carried them would be a
button that quietly spends a hundred items out of your pack, or refuses because it cannot; and a dye is not
purely cosmetic, since under `colorSegregation` it is wiring (§3.2), so a cosmetics screen that copied it could
split a network in half. The facade and the dye stay one-block gestures where the price is visible one block at
a time.

**The network scope is undoable rather than confirmed.** It can repaint a hundred blocks, and a confirmation
dialogue asks a player to predict what a hundred blocks will look like where an undo lets them look. The undo is
one step deep, faces only, and is **not saved** — it survives the screen closing and a walk across the base, not
a server restart. A copy larger than 4096 blocks paints but records nothing, and says so.

**Unloaded blocks are skipped, not loaded.** Reading a block's state is what says what its *default* face mask
is, and forcing chunks in to answer that would make a cosmetics button the most expensive thing in the mod on a
large base (§10). The message names how many blocks actually changed.

**Multi-sided is not built.** §8.1 bakes the overlay on designed faces only, so "draw the marking on every face"
needs a second model rather than a toggle. A control that toggled and did nothing would be worse than its
absence; it is listed here so it is not mistaken for an oversight.

### 8.4 Facades never hide the network from you

Holding the Tuner switches facaded blocks to an outline overlay: the wiring run, its colour, cluster bounds and
link positions, all clearly visible while held and invisible the moment you put it away. Maintenance never means
breaking walls to find a trim. The outline traces the *silhouette* of each group rather than marking every block,
so a run of six chests reads as one shape.

### 8.5 Art rules

No emissive textures, no animated GUI, vanilla wood/metal palette, 16×16, silhouettes readable from 8 blocks. No
hardcoded colours; all sprites in standard paths for resource packs. **The base coat is drawn undyed** — it
carries the tint index and the dye is multiplied over it at render time, so a saturated base coat cannot be dyed
convincingly. **Undyed is copper**, and that is a tint too: an undyed block multiplies the same near-grey texture
by `TrimColor.UNDYED_TINT` rather than drawing it unchanged. Copper drawn into the texture was the alternative, and
it loses because a multiply only darkens — blue over copper is a near-black purple. It also makes White a real
dye (pale steel) instead of one that looked like no dye at all. Block item icons and the Backpack Dock carry the same
constant, so nothing undyed is ever the grey texture itself — except the **Armory Rack**, which uses vanilla oak
planks under a thin spruce rim and is never tinted (§4.13 furniture, not wiring). **The overlays carry no tint
index at all**, which is the point of the split: a dyed terminal tints
its frame and keeps its screen the colour it was drawn. See `docs/TEXTURES.md` for the full inventory and the
per-face detail.

### 8.6 The base coat joins itself

*(Round 6, the user's request: "i would love to make the blocks connected".)* A run of our blocks draws as **one
continuous frame** rather than as a stack of separately-framed boxes. A storage wall reads as a wall; the join
lines appear only at the edges of the run and around the notches in it.

**One authored texture becomes five.** §8.1 made the base coat a single file shared by every block in the mod, and
that is exactly what makes this cheap — the whole mod's connected frame is five 16×16 pictures, not five per
block and not the classic forty-seven per block:

| Tile | Frame drawn on | Used where |
| --- | --- | --- |
| `block/base` | all four edges | a block standing on its own — also every item icon and every particle |
| `block/base/row` | top and bottom | a horizontal run |
| `block/base/column` | left and right | a vertical run |
| `block/base/interior` | nothing | buried in a wall |
| `block/base/corner` | the corner elbows only | an inside corner, the frame turning round a notch |

**A face is drawn as four quadrants, not as one of forty-seven whole tiles.** Each quadrant asks three questions —
is the neighbour along u joined, along v, and diagonally between them — and those eight combinations map onto the
five pictures above. Forty-seven tiles would be forty-seven pictures to draw and to keep mutually consistent for
ever, against five. A face whose four quadrants agree is emitted as the single quad it was baked with, which is
almost every face in a real base, so a wall of trims stays at six quads a block and only the blocks at a corner
pay for four (§10).

#### What joins

Two neighbouring blocks join when **all** of these hold:

- both are ours, carry the `color` blockstate, and want to join — which leaves out the Armory Rack and the
  Backpack Dock (no `color`, not on the wiring graph, furniture rather than wiring) and the Storage Monitor (a
  two-pixel plate with no 16×16 frame to continue into);
- **neither is a cable.** A cable is a six-pixel core and three arms; a join line drawn across that reads as
  damage (§4.16);
- **neither is wearing a facade.** A facade replaces the base coat (§8.1), so there is no frame of ours on either
  side of the join;
- **their dyes are equal.**

That last one is the interesting one, because the rule asked for was *same network*, and for the neighbours a
connected texture looks at, **same dye and same network are the same predicate**:

- `NetworkGraphData.connects` joins two *face-adjacent* positions unless a cable cut separates them or
  `colorSegregation` says their colours may not meet. A network is one connected component of exactly that
  relation (§3.3), so between adjacent blocks "same network" has no input beyond cuts and colour — there is no
  traversal to do.
- Cuts are a cable gesture (§4.16) and cables never join a base coat, so cuts drop out.
- With `colorSegregation` on, the graph joins colours that *may* meet, which includes undyed to anything. This
  test wants them *equal*, which is stricter — so every join drawn is a join the graph also made. With the option
  off the graph joins everything adjacent and it holds trivially. The stricter test is also the visually correct
  one: a frame line that vanishes across a colour change reads as a missing texture, not as a join.
- The twelve diagonal neighbours are not face-adjacent, so none of the above reaches them directly. It does not
  have to. **The diagonal is only consulted when both of that quadrant's edges are already joined** — that is a
  property of the tile table, pinned by `BaseCoatTileTest.diagonalOnlyMattersInsideACorner` — and those two edges
  are an L of face-adjacent same-dye blocks that reaches the diagonal. So wherever the answer can depend on a
  diagonal, that diagonal is on this block's network.

The consequence is worth stating plainly, because it is the reason this is not a §10 risk: **there is no client
copy of the wiring graph, no sync packet, and no re-mesh when a network merges or splits.** Every input is a
blockstate, and vanilla already re-meshes a chunk section when one of those changes — including the neighbouring
section across a chunk boundary, which is what makes a wall update on both sides of a seam with nothing being told
to invalidate. Sending the network id would also have been wrong on its own terms: `WiringGraph` renumbers
components on every merge, so the id is not stable enough to key a mesh on.

#### What it deliberately does not do

- **It does not signal network health.** A wall with no hub, or with two, still draws as one wall. Inertness is
  said with a red outline and a chat line (§3.3, §8.4). A texture that quietly changed shape when a hub broke
  would be a diagnostic nobody could read, and §8.4's promise is that appearance never hides the network from you
  — not that appearance reports on it.
- **It does not join to a facade, or to vanilla chests and barrels.** A cluster of vanilla containers is the mod's
  core metaphor (§3.1) but their textures are not ours to redraw.
- **It has no config toggle.** One appearance, and the way to break a wall up deliberately is to dye part of it —
  which is a gesture that already exists, is visible in the world, and under `colorSegregation` already means
  something.

#### Where the art stands

All five tiles are drawn, as a set, by `tools/generate_base_coat.py`: a 2-pixel bevelled frame round a seamless
brushed field, with every tile cropped out of one render of a small wall so that no quadrant can disagree with its
neighbour. `docs/TEXTURES.md` §2.1 and §6 say how, and why the reference's diagonal "strike" was taken out. The
PowerShell deriver that stripped edges off the old flat placeholder is deleted.

---

### 8.7 Decorative base coat forms

Players can craft the default copper base material as a Base Coat Block, then craft matching slabs and stairs.
These three are ordinary building blocks: they have no wiring, dye or paint state and do not join the network.
All three forms join matching exposed coplanar copper surfaces. A half-block occupancy snapshot comes from
native full/slab/stair shapes, including top slabs, upside-down stairs, inner/outer corners and waterlogging.
Shared hidden faces disappear; coplanar faces from separate stair elements form one surface rather than
retaining internal box seams. Borders follow the outer surface silhouette at a fixed two-pixel width.
Inward tread/riser folds remain plain copper on both meeting faces, including straight, inner/outer and
upside-down stairs. Solid backing continues the field across these folds without rendering buried faces;
convex step nosings and exposed side outlines retain their borders.

**A full block can join half of its tall side to a slab.** The matching half opens into the slab's surface;
the remaining exposed half keeps its border. Slab rows and stair/slab combinations join wherever surface
height and plane match. Different heights retain borders at convex step edges, not at inward folds.

Texture scale remains **one source texel per model pixel** on every patch. The field keeps its normal scale;
cut edges sample narrow strips of the same copper frame. World geometry and isolated item/fallback models
use the same surface algorithm. Native shape, placement, collision, waterlogging and item transforms remain.
No stretched whole-face UVs or extra coplanar overlay faces are used.

Shape reads occur only during chunk meshing. A bounded 512-entry mesh cache is shared across building
states and recreated on resource reload. Full cube faces retain one/four-quad connected-tile shortcuts;
an isolated full cube uses six quads and an isolated half slab uses fourteen. No tick or network work is added.
All six copper tiles derive from the same brushed field as §8.6.
Functional blocks keep the framed connected coat.

All mod blocks use pickaxes as their effective mining tool, including terminals, rack, backpack dock and
monitor that previously retained wood-era axe tags or lacked a mining tag. The existing drop requirements
are unchanged and no new tool tier is required; even a wooden pickaxe is effective.

All cables keep branching world models (§4.16); their inventory models show straight segments because
there are no neighbours in an inventory. Tool Links receive the same block tint source as other dyeable nodes,
so their exposed base coat draws copper by default and the chosen dye when painted.

## 9. Sophisticated integration

### 9.1 Backpack Terminal Upgrade (the split-menu answer)

Instead of fighting Minecraft's one-menu-at-a-time limit, the integration ships as **a Sophisticated
Backpacks upgrade item**: craft the **Terminal Upgrade** (Sophisticated upgrade base + Storage Chip +
amethyst block), slot it into a backpack, link it to a hub, and the backpack UI gains a **full crafting
terminal window to its left**. Its open/close toggle stays on the **right**, in the native upgrade-tab row.
The backpack's upgrade slots remain between the window and the backpack.
The scrollbar sits two GUI pixels from the upgrade rail. When workstation tabs fit below that rail, their
second column uses the space beneath it, bringing the terminal closer; overlapping heights reserve both columns.

- Exactly the adventurer/builder case you described: tools and keepsakes stay in the backpack,
  network items stay one click away while you build.
- Reach follows §4.11 — Resonator range normally, anywhere (and cross-dimension) once a Beacon
  Uplink is up. Out of reach, the terminal shows the reason.
- Quick deposit from this screen honours the backpack's memory slots (§7). The button empties the
  **pack**; holding shift empties your own inventory instead, minus the keep list.
  Space dumps player inventory to the **Backpack/System** destination selected by the B/S inventory-target
  control, the same choice as inventory shift-click. Both destinations obey player slot locks, category
  toggles and never-deposit rules. Backpack insertion respects capacity and the native locked owner slot;
  refused items stay in player inventory. Backpack mode works without network reach. Search and workstation
  editors retain their text input; a held-on-open key still needs release before the first dump.
- The **B/S** button selects the destination for the next player-inventory shift-click: **Backpack** or
  **System**. Selecting a destination moves no items; it is independent of bulk deposit and crafting-output
  routing. The choice is saved in `terminal.backpackShiftClickToNetwork` (Backpack by default). Closed tabs
  retain ordinary backpack handling. Refused System transfers stay in their source slot, including partial
  transfers. The backpack's owner slot and generated crafting results cannot be moved by this gesture.
  Keep toggles apply to bulk deposit, not deliberate single-slot moves.
  Inventory Essentials and Mouse Tweaks shift-drag use the same System transfer path, including partial/full
  refusals. Both the game-mode and Sophisticated screen quick-move paths are intercepted before native
  backpack prediction and their click packets, including when both mouse mods are installed together.
- **H / O / A** toggles below the backpack inventory use the standalone terminal's diamond pickaxe, torch and
  gold helmet icons to keep hotbar, offhand and worn armour during player deposit. Enabled tiles are pressed in.
  They use the same saved player settings as the standalone terminal. The open backpack's own slot and equipment
  vanilla refuses to remove remain protected even when these toggles are disabled.
- The left control rail includes a real **armour/offhand HUD**: four armour slots and an offhand slot, with vanilla
  equipment restrictions and empty-slot outlines. Its card is included in minimum-window fitting.
- Full terminal layout: **nine columns and ten rows** of network items by default, search beside the title,
  detached left control rail and right scrollbar, a status row, then a real 3×3 crafting grid and result in their
  own well. The terminal's height is independent of the backpack and centers beside it. The backpack provides
  the player's inventory; the terminal does not duplicate it.
- **Tool Link workstation tabs** use **two vertical columns of three tiles** below the scrollbar, filling down
  the first column before the second, with Crafting first. Vanilla stations open their native
  controls in the crafting well while the backpack, network grid and search remain open. Tall pages scroll;
  recipe selection, anvil names, enchanting, beacon controls and station XP claims retain their server rules.
  Up to five stations fit beside Crafting; an overflowing list reserves the last tile for paging four stations
  at a time. Mouse wheel pages the rail too. The list reloads automatically when the system comes online or
  wireless reach returns, without reopening the backpack. Selecting Crafting, closing the tab or losing the link releases
  temporary station inputs through the native menu; the backpack upgrade's crafting grid remains persistent.
  Modded stations use the existing native-screen fallback and its reach limit (§4.10).
- Resize from the bottom-left grip, growing away from the backpack. The size button cycles columns; Shift cycles
  rows. Both dimensions are stored **on the upgrade**, so different packs can keep different layouts. The shared
  terminal limits are 9–16 columns and 3–12 rows, fitted to the available screen space including both rails.
  Older narrow-strip preferences normalize to nine columns. At a GUI scale where the complete minimum window
  cannot fit, the right toggle opens the standalone terminal instead.
- Hideable: click the native right-side upgrade toggle to close the left window, and click again to reopen.
  A closed terminal does no network polling. The status row has connection details on hover.
- The swap button flips between backpack and terminal in one click, carrying the search text across.
  The full-screen fallback and swap both open a crafting terminal; resizing preserves that mode and wireless reach.
  The full terminal shows **B — Return to backpack** when opened this way. It restores the same native backpack
  context, including after resize, and refuses a different backpack placed in the original slot. Closing the
  terminal discards this temporary return context; ordinary wireless and wall terminals do not show this button.
  Hidden Craft controls leave no blank tile in either action rail; later controls move up until Craft returns.

The backpack terminal key discovers owned backpacks through Backpacks' native inventory provider, including
equipped handlers. It skips bags without an enabled linked upgrade and opens the full crafting terminal
directly. The source backpack stays protected; removing/relinking its upgrade or replacing its contents UUID
revokes access. Resize preserves the source and **B — Return to backpack** opens that same native context.

**The integration uses Core's native upgrade API.** Sophisticated Core's
`UpgradeGuiManager.registerTab` takes a third-party upgrade's GUI region directly, keyed by our own
item's registry id — no shim, no mixin, nothing to be added to an allow list. The details are in
`docs/API-NOTES-26.2.md` §21. The full left window belongs to the native backpack menu, and the swap button
opens the standalone terminal. Both network crafting and the backpack remain usable side by side.

**The controls.** A search box with §7's full vocabulary and optional JEI search sync, network items with
non-stackables grouped as they are in the terminal, plus help, deposit, swap, size and sort controls.
The normal **Craft mode C button** appears when the network has an Artisan Bench. It opens the same planner,
with amount, recipe-choice chips, job cancellation and reserve confirmation, while the backpack stays open.
Click an item for a stack onto the backpack menu's cursor, right-click for half, Ctrl for one, or hold Shift to withdraw
into your inventory. Click while carrying something to deposit it instead, including over empty network cells.
Place ingredients into the nine real crafting slots and take the result normally; Shift-click crafts one output
stack, and Shift-double-click crafts the bounded maximum (§4.5). Inputs persist when the window closes or the upgrade is removed.
Automatic refill draws matching ingredients from the linked network while crafting; its toggle, explicit
refill, clear-to-network and output destination sit inside the crafting well beside the 3×3 inputs. At the well's
inner right edge, previous (up) and next (down) flank the current output's icon. Clicking that icon opens matching
outputs; scrolling reaches longer lists, and choosing one or pressing Escape closes the chooser. Matching-result
selection changes which valid recipe the same inputs produce; it consumes
nothing. Shift-click output targets either player inventory (P) or backpack (B). Clear keeps inputs that the
network cannot accept. Search and reversible Name/Count/Mod sorting use the full terminal's client view.
JEI's **+ recipe transfer** fills these persistent inputs from the existing grid, unlocked backpack/player slots
and online network stock. Shift-transfer fills complete sets up to stack limits. Chosen resources retain their
components; the recipe id selects the intended matching result. Incomplete sets return borrowed items and do
not replace the grid. Leftover old inputs return to non-voiding network storage, then inventory, then the floor
if both refuse (§5.6). JEI R/U also sees virtual network items and planner rows, and excludes the full side window
from its ingredient-list area. Ordinary Sophisticated crafting upgrades retain Core's transfer handler.

- **The network grid is not made of slots**, the same decision the terminal's grid made and for the same
  reason (§10).
- **The terminal asks; nothing pushes.** It polls once a second with the index version it already has,
  and a server whose index, status and Craft-button availability have not moved answers with nothing at all. Workstations reload once on
  the transition online, without periodic Tool Link scans. A closed tab asks nothing.
- **Reserves are confirmed by clicking again** rather than by a dialog (§5.3 still holds: a player
  may always break a reserve, never by accident). A modal over somebody else's screen would be a
  modal over somebody else's screen; the refusal is an actionbar sentence and the second click is
  the confirmation.
- **The upgrade is linked exactly like a Wireless Terminal**, by right-clicking a hub, and carries
  the same component — so §4.11's reach rules apply to it with no second implementation.

Everything else in the mod works with Sophisticated absent, and so does this item: it is registered
either way and simply says what it needs, because an id that exists in one install and not the other
is a world that cannot be opened in the other.

### 9.2 Sophisticated Storage specifics

- **Limited barrels are drawers**: honour per-slot limits, upgrade-modified capacity, and their
  void/compacting upgrades rather than fighting them. They carry the drawer priority tag —
  `vstorage:priority/drawer_like` names them as optional entries, so a game without Sophisticated still loads one
  tag file rather than an error. The upgraded barrels, chests and shulkers are in `priority/bulk` the same way;
  the vanilla-tier Sophisticated barrel and chest are deliberately not, because they hold a chest's worth and
  belong at the 0/0 baseline beside the block they copy.
  - Honouring the limits themselves needs no code: routing goes through the container's item-handler capability,
    so a limited barrel's per-slot cap, its upgrade-modified capacity and its void and compacting upgrades are
    all already the answers we get back.
- **Still to do:** respect their controller/storage-link system, so a container already claimed by a
  Sophisticated controller makes our Storage Link warn instead of double-managing it. And read their display and
  lock state so terminal counts match the block.

### 9.3 Other compat

JEI / EMI / REI (recipe transfer, search sync, ghost-slot drag), Jade / WTHIT (cluster info on
look), Iron Chests, Curios (wireless terminal in a slot), Modonomicon or Patchouli for the manual
(§11). All soft dependencies.

**Curios:** both wireless terminal variants fit a dedicated one-item **Wireless terminal** slot supplied by
the mod, as well as compatible generic Curios slots. Link the item before equipping it and use the wireless
key. Only active equipped slots supply access; cosmetic storage does not. Removing the terminal revokes the
session, including after resize. No Curios classes are loaded when the optional mod is absent.

**Optional GUI overlays:** TrashSlot registers native layouts anchored to the real player inventory card
on Terminal, Hub, Artisan Bench and Armory Rack screens, keeping its trash slot and icon attached across
resize/resource reload. Native snap coordinates refresh with current card bounds, including Sophisticated's
own backpack layouts. Embedded Tool Link screens do not take over the outer menu's TrashSlot state or draw
another slot in their local viewport. Visibility and lock toggles remain native per-menu settings.
FTB Library's sidebar moves its drawing, click area and recipe-viewer exclusion
together to the nearest free visible location when a terminal or Tool Link composition occupies its configured
corner. Native sidebar settings remain intact. If the whole sidebar cannot fit in available space, its native
placement remains; resizing the screen or editing FTB's sidebar layout supplies room.

**Naming an item without holding one — the two halves.** Every filter in the mod is written by clicking an item
in your own inventory, which is a good gesture that cannot reach an item you are not carrying. Both halves of
the answer are in, and they are deliberately independent so that neither needs the other installed:

1. **Drag from a recipe viewer**, which is this section's ghost-slot drag. It reaches every item in the game.
2. **The network item picker**, a dropdown under the entry box that lists *what this network holds*, filtered
   by §7's own search vocabulary and sorted most-held first. It is on the Hub's Filter and Reserves tabs, on an
   automation node, and on the Salvage Bench's Automation tab — the four places a filter is written. Rows carry
   the count and name the part that is offline (§3.3), so "the network holds 9,042 of these and cannot reach
   4,096 of them" is a row rather than a tooltip. An empty list says which kind of empty it is: nothing matched,
   or this block is not on a network.

   One request per opening, never a subscription — a picker is up for seconds inside a screen that is about
   something else, and subscribing would charge every open Hub for a list nobody is looking at (§10). Counts may
   therefore be a second or two stale, which is safe: a click writes a *name* into a filter, and the insert or
   extract that eventually follows is planned server-side against the real index. *(Picker added round 5; its
   packet shipped round 4.)*

---

## 10. Performance — the part that decides whether this mod is good

Naïve implementations walk every connector and poll every container every tick. That is the failure mode
to engineer against from commit one.

**No per-tick traversal, ever.** The network graph is event-driven:

- Trims and links have **no block-entity ticker**. Connectivity comes from blockstate, and the graph
  lives in per-level saved data keyed by packed `BlockPos` longs.
- Placement/breakage does an **incremental** update: a union-find style merge for additions;
  removals do a **bounded local re-walk** from the affected node only, with an early-out when both
  sides are still reachable. Full rebuild happens only on hub placement or an explicit rescan.
- Cluster membership is cached per cluster id with a dirty flag; a chest placed against a wall
  touches one cluster, not the network.
- Neighbour updates are **coalesced per tick** — a player breaking a wall with an explosion produces
  one rebuild, not eighty.

**Index, not polling.** Each network keeps an aggregate item map plus per-cluster slot snapshots.

- Our own operations update the index synchronously — free, and always correct.
- External changes (a player opening a chest, a hopper feeding it) are caught by a **staggered diff
  scan**: each cluster is diffed at most every `scanInterval` ticks (default 20), clusters spread
  across the tick window, with a hard `maxScansPerTick` budget and an adaptive back-off for
  clusters that never change. Containers exposing change notifications skip polling entirely.
- Terminals get **deltas only**, only while open, and only for the clusters they can see.
- No work at all happens for a network with no open terminal and no active automation node.

**Client-side is where the CPU goes.** Sorting, filtering, and search run on the client against the
synced index, so typing stays instant regardless of server tick rate.

**Budgets are visible, not hidden.** The Diagnostics tab reports actual measured scan cost per tick
and rebuild count per minute, so a laggy setup is diagnosable by the player rather than a mystery.

**Targets, benchmarked in CI:** 512 clusters / 50k items / 8 open terminals under 0.5 ms per tick
server-side; terminal open-to-interactive under 100 ms; zero allocation churn in the scan loop;
graph update for a single block place under 50 µs.

---

## 11. Onboarding: tooltips and the Storage Manual

With this many blocks, discoverability is a feature.

**The manual is two panes** *(round 5)*: the chapter list beside the page, rather than paging through fourteen
chapters with no index. A manual you page through is a manual you read once — every question after that is
"where is the bit about groups", and the answer used to be fourteen presses of a button. The turn buttons stay,
because a chapter is still several pages; the list chooses the chapter rather than replacing the reading. The
footer names the screen you came in from, which is what makes the '?' feel like a footnote rather than like
leaving.

- **Every block and item has a one-line "what it does" tooltip**, always visible (not shift-gated),
  plus shift-detail with the mechanics. Example: *Storage Link — "Puts a whole cluster of touching
  containers on the network."*
- **In-world hints**: placing a link with no hub on the network, or a trim that connects nothing,
  shows an actionbar hint with the fix.
- **Storage Manual** — a guide book, built in rather than depending on Modonomicon or Patchouli, **craftable
  from a book and a Storage Chip**. *It was specified as a gift on your first Storage Chip craft; it is a recipe
  instead* — the chip is already the gate, an item pushed into your inventory is an item you did not ask for, and
  a recipe is a thing you can make again after losing it. Fourteen chapters, in this order:
  1. Quick start: hub, trim, link, terminal.
  2. Clusters and exclusion.
  3. The priority ladder, worked example: drawer bank + chest overflow.
  4. Reserves.
  5. The keep list.
  6. Filters.
  7. Cluster groups.
  8. Storage Monitors.
  9. Armory Racks and non-stackable grouping.
  10. Automation nodes.
  11. The crafting planner and every upgrade.
  12. The Salvage Bench and uncrafting by tier.
  13. Camouflage and decoration.
  14. Troubleshooting and the Diagnostics tab.
- **Every screen has a "?"** that opens the manual at that screen's own chapter and hands you back to the screen
  when you close it. Wireless, Tool Links and the Sophisticated integration are the three subjects the book does
  not have a chapter for yet, and are the next three to write.
- **Still to do:** book entries linking to the recipe they describe.

---

## 12. Progression and recipes

Vanilla-tier, no new resources. Shared **Storage Chip** (amethyst shard + copper ingot + redstone).

| Item | Sketch |
| --- | --- |
| Storage Trim ×8 | 6 copper ingots + 1 redstone + 1 iron nugget |
| Storage Link | copper block + chip + iron ingot |
| Network Hub | iron block + 2 chips + redstone block |
| Storage Terminal | chest + chip + 4 planks |
| Crafting Terminal | Storage Terminal + crafting table |
| Artisan Bench | Crafting Terminal + iron block + 2 chips |
| Sub-recipe / Substitution / Speed / Bulk / Workstation upgrades | chip + book / lapis / redstone block / chest / iron block |
| Import / Export Node | Storage Link + hopper / dropper |
| Stock Node | Export Node + comparator |
| Storage Monitor | Storage Link + item frame + glass pane |
| **Armory Rack** | 4 planks + 2 iron ingots + chip + 2 sticks |
| **Salvage Bench** | iron block + grindstone + chip + 2 iron ingots |
| **Tool Link** | iron block + amethyst block + chip (one recipe — see §4.10 on why not per station) |
| **Wireless Crafting Terminal** | Wireless Terminal + crafting table (§4.12 — an upgrade of the plain one, not a parallel branch) |
| Tuner | iron ingot + amethyst shard + stick |
| **Paint Brush** | stick + copper ingot + any wool (§8.3 — the cheapest tool in the mod, because appearance costs nothing else) |
| Wireless Terminal | Storage Terminal + ender pearl + amethyst block |
| Resonator | amethyst block + 4 copper ingots + chip |
| **Beacon Uplink** | Resonator + diamond block + 2 amethyst blocks (plus the beacon itself: 164 mineral blocks) |
| **Echo Anchor** | 4 echo shards + amethyst block + chip |
| **Backpack Dock** | iron ingot + chip + 3 leather + 4 copper — the materials the tray is drawn in (§4.9) |
| Backpack Terminal Upgrade | Sophisticated upgrade base + chip + amethyst block |
| **Cables** (§4.16) | one for one from the block they are the thin form of, and back again — Trim, Link, Tool Link and the three nodes |

Trims are deliberately cheap. The real gates are the hub, the Tool Links, and the beacon tier.

**No recipe carries a frame material any more.** §8.2 removed the fifteen wood variants, and with them the reason
the terminal's recipe existed fifteen times: a shapeless ingredient matches an item rather than its components, so
a recipe with one terminal in it could not tell a cherry terminal from an oak one and had to be told which to make.
The frame is `#minecraft:planks` now and takes whatever wood you have, which is the more vanilla answer — and the
Crafting Terminal recipe is finally exactly what this table always said, a terminal and a crafting table, having
lost the extra plank it only ever needed for that disambiguation.

---

## 13. Decisions and remaining questions

**Resolved**

1. **Split menu** → shipped as a Sophisticated Backpacks **upgrade** with a full left-side crafting terminal;
   Sophisticated Core is the API to read during the spike; swap-button fallback guaranteed (§9.1).
2. **Cluster size** → no 3×3×3 limit. Touching containers are one cluster, unlimited; trims bridge
   gaps; a Tuner right-click excludes a container (§3.1).
3. **Workstation crafting** → allowed, but only through Tool Links plus the Workstation Upgrade;
   the player picks the recipe when several exist, and confirms before the job runs (§4.6, §4.10).
4. **Colour segregation** → yes, coloured trims form separate sub-networks (opt-in toggle).
5. **Offline clusters** → listed with last-known contents, greyed, extraction refused (§3.3).
6. **Hard mode** → config settings (file + in-game config screen), never an item, and **split into
   separate toggles** rather than one master switch: `strict.noTopUpPass`,
   `strict.noContainerDefaults`, `strict.noAutoClustering`. Each is documented with what it changes
   and what it costs you, so a pack author can harden exactly one axis.
7. **Range** → unlimited and cross-dimension are in, gated by an active full beacon and an Echo
   Anchor (§4.11).

8. **Trim shape** → a **full block, one per block position**, facadeable. No thin parts, no multipart,
   no several trims sharing a block (§3.2).
9. **Hard mode granularity** → three separate toggles, per item 6 above.
10. **Tool Link scope** → **open-ended by rule**: any block that provides a menu can be linked and
    opened remotely, modded blocks included; blocks with no UI (campfire) cannot (§4.10).
11. **Reserve vs crafting job** → allowed, with an explicit confirmation on the Craft button; automated
    stock jobs never get it (§5.3).
12. **Armory Rack capacity** → **54 slots**, a double chest in one block (§4.13).
13. **XP** → native grindstone operation, with a **Collect XP** button on remote stations. Confirmed
    manual salvage may invoke a linked grindstone first; salvage itself adds no XP (§4.10, §4.14).
14. **Trims and tier materials on salvage** → decoration trim material always returned in full; tier
    material (netherite or modded equivalent) always returned in full; only ordinary materials scale
    with durability × efficiency (§4.14, §4.15).
15. **Base-tier teardown** → leather backpack tears down to leather + string and is consumed; no
    useless base backpacks left over (§4.15).

16. **Smithing templates** → `salvage.returnTemplates = false` by default, config-exposed (§4.14).
17. **Banked XP cap** → 1,395 points, i.e. levels 0→30, configurable; full bank refuses new XP jobs
    instead of voiding XP (§4.10).
18. **Shulkers and bundles in racks** → excluded. Racks are gear-only: max-stack-1 **and** no container
    contents, plus a deny tag (§4.13).

**Decided by the August 2026 audit.** All five came from the same finding: a feature can be written, stored,
synced and honoured and still be unreachable, and the spec had no way to notice.

19. **Where the rest of §5.4 is edited** → the Hub's **Cluster** tab, not the Priority ladder. The ladder is a
    list you drag; sticky, the capacity guard, void overflow and the extract strategy are facts about one
    cluster, which is what that tab already was (§5.4, §6).
20. **Void overflow's double confirmation** → a chip that arms and asks for a second click, disarming itself
    after two seconds. **Not a modal**: the Hub screen has no dialog layer and building one for a single boolean
    would be machinery whose only job is to be in the way. Turning it *off* stays one click (§5.4).
21. **Cluster-order sort** → **dropped from §7.** It needs per-row cluster data the terminal deliberately does
    not sync, and §10's budget at 50k items and eight open terminals is the reason it does not. A sort order is
    not worth spending that; the Flow tab answers the same question properly and on demand (§7, §10).
22. **The Tool Link's recipe** → one recipe, no station material. A material-per-station recipe can only exist
    for an enumerated station list, which is the design §4.10 exists to reject (§4.10, §12).
23. **How "upgrades are never destroyed" is enforced** → `blocked_by` on the uncraft chain, a list of
    data-component ids that must be absent. The only shape available: installed upgrades live in a component
    belonging to the storage mod, and this mod may not name that type in code it runs without that mod
    installed (§4.15).
24. **Where "which cluster does this live in" is answered** → the Hub's **Flow** tab, and nowhere else. §5.6
    and §7 both used to promise a per-cluster breakdown in a terminal tooltip, which was never possible: the
    terminal is sent a network-wide aggregate on §10's budget, so the numbers a breakdown would need are not
    on the client at all. Both lines now say what the terminal really shows — total held, and how much of it
    is offline — and point at Flow. Same root cause as decision 21.
25. **Cancelling a crafting job** → one click on the planner's Cancel, no confirmation, cancelling only your
    own jobs on that network. A confirmation exists to stand in the way of losing something and a job holds
    no items; the press is nearly always undoing a mistyped amount, so making it hard would be the
    confirmation working backwards — the reasoning of decision 20 read the other way round (§4.6).
26. **Where the deposit trail is bounded** → per gesture, not per insert. Quick deposit inserts once per
    inventory slot, so a per-insert cap would draw a hundred trails for one keypress (§7).

**Still open**

Nothing blocking. The design is settled enough to start Phase 1; the remaining unknowns are
implementation spikes rather than design choices:

- ~~**Sophisticated Core API spike** (§9.1)~~ — **answered**: `UpgradeGuiManager.registerTab` takes a
  third-party upgrade's GUI region, keyed by our own item id. No shim, no per-version patch. See
  `docs/API-NOTES-26.2.md` §21.
- **Facade rendering spike** (§8) — quad sampling from an arbitrary donor block, verified against
  connected-texture and biome-tinted donors on 26.2's render pipeline.
- **Graph update benchmark** (§10) — confirm the incremental add / bounded-re-walk removal hits the
  50 µs target on a 512-cluster network before any of the UI work depends on it.

---

## 14. Roadmap

**Phase 1 — Core (playable alpha).** Hub, trims, clusters + Storage Link, exclusion Tuner, Storage
Terminal, insert/extract routing, container-type defaults, item reserves, Hub screen tabs 1–2 and 4,
wood variants, JEI/EMI transfer, tooltips. Performance harness from day one.

**Phase 2 — UX polish.** Flow tab, Groups tab, Diagnostics tab, resizable persisted terminal layout,
search syntax, non-stackable grouping + durability sort/search, **Armory Rack**, keep list + quick
deposit, Storage Monitor, trim-click camouflage, Tuner reveal overlay, dyes, colour segregation,
Storage Manual.

**Phase 3 — Automation and crafting.** Import/Export/Stock nodes, Crafting Terminal, Artisan Bench,
crafting planner with sub-recipe choice, all upgrades, Config Card, **Salvage Bench** with its
three-pane salvage screen and the **Uncraft-by-tier** datapack recipes (automation mode last, and
only after the safety rules are tested).

**Phase 4 — Reach and integration.** Resonator, Beacon Uplink, Echo Anchor, Tool Links + Workstation
Upgrade, Backpack Dock, Sophisticated spike then Backpack Terminal Upgrade, Jade/Curios.

**Phase 5 — Long tail.** Display Rack variant, fluid clusters (tanks only, still no energy),
datapack priority presets, per-player terminal profiles, blueprint helpers.

**Carried forward from the August 2026 audit**, in the order it recommended. These are the "still to do" bullets
above, gathered so they are findable in one place:

1. The Armory Rack's model showing the last few items placed (§4.13) — the block is a static model today.
2. Sophisticated's controller-claim warning and display/lock reading (§9.2). The priority tags are done.
3. Jade/WTHIT, which §4.2 promises for the Storage Link's hover count. Curios wireless slots shipped in Portion 10 (§9.3).
4. Manual chapters for wireless, Tool Links and the Sophisticated integration, and book entries linking to the
   recipe they describe (§11).
5. Harnesses for the three §10 targets that have none: 0.5 ms/tick at 512 clusters and 50k items with eight
   terminals open, terminal open-to-interactive under 100 ms, and zero allocation churn in the scan loop. The
   50 µs graph-update target is the one that has a benchmark.

**Carried forward from the second August 2026 audit** (`docs/AUDIT-2026-08-ROUND2-BUGS.md`):

6. **The Workstation Upgrade still does nothing.** It has a recipe, a model and an advancement, and
   `UpgradeSet#workstationSteps` has no callers — the config switch §4.6 names, `allowWorkstationSteps`, is
   never read. Its blocker was Tool Links, which shipped in Phase 4, so this is now ordinary work rather than
   a gate: `VanillaRecipeIndex` indexes only `CraftingRecipe`, so smelting, blasting, smithing and
   stonecutting are not in the planner's tree, and `CraftingJobs` has no notion of a step that runs somewhere
   other than the bench (§4.6, §4.10).
7. **Narration and full keyboard navigation** (§7). Rebindable keys are done; these two are not, and the grid
   not being made of slots means neither can be inherited from vanilla.
