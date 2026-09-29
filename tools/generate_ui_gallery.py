"""Generate vanilla-colour previews for Vanilla Storage's remaining screens.

Run with the bundled Pillow-enabled Python from the project root. These are design
previews, not screen textures: live screens use VSPanel and real synced menu data.
Geometry and labels follow the current screen/menu classes. Sample items and network
values are illustrative. Outputs live in docs/ui-previews/ plus one contact sheet.
"""

from __future__ import annotations

from pathlib import Path

from PIL import Image, ImageDraw

from generate_terminal_ui import (
    BACKGROUND, BORDER, HIGHLIGHT, INSET, LABEL, SELECT, SHADOW,
    VanillaArt, inset, panel, place_item, rectangle, side_tab, slot,
)


ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "docs/ui-previews"
SCALE = 2
TEXT_DIM = (110, 110, 110, 255)
GOOD = (85, 145, 67, 255)
WARN = (163, 101, 26, 255)
STRIPE = (178, 178, 178, 255)
BACKDROP = (27, 34, 31, 255)


def canvas(width: int, height: int) -> Image.Image:
    return Image.new("RGBA", (width, height), BACKDROP)


def write(art: VanillaArt, image: Image.Image, x: int, y: int, value: str,
          colour: tuple[int, ...] = LABEL) -> None:
    art.write(image, x, y, value, colour)


def button(art: VanillaArt, image: Image.Image, x: int, y: int, width: int, height: int,
           value: str, active: bool = False) -> None:
    draw = ImageDraw.Draw(image)
    panel(draw, x, y, width, height)
    if active:
        draw.line((x + 2, y + height - 3, x + width - 3, y + height - 3), fill=SELECT)
    write(art, image, x + 4, y + max(2, (height - 8) // 2), value)


def header(art: VanillaArt, image: Image.Image, x: int, y: int, width: int, value: str) -> None:
    draw = ImageDraw.Draw(image)
    write(art, image, x, y, value)
    rule = x + min(width - 8, len(value) * 6 + 6)
    if rule < x + width:
        draw.line((rule, y + 3, x + width - 1, y + 3), fill=(110, 110, 110, 255))


def inventory(art: VanillaArt, image: Image.Image, x: int, y: int, pad: int = 5,
              first_item: str | None = None) -> None:
    draw = ImageDraw.Draw(image)
    width = 162 + 4 + 2 * pad
    panel(draw, x, y, width, 91 + 2 * pad)
    write(art, image, x + pad, y + pad + 1, "Inventory")
    inset(draw, x + pad, y + pad + 13, width - 2 * pad, 58)
    inset(draw, x + pad, y + pad + 69, width - 2 * pad, 22)
    for row in range(3):
        for col in range(9):
            slot(draw, x + pad + 2 + col * 18, y + pad + 15 + row * 18)
    for col in range(9):
        slot(draw, x + pad + 2 + col * 18, y + pad + 73)
    if first_item:
        place_item(image, art, first_item, x + pad + 2, y + pad + 73)


def inline_inventory(art: VanillaArt, image: Image.Image, width: int, top: int) -> None:
    draw = ImageDraw.Draw(image)
    left = (width - 162) // 2
    write(art, image, left, top - 11, "Inventory")
    for row in range(3):
        for col in range(9):
            slot(draw, left + col * 18, top + row * 18)
    for col in range(9):
        slot(draw, left + col * 18, top + 58)


def rows(art: VanillaArt, image: Image.Image, x: int, y: int, width: int, height: int,
         entries: list[tuple[str, str | None]], row_height: int = 17,
         selected: int = -1) -> None:
    draw = ImageDraw.Draw(image)
    inset(draw, x, y, width, height)
    for index, (name, icon) in enumerate(entries):
        at = y + 2 + index * row_height
        if at + row_height > y + height:
            break
        if index & 1:
            rectangle(draw, x + 2, at, width - 5, row_height - 1, STRIPE)
        if index == selected:
            draw.rectangle((x + 2, at, x + width - 4, at + row_height - 2), outline=SELECT)
        if icon:
            place_item(image, art, icon, x + 4, at)
        write(art, image, x + (23 if icon else 6), at + 4, name)
    if len(entries) * row_height > height - 2:
        inset(draw, x + width - 9, y + 2, 7, height - 4)
        panel(draw, x + width - 8, y + 8, 5, 22)


HUB_TABS = [
    ("map", "Map", 30), ("flow", "Flow", 32), ("priority", "Priority", 48),
    ("reserves", "Reserves", 49), ("filter", "Cluster", 43),
    ("groups", "Groups", 41), ("diagnostics", "Health", 47),
]


def hub(art: VanillaArt, state: str) -> Image.Image:
    image = canvas(320, 306)
    draw = ImageDraw.Draw(image)
    panel(draw, 0, 0, 320, 196)
    write(art, image, 8, 7, "Network Hub")
    button(art, image, 302, 4, 13, 13, "?")
    tx = 8
    for key, title, width in HUB_TABS:
        button(art, image, tx, 18, width, 16, title, key == state)
        tx += width + 2
    inset(draw, 8, 34, 304, 136)

    if state == "map":
        # Hub-centred graph, cluster sizes and a right-side inspector mirror HubScreen's Map view.
        points = [(57, 80, 16, GOOD), (122, 57, 11, WARN), (143, 126, 18, GOOD), (75, 139, 9, SHADOW)]
        for px, py, _, _ in points:
            draw.line((111, 99, px + 5, py + 5), fill=(101, 105, 105, 255), width=2)
        rectangle(draw, 105, 92, 14, 14, SELECT)
        place_item(image, art, "compass", 104, 91)
        for px, py, size, colour in points:
            rectangle(draw, px, py, size, size, colour)
            draw.rectangle((px, py, px + size - 1, py + size - 1), outline=BORDER)
        panel(draw, 204, 50, 98, 103)
        header(art, image, 211, 58, 84, "Chest wall")
        for i, line in enumerate(("72 slots", "1,024 items", "Priority 20", "Group: Bulk")):
            write(art, image, 211, 74 + i * 13, line)
        button(art, image, 211, 135, 82, 14, "Show in world")
    elif state == "priority":
        header(art, image, 14, 39, 290, "Insert / Extract priority")
        for index, (name, fill, count) in enumerate((
                ("Drawer bank", 37, "18 / 24"), ("Oak chests", 19, "42 / 54"),
                ("Armory racks", 31, "25 / 54"), ("Barrels", 14, "16 / 27"),
                ("Overflow", 8, "4 / 54"))):
            y = 52 + index * 22
            if index & 1:
                rectangle(draw, 11, y, 298, 21, STRIPE)
            place_item(image, art, "oak_planks" if index != 2 else "iron_chestplate", 14, y + 2)
            write(art, image, 34, y + 1, f"{index + 1}. {name}")
            write(art, image, 34, y + 11, f"{count} slots | {index + 2} types", TEXT_DIM)
            inset(draw, 222, y + 3, 38, 7)
            rectangle(draw, 223, y + 4, fill, 5, GOOD)
            write(art, image, 266, y + 5, f"{(index + 1) * 10}")
        button(art, image, 10, 174, 66, 16, "Link ladders", True)
    elif state == "flow":
        header(art, image, 14, 40, 290, "Where does this go?")
        inset(draw, 15, 53, 170, 17)
        place_item(image, art, "iron_ingot", 17, 54)
        write(art, image, 38, 57, "Iron Ingot")
        button(art, image, 190, 53, 52, 17, "Insert", True)
        button(art, image, 246, 53, 57, 17, "Extract")
        for index, line in enumerate(("1. Matching clusters: 4", "2. Top-up pass: Drawer bank",
                                      "3. Priority: 20", "4. Destination: Drawer bank")):
            y = 78 + index * 19
            rectangle(draw, 17, y, 3, 12, GOOD if index == 3 else SELECT)
            write(art, image, 25, y + 2, line)
    elif state == "reserves":
        header(art, image, 14, 39, 290, "Keep this many on network")
        inset(draw, 15, 53, 191, 16)
        write(art, image, 19, 57, "Search network items...")
        button(art, image, 214, 53, 88, 16, "Add reserve")
        rows(art, image, 14, 75, 288, 88, [
            ("Diamond       held 216 | keep 64", "diamond"),
            ("Iron Ingot    held 1k  | keep 128", "iron_ingot"),
            ("Ender Pearl   held 72  | keep 16", "ender_pearl"),
        ], row_height=24)
    elif state == "filter":
        header(art, image, 14, 39, 290, "Chest wall | Insert + Extract")
        write(art, image, 16, 53, "Sticky: On   Guard: Full   Void: Off")
        inset(draw, 16, 67, 222, 16)
        write(art, image, 20, 71, "Add item, #tag or @mod...")
        button(art, image, 244, 67, 59, 16, "Pick item")
        rows(art, image, 14, 88, 288, 73, [
            ("Iron Ingot", "iron_ingot"), ("Copper Ingot", "copper_ingot"),
            ("#minecraft:logs", None),
        ], row_height=20)
    elif state == "groups":
        header(art, image, 14, 39, 290, "Groups by container type")
        button(art, image, 16, 53, 74, 15, "New group")
        button(art, image, 95, 53, 94, 15, "Assign selected")
        rows(art, image, 14, 74, 288, 86, [
            ("Drawers       18 members   priority 30", "barrel"),
            ("Bulk           6 members   priority 10", "chest"),
            ("Overflow       2 members   priority -5", "barrel"),
        ], row_height=24)
    else:
        header(art, image, 14, 39, 290, "Network health")
        for index, (name, value, fill, colour) in enumerate((
                ("Scan cost / tick", "0.12 ms", 48, GOOD),
                ("Last scan", "2 ticks ago", 68, GOOD),
                ("Rebuilds / min", "0", 5, GOOD),
                ("Slots used", "1,087 / 2,304", 112, WARN),
                ("Offline clusters", "0", 5, GOOD))):
            y = 56 + index * 21
            write(art, image, 17, y, name)
            write(art, image, 176, y, value)
            inset(draw, 244, y, 55, 7)
            rectangle(draw, 245, y + 1, min(fill, 53), 5, colour)

    # Hub inventory is a separate nine-slot card, centered under its wide card.
    inventory(art, image, 69, 199, pad=8)
    return image


def node(art: VanillaArt, role: str) -> Image.Image:
    image = canvas(220, 283)
    draw = ImageDraw.Draw(image)
    panel(draw, 0, 0, 220, 283)
    write(art, image, 8, 6, f"{role} Node")
    write(art, image, 146, 6, "8 / 1.0s", TEXT_DIM)
    button(art, image, 202, 4, 13, 13, "?")
    header(art, image, 8, 18, 98, "When it runs")
    header(art, image, 114, 18, 98, "Where it reaches")
    button(art, image, 8, 28, 98, 16, "Redstone: Ignore")
    button(art, image, 114, 28, 98, 16, "Face: Front")
    button(art, image, 8, 48, 98, 16, "Round robin: Off")
    button(art, image, 114, 48, 98, 16, "Mode: Normal")
    header(art, image, 8, 72, 204, "Keep these stocked" if role == "Stock" else "Filter")
    inset(draw, 8, 91, 180, 15)
    write(art, image, 12, 94, "Add item, #tag or @mod...")
    button(art, image, 194, 91, 17, 15, "+")
    if role == "Stock":
        names = [("Torch       - 64 +", "torch"), ("Diamond   - 16 +", "diamond"),
                 ("Iron Ingot - 128 +", "iron_ingot")]
    elif role == "Import":
        names = [("Iron Ingot", "iron_ingot"), ("Copper Ingot", "copper_ingot"),
                 ("#minecraft:ores", None)]
    else:
        names = [("Cobblestone", "cobblestone"), ("Gravel", "gravel"),
                 ("Dirt", "dirt")]
    rows(art, image, 8, 108, 204, 80, names, row_height=20)
    inline_inventory(art, image, 220, 200)
    return image


def bench(art: VanillaArt) -> Image.Image:
    image = canvas(176, 228)
    draw = ImageDraw.Draw(image)
    panel(draw, 0, 0, 176, 124)
    write(art, image, 5, 5, "Artisan Bench")
    button(art, image, 158, 5, 13, 13, "?")
    header(art, image, 5, 22, 166, "Upgrades")
    upgrades = ["sub_recipe_upgrade", "substitution_upgrade", "speed_upgrade", "bulk_upgrade", "workstation_upgrade"]
    for index, upgrade in enumerate(upgrades):
        x = 43 + index * 18
        slot(draw, x, 34)
        texture = ROOT / "src/main/resources/assets/vstorage/textures/item" / f"{upgrade}.png"
        if texture.exists():
            item = Image.open(texture).convert("RGBA").resize((16, 16), Image.Resampling.NEAREST)
            image.alpha_composite(item, (x, 34))
    inset(draw, 5, 58, 166, 48)
    for index, line in enumerate(("x4  Recipe depth: 4", "10t Craft step", "ON  Substitutes short items", "ON  Big jobs queue")):
        write(art, image, 9, 61 + index * 11, line, GOOD if index < 2 else LABEL)
    write(art, image, 6, 111, "2 jobs running", TEXT_DIM)
    inventory(art, image, 0, 127, first_item="iron_pickaxe")
    return image


def rack(art: VanillaArt) -> Image.Image:
    image = canvas(176, 249)
    draw = ImageDraw.Draw(image)
    panel(draw, 0, 0, 176, 145)
    write(art, image, 5, 5, "Armory Rack")
    write(art, image, 95, 5, "8 / 54 slots", TEXT_DIM)
    button(art, image, 158, 4, 13, 13, "?")
    inset(draw, 5, 16, 166, 112)
    gear = ["diamond_sword", "iron_pickaxe", "iron_helmet", "bow", "shield", "diamond_chestplate", "trident", "crossbow"]
    for row in range(6):
        for col in range(9):
            x, y = 7 + col * 18, 18 + row * 18
            slot(draw, x, y)
            if row * 9 + col < len(gear):
                place_item(image, art, gear[row * 9 + col], x, y)
    write(art, image, 6, 133, "Takes gear only", TEXT_DIM)
    inventory(art, image, 0, 148)
    return image


def salvage(art: VanillaArt, mode: str) -> Image.Image:
    automation = mode == "automation"
    image = canvas(362, 283)
    draw = ImageDraw.Draw(image)
    panel(draw, 0, 0, 362, 283)
    write(art, image, 8, 5, "Salvage Bench")
    button(art, image, 344, 5, 13, 13, "?")
    for index, title in enumerate(("Salvage", "Uncraft", "Auto")):
        button(art, image, 8 + index * 70, 17, 68, 15, title,
               index == {"salvage": 0, "uncraft": 1, "automation": 2}[mode])
    if automation:
        inset(draw, 8, 45, 346, 120)
        header(art, image, 14, 49, 332, "Automatic salvaging")
        button(art, image, 14, 65, 101, 16, "Automation: On", True)
        button(art, image, 120, 65, 105, 16, "Redstone: Ignore")
        write(art, image, 15, 86, "Filter: whitelist")
        inset(draw, 15, 99, 164, 15)
        write(art, image, 19, 103, "Search network items")
        rows(art, image, 15, 120, 330, 38, [("Iron Sword", "iron_sword"), ("Bow", "bow")], row_height=18)
        write(art, image, 15, 177, "Running: worn items matching filter", GOOD)
    else:
        if mode == "uncraft":
            candidates = [("Iron Pickaxe", "iron_pickaxe"), ("Rail x16", "rail"), ("Shield", "shield")]
            outcomes = [("Iron x2", "iron_ingot"), ("Stick x1", "stick")]
        else:
            candidates = [("Iron Pickaxe 24%", "iron_pickaxe"), ("Bow 38%", "bow"),
                          ("Sword 62%", "iron_sword")]
            outcomes = [("Iron x2", "iron_ingot"), ("String x1", "string")]
        queued = [("Iron Pickaxe x1", "iron_pickaxe"),
                  ("Rail x16", "rail") if mode == "uncraft" else ("Bow x1", "bow")]
        for index, (title, x, width, entries) in enumerate((
                ("Candidates (6)", 8, 124, candidates),
                ("Queue", 138, 124, queued),
                ("Outcome", 268, 86, outcomes))):
            header(art, image, x, 35, width, title)
            rows(art, image, x, 45, width, 120, entries, row_height=25)
        button(art, image, 259, 170, 43, 18, "Clear")
        button(art, image, 306, 170, 48, 18, "Uncraft" if mode == "uncraft" else "Salvage", True)
    inline_inventory(art, image, 362, 200)
    return image


def card(art: VanillaArt) -> Image.Image:
    image = canvas(220, 142)
    draw = ImageDraw.Draw(image)
    panel(draw, 0, 0, 220, 142)
    write(art, image, 12, 8, "Config Card")
    header(art, image, 16, 18, 188, "Choose a setup")
    write(art, image, 16, 32, "Right-click to select a slot", TEXT_DIM)
    for index, name in enumerate(("Import ores", "Drawer bank", "Stock tools", "Empty")):
        x, y = 16 + index % 2 * 96, 48 + index // 2 * 32
        if index == 1:
            draw.rectangle((x - 2, y - 2, x + 93, y + 27), outline=SELECT, width=2)
        button(art, image, x, y, 92, 26, f"{index + 1}. {name}")
    inset(draw, 14, 116, 192, 16)
    write(art, image, 18, 120, "2 filters | round robin | stock 64")
    return image


def faces(art: VanillaArt) -> Image.Image:
    image = canvas(248, 190)
    draw = ImageDraw.Draw(image)
    panel(draw, 0, 0, 248, 190)
    write(art, image, 10, 10, "Storage Link - faces")
    button(art, image, 226, 8, 13, 13, "?")
    header(art, image, 10, 26, 106, "Faces")
    header(art, image, 126, 26, 112, "Copy faces onto")
    net = [(46, 38, "Up"), (10, 58, "West"), (46, 58, "North"),
           (82, 58, "East"), (46, 78, "Down"), (46, 102, "South")]
    for index, (x, y, name) in enumerate(net):
        button(art, image, x, y, 34, 18, name, index != 3)
    for index, name in enumerate(("Next block", "Touching", "Network", "Undo last copy")):
        button(art, image, 126, 38 + index * 20, 112, 18, name)
    write(art, image, 10, 126, "5 / 6 faces visible")
    write(art, image, 10, 137, "Facade: Oak Planks | Dye: none", TEXT_DIM)
    write(art, image, 10, 148, "Hidden face keeps frame and light", TEXT_DIM)
    button(art, image, 10, 160, 110, 20, "Copy setup")
    button(art, image, 168, 160, 70, 20, "Done")
    return image


def manual(art: VanillaArt) -> Image.Image:
    image = canvas(320, 200)
    draw = ImageDraw.Draw(image)
    panel(draw, 0, 0, 320, 200)
    write(art, image, 8, 8, "Storage Manual")
    write(art, image, 8, 20, "Contents", TEXT_DIM)
    chapters = ["Quick start", "Clusters", "Priority", "Reserves", "Quick deposit", "Filters", "Groups",
                "Monitors", "Armory Racks", "Automation", "Crafting", "Salvage", "Cosmetics", "Diagnostics"]
    inset(draw, 0, 28, 108, 158)
    for index, name in enumerate(chapters):
        y = 30 + index * 11
        if index == 0:
            rectangle(draw, 2, y, 103, 10, (170, 189, 208, 255))
        write(art, image, 4, y + 1, name)
    write(art, image, 120, 20, "Quick start")
    body = ["Put a Storage Link against a", "chest. Run Storage Trim from", "the link to a Network Hub,", "then to a Storage Terminal.",
            "", "The terminal now searches", "every connected container.", "", "One hub per network."]
    for index, line in enumerate(body):
        write(art, image, 120, 32 + index * 10, line)
    button(art, image, 120, 174, 20, 18, "<")
    write(art, image, 206, 179, "1 / 14", TEXT_DIM)
    button(art, image, 292, 174, 20, 18, ">")
    return image


def overlay(art: VanillaArt, kind: str) -> Image.Image:
    width, height = (162, 144) if kind == "workstations" else (224, 152)
    image = canvas(width, height)
    draw = ImageDraw.Draw(image)
    panel(draw, 0, 0, width, height)
    write(art, image, 8, 8, "Workstations" if kind == "workstations" else "Crafting plan: Compass")
    write(art, image, width - 16, 8, "x")
    if kind == "workstations":
        rows(art, image, 6, 22, width - 12, 114, [
            ("Furnace 12,64,-8", "furnace"),
            ("Smithing 14,64,-8", "smithing_table"),
            ("Anvil 16,64,-8", "anvil"),
            ("Enchant 18,64,-8", "enchanting_table"),
        ], row_height=20)
    else:
        rows(art, image, 7, 24, 210, 105, [
            ("Compass x1 | available", "compass"),
            ("Iron Ingot x4 | held 216", "iron_ingot"),
            ("Redstone x1 | held 1k", "redstone"),
        ], row_height=26)
        button(art, image, 145, 132, 70, 15, "Craft 1")
    return image


def station_composite(art: VanillaArt) -> Image.Image:
    """Vanilla station page inside terminal: network, station, inventory, XP and linked tabs."""
    image = canvas(221, 282)
    draw = ImageDraw.Draw(image)
    panel(draw, 23, 0, 172, 97)
    write(art, image, 28, 6, "Terminal")
    write(art, image, 116, 6, "Search")
    inset(draw, 26, 18, 166, 76)
    for index, name in enumerate(("iron_ingot", "coal", "copper_ingot", "diamond", "redstone", "oak_log",
                                  "gold_ingot", "lapis_lazuli", "emerald", "stone", "torch", "anvil",
                                  "furnace", "iron_pickaxe", "compass", "paper", "obsidian", "glass")):
        x, y = 28 + index % 9 * 18, 20 + index // 9 * 18
        slot(draw, x, y)
        place_item(image, art, name, x, y)
    for row in range(2, 4):
        for col in range(9):
            slot(draw, 28 + col * 18, 20 + row * 18)
    panel(draw, 2, 2, 18, 18)
    write(art, image, 7, 7, "v")
    panel(draw, 23, 101, 176, 73)
    write(art, image, 30, 108, "Furnace")
    panel(draw, 112, 103, 83, 16)
    write(art, image, 117, 107, "Collect XP: 24")
    for x, y, name in ((78, 119, "iron_ore"), (78, 155, "coal"), (139, 137, "iron_ingot")):
        slot(draw, x, y)
        place_item(image, art, name, x, y)
    panel(draw, 23, 177, 176, 101)
    write(art, image, 30, 183, "Inventory")
    for row in range(3):
        for col in range(9):
            slot(draw, 30 + col * 18, 195 + row * 18)
    for col in range(9):
        slot(draw, 30 + col * 18, 253)
    # The furnace's page is open, so its tab is the pressed one.
    for y, name in ((103, "crafting_table"), (124, "furnace"), (145, "anvil")):
        side_tab(image, art, 202, y, name, name == "furnace")
    for y, icon in ((195, "golden_helmet"), (216, "diamond_pickaxe"), (237, "torch")):
        side_tab(image, art, 202, y, icon, icon != "diamond_pickaxe")
    return image


def item_picker(art: VanillaArt) -> Image.Image:
    """NetworkItemPicker's compact dropdown, shared by Hub, Node and Salvage."""
    image = canvas(190, 110)
    draw = ImageDraw.Draw(image)
    inset(draw, 0, 0, 190, 110)
    write(art, image, 4, 4, "4 matches")
    write(art, image, 147, 4, "Esc", TEXT_DIM)
    for index, (name, icon, count) in enumerate((
            ("Iron Ingot", "iron_ingot", "1k"),
            ("Iron Pickaxe", "iron_pickaxe", "12"),
            ("Iron Sword", "iron_sword", "4"),
            ("Iron Block", "iron_block", "64"))):
        y = 13 + index * 14
        if index & 1:
            rectangle(draw, 2, y, 186, 14, STRIPE)
        place_item(image, art, icon, 3, y - 1)
        write(art, image, 22, y + 3, name)
        write(art, image, 166, y + 3, count)
    write(art, image, 4, 74, "Search narrows network items", TEXT_DIM)
    return image


def save(name: str, image: Image.Image) -> None:
    image.resize((image.width * SCALE, image.height * SCALE), Image.Resampling.NEAREST).save(OUT / f"{name}.png")


def contact_sheet(images: list[tuple[str, Image.Image]], art: VanillaArt, sheet_name: str) -> None:
    columns = 3
    cell_width = 386
    row_heights = [max(image.height for _, image in images[start:start + columns]) + 32
                   for start in range(0, len(images), columns)]
    sheet = canvas(columns * cell_width, sum(row_heights) + 8)
    row_tops = [8]
    for height in row_heights:
        row_tops.append(row_tops[-1] + height)
    for index, (entry_name, preview) in enumerate(images):
        x = index % columns * cell_width + 12
        y = row_tops[index // columns] + 4
        write(art, sheet, x, y, entry_name.replace("-", " ").title(), HIGHLIGHT)
        sheet.alpha_composite(preview, (x, y + 16))
    sheet.resize((sheet.width * SCALE, sheet.height * SCALE), Image.Resampling.NEAREST).save(
        ROOT / f"docs/{sheet_name}.png")


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    art = VanillaArt()
    try:
        images: list[tuple[str, Image.Image]] = []
        for state, _, _ in HUB_TABS:
            images.append((f"hub-{state}", hub(art, state)))
        for role in ("Import", "Export", "Stock"):
            images.append((f"node-{role.lower()}", node(art, role)))
        images.extend((
            ("artisan-bench", bench(art)), ("armory-rack", rack(art)),
            ("salvage", salvage(art, "salvage")), ("salvage-uncraft", salvage(art, "uncraft")),
            ("salvage-automation", salvage(art, "automation")),
            ("config-card", card(art)), ("paint-faces", faces(art)),
            ("storage-manual", manual(art)),
            ("workstations", overlay(art, "workstations")),
            ("station-composite", station_composite(art)),
            ("crafting-planner", overlay(art, "planner")), ("network-item-picker", item_picker(art)),
        ))
        for name, image in images:
            save(name, image)
        contact_sheet(images[:len(HUB_TABS)], art, "vanilla-hub-gallery")
        contact_sheet(images[len(HUB_TABS):], art, "vanilla-other-ui-gallery")
    finally:
        art.close()


if __name__ == "__main__":
    main()
