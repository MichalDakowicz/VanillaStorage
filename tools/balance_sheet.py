# Generates docs/BALANCE-SHEET.md from the generated recipe JSON plus a hand-kept
# metadata map (model template, overlay, faces, blurb). Run from the repo root.
import json
import os
from collections import OrderedDict

RECIPES = "src/generated/server/data/vstorage/recipe"
W = 15  # inner width of one crafting cell

NAMES = {
    "minecraft:chest": "Chest",
    "#minecraft:planks": "Planks",
    "minecraft:iron_nugget": "Iron Nugget",
    "minecraft:iron_block": "Iron Block",
    "minecraft:iron_ingot": "Iron",
    "minecraft:copper_ingot": "Copper",
    "minecraft:copper_block": "Copper Block",
    "minecraft:redstone": "Redstone",
    "minecraft:redstone_block": "Redstone Blk",
    "minecraft:amethyst_shard": "Amethyst",
    "minecraft:amethyst_block": "Amethyst Blk",
    "minecraft:diamond_block": "Diamond Block",
    "minecraft:echo_shard": "Echo Shard",
    "minecraft:ender_pearl": "Ender Pearl",
    "minecraft:leather": "Leather",
    "minecraft:paper": "Paper",
    "minecraft:book": "Book",
    "minecraft:lapis_lazuli": "Lapis",
    "minecraft:stick": "Stick",
    "#minecraft:wool": "Wool",
    "minecraft:glass_pane": "Glass Pane",
    "minecraft:grindstone": "Grindstone",
    "minecraft:hopper": "Hopper",
    "minecraft:dropper": "Dropper",
    "minecraft:comparator": "Comparator",
    "minecraft:crafting_table": "Crafting Tbl",
    "#vstorage:upgrade_base": "Upgrade Base",
    "vstorage:storage_chip": "Storage Chip",
    "vstorage:storage_trim": "Storage Trim",
    "vstorage:storage_link": "Storage Link",
    "vstorage:storage_terminal": "Storage Term.",
    "vstorage:crafting_terminal": "Craft. Term.",
    "vstorage:tool_link": "Tool Link",
    "vstorage:resonator": "Resonator",
    "vstorage:import_node": "Import Node",
    "vstorage:export_node": "Export Node",
    "vstorage:stock_node": "Stock Node",
    "vstorage:cable": "Cable",
    "vstorage:link_cable": "Link Cable",
    "vstorage:tool_cable": "Tool Cable",
    "vstorage:import_cable": "Import Cable",
    "vstorage:export_cable": "Export Cable",
    "vstorage:stock_cable": "Stock Cable",
    "vstorage:wireless_terminal": "Wireless Trm",
}


def load(name):
    with open(os.path.join(RECIPES, name + ".json"), encoding="utf-8") as fh:
        return json.load(fh)


def cell(text):
    text = text or ""
    pad = W - len(text)
    left = pad // 2
    return " " * left + text + " " * (pad - left)


def grid(rows):
    """rows: 3 lists of 3 display strings (empty string = blank slot)."""
    bar = lambda l, m, r: l + (("─" * W + m) * 2) + "─" * W + r
    out = [bar("┌", "┬", "┐")]
    for i, row in enumerate(rows):
        out.append("│" + "│".join(cell(c) for c in row) + "│")
        if i < 2:
            out.append(bar("├", "┼", "┤"))
    out.append(bar("└", "┴", "┘"))
    return out


def ing_id(v):
    return v if isinstance(v, str) else v.get("item", str(v))


def parse(recipe):
    """-> (rows, counts OrderedDict id->n, shaped?, yield)."""
    counts = OrderedDict()
    if recipe["type"] == "minecraft:crafting_shaped":
        key = {k: ing_id(v) for k, v in recipe["key"].items()}
        pattern = [r.ljust(3) for r in recipe["pattern"]]
        while len(pattern) < 3:
            pattern.append("   ")
        rows = []
        for line in pattern:
            row = []
            for ch in line[:3]:
                if ch == " ":
                    row.append("")
                else:
                    ident = key[ch]
                    counts[ident] = counts.get(ident, 0) + 1
                    row.append(NAMES[ident])
            rows.append(row)
        shaped = True
    else:
        flat = [ing_id(i) for i in recipe["ingredients"]]
        for ident in flat:
            counts[ident] = counts.get(ident, 0) + 1
        cells = [NAMES[i] for i in flat] + [""] * (9 - len(flat))
        rows = [cells[0:3], cells[3:6], cells[6:9]]
        shaped = False
    return rows, counts, shaped, recipe["result"].get("count", 1)


def recipe_block(file, headline=None):
    r = load(file)
    rows, counts, shaped, count = parse(r)
    out = []
    kind = "**Shaped**" if shaped else "**Shapeless**"
    yields = f" · yields **{count}**" if count != 1 else ""
    out.append(f"{headline or kind}{yields} · `recipe/{file}.json`")
    out.append("")
    out.append("```text")
    out.extend(grid(rows))
    out.append("```")
    out.append("")
    if not shaped:
        out.append("_Shapeless — the layout above is only a way of drawing it; any arrangement crafts._")
        out.append("")
    out.append("| Legend | Item | × |")
    out.append("| --- | --- | --- |")
    for ident, n in counts.items():
        out.append(f"| {NAMES[ident]} | `{ident}` | {n} |")
    out.append("")
    cond = r.get("neoforge:conditions")
    if cond:
        names = ", ".join("`" + c["type"] + ("` (`" + c["modid"] + "`)" if "modid" in c else "`") for c in cond)
        out.append(f"**Condition:** {names} — the recipe does not load without it.")
        out.append("")
    return out


def facts(pairs):
    out = ["| | |", "| --- | --- |"]
    for k, v in pairs:
        out.append(f"| **{k}** | {v} |")
    out.append("")
    return out


BASE = "`block/base.png` (tinted)"

# id, title, blurb, [(fact, value)], [recipe files], [extra note paragraphs]
BLOCKS = [
    ("core", "2.1 Network core — the three you cannot skip", [
        ("storage_trim", "Storage Trim", "§3.2 — the wiring. Placed by the hundred, so it is the cheapest thing in the mod and a plain full cube to compute.",
         [("Chips", "0"), ("Model", "`vs_cube` — full cube"), ("Overlay", "_none_"),
          ("Textures", BASE), ("Slim form", "**Cable** (§2.6)")],
         ["storage_trim"],
         ["Eight per craft is what makes a wall of it affordable. It is also the block a facade reads best on, "
          "because it has no overlay of its own to compete with the donor."]),
        ("storage_link", "Storage Link", "§4.2 — one per cluster; adopts the whole touching mass of chests and barrels it is placed against.",
         [("Chips", "1"), ("Model", "`vs_cube_faced_all` — full cube"), ("Overlay", "`overlay/link.png`, **all six faces**"),
          ("Textures", BASE + " + `overlay/link.png`"), ("Slim form", "**Link Cable** (§2.6)")],
         ["storage_link"],
         ["`overlay/link.png` is the thinnest overlay in the set at 14% coverage — nearly all base coat, which is "
          "right for a block that is mostly wiring."]),
        ("network_hub", "Network Hub", "§4.1 — the anchor, and the only configuration surface. Exactly one per network.",
         [("Chips", "**2**"), ("Model", "`vs_cube_faced_all` — full cube"), ("Overlay", "`overlay/hub.png`, **all six faces**"),
          ("Textures", BASE + " + `overlay/hub.png`"), ("Slim form", "none — you stand at it")],
         ["network_hub"],
         ["The second-dearest block by chips and the real gate on the whole mod: nothing else works until one exists."]),
    ]),
    ("terminals", "2.2 Terminals and benches — the four that share a base coat", [
        ("storage_terminal", "Storage Terminal", "§4.4 — the block you actually use the network from.",
         [("Chips", "1"), ("Model", "`vs_cube_faced` — full cube, oriented"), ("Overlay", "`overlay/terminal.png`, **front only**"),
          ("Textures", BASE + " + `overlay/terminal.png`"), ("Slim form", "none — you stand at it")],
         ["storage_terminal"], []),
        ("crafting_terminal", "Crafting Terminal", "§4.5 — the terminal with a 3×3 under it.",
         [("Chips", "1 (inherited)"), ("Model", "`vs_cube_faced` — full cube, oriented"), ("Overlay", "`overlay/crafting.png`, **front only**"),
          ("Textures", BASE + " + `overlay/crafting.png`"), ("Slim form", "none")],
         ["crafting_terminal"],
         ["Since §8.2 dropped the fifteen wood variants this is exactly what §12 always claimed — a terminal and a "
          "crafting table, having lost the extra plank it only needed to tell cherry from oak."]),
        ("artisan_bench", "Artisan Bench", "§4.6 — the block that lets a network craft, and the four slots that decide how cleverly.",
         [("Chips", "**3** (1 inherited + 2)"), ("Model", "`vs_cube_faced` — full cube, oriented"), ("Overlay", "`overlay/bench.png`, **front only**"),
          ("Textures", BASE + " + `overlay/bench.png`"), ("Slim form", "none")],
         ["artisan_bench"],
         ["**The most expensive block in the mod by chips.** Its four upgrade slots take the five items in §3.3."]),
        ("salvage_bench", "Salvage Bench", "§4.14 — get something back from worn-out gear, deliberately lossy.",
         [("Chips", "1"), ("Model", "`vs_cube_faced` — full cube, oriented"), ("Overlay", "`overlay/salvage.png`, **front only**"),
          ("Textures", BASE + " + `overlay/salvage.png`"), ("Slim form", "none")],
         ["salvage_bench"],
         ["The one block a server can switch off entirely. When `salvageBench.enabled` is false the recipe stops "
          "loading, so nobody crafts a block that does nothing."]),
    ]),
    ("wireless", "2.3 Wireless tier — the amethyst family", [
        ("resonator", "Resonator", "§4.11 — local wireless range, 32 blocks of it.",
         [("Chips", "1"), ("Model", "`vs_cube_faced_all` — full cube"), ("Overlay", "`overlay/resonator.png`, **all six faces**"),
          ("Textures", BASE + " + `overlay/resonator.png`"), ("Slim form", "none")],
         ["resonator"],
         ["No front face on purpose: its range is a sphere, so a front would be pointing at one of six equally "
          "wrong answers."]),
        ("beacon_uplink", "Beacon Uplink", "§4.11 — whole-dimension range, for as long as its beacon stands.",
         [("Chips", "1 (inherited)"), ("Model", "`vs_cube_faced_all` — full cube"), ("Overlay", "`overlay/uplink.png`, **all six faces**"),
          ("Textures", BASE + " + `overlay/uplink.png`"), ("Slim form", "none")],
         ["beacon_uplink"],
         ["**The recipe is the cheap half.** It also needs a working beacon beside it — 164 mineral blocks — which "
          "no recipe expresses and which is the actual tier gate."]),
        ("echo_anchor", "Echo Anchor", "§4.11 — across dimensions, which is why it is made of the deep dark.",
         [("Chips", "1"), ("Model", "`vs_cube_faced_all` — full cube"), ("Overlay", "`overlay/anchor.png`, **all six faces**"),
          ("Textures", BASE + " + `overlay/anchor.png`"), ("Slim form", "none")],
         ["echo_anchor"],
         ["Echo shards are Ancient City loot only, so this is gated by exploration rather than by materials — "
          "the one place in the mod where that is true."]),
    ]),
    ("fixtures", "2.4 Fixtures", [
        ("tool_link", "Tool Link", "§4.10 — one adjacent workstation, opened from any terminal on the network.",
         [("Chips", "1"), ("Model", "`vs_cube_faced_all` — full cube"), ("Overlay", "`overlay/tool_link.png`, **all six faces**"),
          ("Textures", BASE + " + `overlay/tool_link.png`"), ("Slim form", "**Tool Cable** (§2.6)")],
         ["tool_link"],
         ["One recipe, not one per station — §4.10 exists to reject an enumerated station list. No front face: "
          "which neighbour it adopted is decided by which neighbour has a screen."]),
        ("storage_monitor", "Storage Monitor", "§4.8 — one item's count, on a wall. Thin, so a row of them reads as a label board.",
         [("Chips", "1"), ("Model", "`vs_monitor` — plate, `z=14`→`16`"), ("Overlay", "`overlay/monitor.png`, **the two large faces**"),
          ("Textures", BASE + " + `overlay/monitor.png`"), ("Slim form", "none — already thin")],
         ["storage_monitor"],
         ["**Its edge faces sample only a 2-pixel strip of `base.png`**, so on this block alone the base coat's "
          "outer two rows and columns are the whole frame. The count and the assigned item are drawn over the "
          "overlay every frame by `StorageMonitorRenderer` — keep the centre of `overlay/monitor.png` quiet."]),
        ("armory_rack", "Armory Rack", "§4.13 — dense storage for the non-stackables.",
         [("Chips", "**0**"), ("Model", "`vs_cube_faced` — full cube, oriented"), ("Overlay", "`overlay/rack.png`, **front only**"),
          ("Textures", BASE + " + `overlay/rack.png`"), ("Slim form", "none")],
         ["armory_rack"],
         ["**The only block in the mod whose recipe contains no chip**, and so the only one not gated on the "
          "network at all. §12 says it should have one; see §5."]),
        ("backpack_dock", "Backpack Dock", "§4.9 — one container item, on the network, and visibly in it.",
         [("Chips", "1"), ("Model", "`vs_dock` — bracket: back plate, two arms, shelf"), ("Overlay", "`overlay/dock.png`, **the plate's inner face**"),
          ("Textures", BASE + " + `overlay/dock.png`"), ("Slim form", "none")],
         ["backpack_dock"],
         ["The pack itself is rendered by `BackpackDockRenderer` at two-thirds size, three pixels into the "
          "bracket — no texture involved. `overlay/dock.png` is what you see *behind* it through the gap, so it "
          "must read with a backpack sitting in front of it."]),
    ]),
    ("nodes", "2.5 Automation nodes — the only blocks that move items on their own", [
        ("import_node", "Import Node", "§4.7 — pulls from the container it faces into the network.",
         [("Chips", "1"), ("Model", "`vs_cube_faced` — full cube, `ROTATION_FACING`"), ("Overlay", "`overlay/import.png`, front — **any of six**"),
          ("Textures", BASE + " + `overlay/import.png`"), ("Slim form", "**Import Cable** (§2.6)")],
         ["import_node"], []),
        ("export_node", "Export Node", "§4.7 — pushes from the network into the container it faces.",
         [("Chips", "1"), ("Model", "`vs_cube_faced` — full cube, `ROTATION_FACING`"), ("Overlay", "`overlay/export.png`, front — **any of six**"),
          ("Textures", BASE + " + `overlay/export.png`"), ("Slim form", "**Export Cable** (§2.6)")],
         ["export_node"], []),
        ("stock_node", "Stock Node", "§4.7 — keeps a target count of each of several things in the container it faces.",
         [("Chips", "1"), ("Model", "`vs_cube_faced` — full cube, `ROTATION_FACING`"), ("Overlay", "`overlay/stock.png`, front — **any of six**"),
          ("Textures", BASE + " + `overlay/stock.png`"), ("Slim form", "**Stock Cable** (§2.6)")],
         ["stock_node"],
         ["Because these three use `ROTATION_FACING` their overlay is seen from directly above and below as well "
          "as from the side — the four-way blocks' fronts never are. Draw all three with no up direction."]),
    ]),
]

CABLES = [
    ("cable", "Cable", "Storage Trim", "`vs_cable`", None, BASE, ["cable_from_block", "storage_trim_from_cable"]),
    ("link_cable", "Link Cable", "Storage Link", "`vs_cable_faced_all`", "`overlay/link.png`, all six of the core",
     BASE + " + `overlay/link.png`", ["link_cable_from_block", "storage_link_from_cable"]),
    ("tool_cable", "Tool Cable", "Tool Link", "`vs_cable_faced_all`", "`overlay/tool_link.png`, all six of the core",
     BASE + " + `overlay/tool_link.png`", ["tool_cable_from_block", "tool_link_from_cable"]),
    ("import_cable", "Import Cable", "Import Node", "`vs_cable_faced`", "`overlay/import.png`, the core's front",
     BASE + " + `overlay/import.png`", ["import_cable_from_block", "import_node_from_cable"]),
    ("export_cable", "Export Cable", "Export Node", "`vs_cable_faced`", "`overlay/export.png`, the core's front",
     BASE + " + `overlay/export.png`", ["export_cable_from_block", "export_node_from_cable"]),
    ("stock_cable", "Stock Cable", "Stock Node", "`vs_cable_faced`", "`overlay/stock.png`, the core's front",
     BASE + " + `overlay/stock.png`", ["stock_cable_from_block", "stock_node_from_cable"]),
]

ITEMS = [
    ("tools", "3.1 Tools", [
        ("tuner", "Tuner", "Reveals what a facaded block really is, and pairs blocks that need pairing.",
         [("Stack", "1"), ("Texture", "`item/tuner.png`"), ("Art", "drawn")], ["tuner"], []),
        ("paint_brush", "Paint Brush", "§8.3 — dye, facade and per-face overlay hiding. The cheapest tool in the mod, because appearance costs nothing else.",
         [("Stack", "1"), ("Texture", "`item/paint_brush.png`"), ("Art", "⚠ **placeholder** — a generated brush shape")],
         ["paint_brush"],
         ["A scroll wheel on it opens the face screen (§8.3), which is worth knowing before repricing it: it is "
          "not a decoration tool, it is the whole cosmetic system's only entry point."]),
        ("storage_manual", "Storage Manual", "The in-game manual, with an index and refusal reasons in red.",
         [("Stack", "1"), ("Texture", "`item/storage_manual.png`"), ("Art", "drawn")], ["storage_manual"], []),
        ("config_card", "Config Card", "Copies one block's settings to another.",
         [("Stack", "16"), ("Texture", "`item/config_card.png`"), ("Art", "drawn")], ["config_card"],
         ["Four per craft and stacks to sixteen — the only item in the mod priced as a consumable."]),
    ]),
    ("wireless_items", "3.2 Wireless terminals", [
        ("wireless_terminal", "Wireless Terminal", "§4.12 — the terminal, in your hand, inside a Resonator's radius or an Uplink's dimension.",
         [("Stack", "1"), ("Texture", "`item/wireless_terminal.png`"), ("Art", "drawn")], ["wireless_terminal"], []),
        ("wireless_crafting_terminal", "Wireless Crafting Terminal", "§4.12 — an upgrade of the plain one, deliberately not a parallel branch.",
         [("Stack", "1"), ("Texture", "`item/wireless_crafting_terminal.png`"), ("Art", "⚠ **placeholder** — byte-for-byte copy of `wireless_terminal.png`")],
         ["wireless_crafting_terminal"],
         ["**The two sit in the same hotbar and are currently the same sprite.** This is the single worst art "
          "problem in the mod: it is not an approximation, it is the wrong picture."]),
    ]),
    ("upgrades", "3.3 Crafting upgrades — the Artisan Bench's four slots", [
        ("sub_recipe_upgrade", "Sub-recipe Upgrade", "Lets the planner craft an ingredient it is missing rather than giving up.",
         [("Max in bench", "1"), ("Texture", "`item/sub_recipe_upgrade.png`"), ("Art", "drawn")], ["sub_recipe_upgrade"], []),
        ("substitution_upgrade", "Substitution Upgrade", "Lets the planner take any member of a tag where the recipe named one item.",
         [("Max in bench", "1"), ("Texture", "`item/substitution_upgrade.png`"), ("Art", "drawn")], ["substitution_upgrade"], []),
        ("speed_upgrade", "Speed Upgrade", "More crafts per tick.",
         [("Max in bench", "**3**"), ("Texture", "`item/speed_upgrade.png`"), ("Art", "drawn")], ["speed_upgrade"],
         ["The only stackable upgrade, so its price is paid up to three times — and at a redstone block each it is "
          "already the second-dearest."]),
        ("bulk_upgrade", "Bulk Upgrade", "Bigger batches per craft.",
         [("Max in bench", "1"), ("Texture", "`item/bulk_upgrade.png`"), ("Art", "drawn")], ["bulk_upgrade"], []),
        ("workstation_upgrade", "Workstation Upgrade", "Lets the bench drive an adjacent workstation.",
         [("Max in bench", "1"), ("Texture", "`item/workstation_upgrade.png`"), ("Art", "drawn")], ["workstation_upgrade"],
         ["Five upgrades, five identical shapes: chip + one vanilla item. The second ingredient runs from a book "
          "to an iron block — roughly 9× — for four slots that gate broadly equal value. See §6."]),
    ]),
    ("compat", "3.4 Compat", [
        ("backpack_terminal_upgrade", "Backpack Terminal Upgrade", "Puts the terminal inside a Sophisticated backpack.",
         [("Stack", "—"), ("Texture", "`item/backpack_terminal_upgrade.png`"), ("Art", "drawn")],
         ["backpack_terminal_upgrade"],
         ["`#vstorage:upgrade_base` is `sophisticatedbackpacks:upgrade_base` + `sophisticatedstorage:upgrade_base`, "
          "both optional — so with neither mod present the tag is empty and the recipe cannot be crafted even if "
          "the mod-loaded condition somehow passed."]),
    ]),
]


def entry(title, blurb, fact_pairs, recipe_files, notes, level="###"):
    out = [f"{level} {title}", "", f"> {blurb}", ""]
    out.extend(facts(fact_pairs))
    for f in recipe_files:
        out.extend(recipe_block(f))
    for n in notes:
        out.append(n)
        out.append("")
    out.append("---")
    out.append("")
    return out


doc = []
doc.append("# Every block and item: recipe grid, legend, textures")
doc.append("")
doc.append("One page for the two jobs it exists for: **rebalancing the recipes** and **drawing the art**. Every")
doc.append("entry below carries its own 3×3 grid and its own legend, so nothing has to be looked up elsewhere.")
doc.append("Generated from `src/generated/server/data/vstorage/recipe/`, `registry/VSBlocks.java`,")
doc.append("`registry/VSItems.java`, `data/VSModels.java` and `docs/TEXTURES.md` — if it disagrees with those, it is")
doc.append("out of date.")
doc.append("")
doc.append("| | |")
doc.append("| --- | --- |")
doc.append("| **Registered** | 23 blocks, 13 items — 36 things |")
doc.append("| **Recipes** | 51 files: 42 crafting, 9 `vstorage:uncraft` |")
doc.append("| **Textures** | 30 files: 1 base coat, 16 role overlays, 13 item sprites |")
doc.append("| **Block-item icons** | none needed — every block item uses its own block model |")
doc.append("")
doc.append("Grids read left to right, top to bottom. A blank cell is an empty slot. **Shapeless recipes are drawn")
doc.append("in a grid too**, filled from the top left, and labelled as shapeless — the positions mean nothing there.")
doc.append("")
doc.append("### Find a thing")
doc.append("")
doc.append("| | |")
doc.append("| --- | --- |")
doc.append("| **Core** | [Storage Chip](#storage-chip) · [Storage Trim](#storage-trim) · [Storage Link](#storage-link) · [Network Hub](#network-hub) |")
doc.append("| **Terminals, benches** | [Storage Terminal](#storage-terminal) · [Crafting Terminal](#crafting-terminal) · [Artisan Bench](#artisan-bench) · [Salvage Bench](#salvage-bench) |")
doc.append("| **Wireless** | [Resonator](#resonator) · [Beacon Uplink](#beacon-uplink) · [Echo Anchor](#echo-anchor) |")
doc.append("| **Fixtures** | [Tool Link](#tool-link) · [Storage Monitor](#storage-monitor) · [Armory Rack](#armory-rack) · [Backpack Dock](#backpack-dock) |")
doc.append("| **Nodes** | [Import Node](#import-node) · [Export Node](#export-node) · [Stock Node](#stock-node) |")
doc.append("| **Cables** | [Cable](#cable) · [Link Cable](#link-cable) · [Tool Cable](#tool-cable) · [Import Cable](#import-cable) · [Export Cable](#export-cable) · [Stock Cable](#stock-cable) |")
doc.append("| **Tools** | [Tuner](#tuner) · [Paint Brush](#paint-brush) · [Storage Manual](#storage-manual) · [Config Card](#config-card) |")
doc.append("| **Wireless items** | [Wireless Terminal](#wireless-terminal) · [Wireless Crafting Terminal](#wireless-crafting-terminal) |")
doc.append("| **Upgrades** | [Sub-recipe](#sub-recipe-upgrade) · [Substitution](#substitution-upgrade) · [Speed](#speed-upgrade) · [Bulk](#bulk-upgrade) · [Workstation](#workstation-upgrade) |")
doc.append("| **Compat** | [Backpack Terminal Upgrade](#backpack-terminal-upgrade) |")
doc.append("| **Analysis** | [§5 spec drift](#5-where-the-recipes-and-the-spec-disagree) · [§6 cost sorted](#6-cost-sorted-cheapest-first) · [§7 texture worklist](#7-texture-worklist) |")
doc.append("")
doc.append("---")
doc.append("")
doc.append("## 1. The one shared component")
doc.append("")
doc.extend(entry(
    "Storage Chip",
    "The single gate the whole mod is priced in. **21 of the 42 crafting recipes take at least one**, so this "
    "recipe is the master dial: change it and the entire curve moves with it.",
    [("Stack", "64"), ("Texture", "`item/storage_chip.png`"), ("Art", "drawn"),
     ("Used by", "21 recipes — every block except Storage Trim, Armory Rack and the six cables")],
    ["storage_chip"],
    ["Three different vanilla lines in one item: amethyst (a geode), copper (surface ore), redstone (depth). "
     "That is deliberate — it means no single branch of early progression gets you a network on its own."],
))

doc.append("## 2. Blocks")
doc.append("")
for _key, heading, entries in BLOCKS:
    doc.append(f"### {heading}")
    doc.append("")
    for _eid, title, blurb, fact_pairs, files, notes in entries:
        doc.extend(entry(title, blurb, fact_pairs, files, notes, level="####"))

doc.append("### 2.6 Cables (§4.16) — six blocks, no art of their own")
doc.append("")
doc.append("Every cable is the slim form of a block that already exists, and **converts one for one in both")
doc.append("directions**. Twelve recipes, not one of them a cost: §4.16's whole argument is that a Link Cable *is* a")
doc.append("Storage Link, so it wears the link's marking on a six-pixel core rather than earning art of its own.")
doc.append("")
doc.append("**Every functional linking or IO block has a cable form, and nothing else does** — not the hub, not")
doc.append("either terminal, not the benches, the rack, the monitor or the wireless blocks. Those are things you")
doc.append("stand at or look at; a cable is something a run passes through.")
doc.append("")
for cid, title, source, model, overlay, textures, files in CABLES:
    doc.append(f"#### {title}")
    doc.append("")
    doc.append(f"> The slim form of the **{source}**. Same strength, same sound, same tool — only the shape differs.")
    doc.append("")
    doc.extend(facts([
        ("Chips", "0 — the cost was paid on the " + source),
        ("Model", model + " — six-pixel core, an arm per connected face"),
        ("Overlay", overlay or "_none_"),
        ("Textures", textures),
    ]))
    doc.extend(recipe_block(files[0], headline="**Shapeless** · to the cable"))
    doc.extend(recipe_block(files[1], headline="**Shapeless** · and back again"))
    doc.append("---")
    doc.append("")

doc.append("## 3. Items")
doc.append("")
for _key, heading, entries in ITEMS:
    doc.append(f"### {heading}")
    doc.append("")
    for _eid, title, blurb, fact_pairs, files, notes in entries:
        doc.extend(entry(title, blurb, fact_pairs, files, notes, level="####"))

with open("docs/BALANCE-SHEET.md", "w", encoding="utf-8", newline="\n") as fh:
    fh.write("\n".join(doc))
    fh.write("\n")
    with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "balance_sheet_tail.md"), encoding="utf-8") as tail:
        fh.write(tail.read())

print("written", len(doc), "lines + tail")
