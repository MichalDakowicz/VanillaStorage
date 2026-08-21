#!/usr/bin/env python3
"""Generate placeholder 16x16 textures for Vanilla Storage.

These are NOT art. They exist so the mod is playtestable and so a wall of blocks is readable at a
glance while the real 16x sprites (OVERVIEW section 8: vanilla wood/metal palette, no emissive, no
animation) are still to be drawn. Every file this writes is meant to be overwritten.

Each block type gets a distinct silhouette so you can tell a hub from a link from six blocks away,
and each wood family gets its own base colour so the variant system is visibly working. Deliberately
flat and slightly ugly: a placeholder that looks finished is a placeholder nobody replaces.

Run from the repo root:
    python tools/placeholder_textures.py
"""

from __future__ import annotations

import pathlib
import struct
import zlib

SIZE = 16

# One base colour per WoodVariant, in the same order as the enum. Vanilla-ish wood and metal tones.
VARIANTS: dict[str, tuple[int, int, int]] = {
    "oak": (0xB8, 0x94, 0x5F),
    "spruce": (0x6B, 0x50, 0x33),
    "birch": (0xD7, 0xC1, 0x85),
    "jungle": (0xA9, 0x74, 0x49),
    "acacia": (0xBA, 0x63, 0x37),
    "dark_oak": (0x4A, 0x33, 0x19),
    "mangrove": (0x7A, 0x3B, 0x2E),
    "cherry": (0xE3, 0xB7, 0xC0),
    "pale_oak": (0xC4, 0xB9, 0xA6),
    "bamboo": (0xC8, 0xB4, 0x57),
    "crimson": (0x7B, 0x3E, 0x5B),
    "warped": (0x2E, 0x7A, 0x72),
    "stone": (0x7F, 0x7F, 0x7F),
    "deepslate": (0x4F, 0x4F, 0x52),
    "copper": (0xC0, 0x6A, 0x47),
}

COPPER = (0xC0, 0x6A, 0x47)
IRON = (0xD8, 0xD8, 0xD8)
AMETHYST = (0x9A, 0x5C, 0xC6)
REDSTONE = (0xAA, 0x2A, 0x1E)


def shade(colour: tuple[int, int, int], factor: float) -> tuple[int, int, int]:
    return tuple(max(0, min(255, int(channel * factor))) for channel in colour)  # type: ignore[return-value]


def blank(colour: tuple[int, int, int]) -> list[list[tuple[int, int, int, int]]]:
    return [[(*colour, 255) for _ in range(SIZE)] for _ in range(SIZE)]


def draw_border(pixels, colour) -> None:
    for i in range(SIZE):
        for x, y in ((i, 0), (i, SIZE - 1), (0, i), (SIZE - 1, i)):
            pixels[y][x] = (*colour, 255)


def fill_rect(pixels, x0, y0, x1, y1, colour) -> None:
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            pixels[y][x] = (*colour, 255)


def transparent() -> list[list[tuple[int, int, int, int]]]:
    return [[(0, 0, 0, 0) for _ in range(SIZE)] for _ in range(SIZE)]


def write_png(path: pathlib.Path, pixels) -> None:
    raw = bytearray()
    for row in pixels:
        raw.append(0)  # filter type 0
        for r, g, b, a in row:
            raw += bytes((r, g, b, a))

    def chunk(kind: bytes, payload: bytes) -> bytes:
        return (
            struct.pack(">I", len(payload))
            + kind
            + payload
            + struct.pack(">I", zlib.crc32(kind + payload) & 0xFFFFFFFF)
        )

    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", SIZE, SIZE, 8, 6, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    png += chunk(b"IEND", b"")

    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(png)


# ---------------------------------------------------------------- block sprites


def trim(base):
    """Plain panel with a recessed border — the block you place hundreds of, so it stays quiet."""
    pixels = blank(base)
    draw_border(pixels, shade(base, 0.72))
    return pixels


def link(base):
    """Panel with a copper boss in the middle: the block that claims a cluster."""
    pixels = trim(base)
    fill_rect(pixels, 5, 5, 10, 10, shade(COPPER, 0.85))
    fill_rect(pixels, 6, 6, 9, 9, COPPER)
    fill_rect(pixels, 7, 7, 8, 8, AMETHYST)
    return pixels


def hub(base):
    """Iron frame with an amethyst core — heavier than everything else, because it is the anchor."""
    pixels = blank(base)
    draw_border(pixels, shade(IRON, 0.55))
    fill_rect(pixels, 3, 3, 12, 12, IRON)
    fill_rect(pixels, 5, 5, 10, 10, shade(AMETHYST, 0.8))
    fill_rect(pixels, 6, 6, 9, 9, AMETHYST)
    fill_rect(pixels, 7, 7, 8, 8, REDSTONE)
    return pixels


def terminal_front(base):
    """A screen in a frame, so the front face is unmistakable from behind."""
    pixels = blank(base)
    draw_border(pixels, shade(base, 0.72))
    fill_rect(pixels, 2, 2, 13, 11, shade(base, 0.5))
    fill_rect(pixels, 3, 3, 12, 10, (0x1E, 0x28, 0x30))
    for y in range(4, 10, 2):
        fill_rect(pixels, 4, y, 11, y, (0x3C, 0x6E, 0x7A))
    fill_rect(pixels, 3, 13, 12, 13, shade(COPPER, 0.9))
    return pixels


def crafting_terminal_front(base):
    """The terminal's screen with a 3x3 grid over it, so the two blocks are told apart in a wall."""
    pixels = blank(base)
    draw_border(pixels, shade(base, 0.72))
    fill_rect(pixels, 2, 2, 13, 11, shade(base, 0.5))
    fill_rect(pixels, 3, 3, 12, 10, (0x1E, 0x28, 0x30))
    for y in (4, 6, 8):
        for x in (4, 7, 10):
            fill_rect(pixels, x, y, x + 1, y + 1, (0x5C, 0x8E, 0x9A))
    fill_rect(pixels, 3, 13, 12, 13, shade(COPPER, 0.9))
    return pixels


def terminal_side(base):
    pixels = trim(base)
    fill_rect(pixels, 0, 12, SIZE - 1, 13, shade(COPPER, 0.9))
    return pixels


# ----------------------------------------------------------------- item sprites


def storage_chip():
    """Amethyst wafer on a copper carrier with a redstone trace."""
    pixels = transparent()
    fill_rect(pixels, 3, 4, 12, 11, shade(COPPER, 0.75))
    fill_rect(pixels, 4, 5, 11, 10, COPPER)
    fill_rect(pixels, 6, 6, 9, 9, AMETHYST)
    fill_rect(pixels, 7, 7, 8, 8, shade(AMETHYST, 1.25))
    for x in (2, 13):
        fill_rect(pixels, x, 6, x, 9, REDSTONE)
    return pixels


def tuner():
    """A stick with an iron head and an amethyst tip. Reads as a tool, not a wand."""
    pixels = transparent()
    fill_rect(pixels, 7, 8, 8, 14, (0x8B, 0x6A, 0x3F))
    fill_rect(pixels, 6, 5, 9, 8, IRON)
    fill_rect(pixels, 6, 5, 9, 5, shade(IRON, 0.7))
    fill_rect(pixels, 7, 2, 8, 4, AMETHYST)
    fill_rect(pixels, 7, 2, 8, 2, shade(AMETHYST, 1.3))
    return pixels


def bench_front(base):
    """An anvil-ish block with a chip window: the block a base is built around once."""
    pixels = blank(base)
    draw_border(pixels, shade(IRON, 0.5))
    fill_rect(pixels, 2, 2, 13, 13, shade(IRON, 0.85))
    fill_rect(pixels, 3, 9, 12, 12, shade(IRON, 0.6))
    fill_rect(pixels, 5, 3, 10, 7, (0x1E, 0x22, 0x28))
    fill_rect(pixels, 6, 4, 9, 6, AMETHYST)
    fill_rect(pixels, 7, 5, 8, 5, shade(AMETHYST, 1.3))
    return pixels


def bench_side(base):
    pixels = blank(shade(base, 0.9))
    draw_border(pixels, shade(IRON, 0.5))
    fill_rect(pixels, 0, 9, SIZE - 1, 10, shade(IRON, 0.7))
    fill_rect(pixels, 0, 3, SIZE - 1, 3, shade(IRON, 0.75))
    return pixels


def salvage_side(base):
    """A stone block with a grinding band: it is the grindstone's cousin, not more network hardware."""
    pixels = blank(shade(base, 0.85))
    draw_border(pixels, shade(base, 0.55))
    fill_rect(pixels, 0, 6, SIZE - 1, 9, shade(base, 0.65))
    fill_rect(pixels, 0, 7, SIZE - 1, 7, shade(IRON, 0.6))
    return pixels


def salvage_front(base):
    """A grinding wheel over a hopper mouth: things go in whole and come out as less."""
    pixels = blank(shade(base, 0.85))
    draw_border(pixels, shade(base, 0.55))
    fill_rect(pixels, 3, 2, 12, 8, shade(IRON, 0.55))
    fill_rect(pixels, 5, 3, 10, 7, (0x1E, 0x22, 0x28))
    fill_rect(pixels, 6, 4, 9, 6, shade(IRON, 0.95))
    fill_rect(pixels, 7, 5, 8, 5, (0x1E, 0x22, 0x28))
    for i in range(4):
        fill_rect(pixels, 4 + i, 10 + i // 2, 11 - i, 10 + i // 2, shade(base, 0.6))
    return pixels


def upgrade_card(accent):
    """A chip on a card, tinted by what the upgrade does. Same silhouette so they read as one set."""
    def draw():
        pixels = transparent()
        fill_rect(pixels, 3, 3, 12, 12, shade(IRON, 0.55))
        fill_rect(pixels, 4, 4, 11, 11, accent)
        fill_rect(pixels, 6, 6, 9, 9, AMETHYST)
        fill_rect(pixels, 7, 7, 8, 8, shade(AMETHYST, 1.3))
        for x in (2, 13):
            fill_rect(pixels, x, 6, x, 9, shade(IRON, 0.7))
        return pixels

    return draw


def rack_front(base):
    """Pegs with gear hanging on them, so a wall of racks reads as an armoury rather than as storage."""
    pixels = blank(base)
    draw_border(pixels, shade(base, 0.72))
    for x in (3, 7, 11):
        fill_rect(pixels, x, 2, x + 1, 3, shade(IRON, 0.8))
    fill_rect(pixels, 3, 4, 4, 9, IRON)
    fill_rect(pixels, 7, 4, 8, 7, shade(COPPER, 0.9))
    fill_rect(pixels, 11, 4, 12, 10, shade(IRON, 0.6))
    fill_rect(pixels, 2, 12, 13, 13, shade(base, 0.55))
    return pixels


def rack_side(base):
    pixels = trim(base)
    fill_rect(pixels, 0, 3, SIZE - 1, 3, shade(IRON, 0.7))
    fill_rect(pixels, 0, 12, SIZE - 1, 12, shade(IRON, 0.7))
    return pixels


def dock_front(base):
    """A leather pack hanging on two pegs: the block reads as a hook for somebody's bag."""
    leather = (0x8B, 0x5E, 0x3C)
    pixels = blank(base)
    draw_border(pixels, shade(base, 0.72))
    # The pegs, one either side, above the pack.
    fill_rect(pixels, 3, 2, 4, 3, shade(IRON, 0.7))
    fill_rect(pixels, 11, 2, 12, 3, shade(IRON, 0.7))
    # The pack itself, with a flap and a buckle.
    fill_rect(pixels, 4, 4, 11, 13, shade(leather, 0.7))
    fill_rect(pixels, 5, 5, 10, 12, leather)
    fill_rect(pixels, 5, 5, 10, 7, shade(leather, 1.2))
    fill_rect(pixels, 7, 7, 8, 8, shade(IRON, 0.85))
    return pixels


def dock_side(base):
    """The frame with two rails on it, like the rack: same furniture family, different face."""
    pixels = trim(base)
    fill_rect(pixels, 0, 2, SIZE - 1, 2, shade(IRON, 0.7))
    fill_rect(pixels, 0, 13, SIZE - 1, 13, shade((0x8B, 0x5E, 0x3C), 0.9))
    return pixels


def monitor_front(base):
    """A dark readout panel in a thin frame: the face a number is drawn on."""
    pixels = blank(base)
    draw_border(pixels, shade(base, 0.72))
    fill_rect(pixels, 2, 2, 13, 13, shade(base, 0.5))
    fill_rect(pixels, 3, 3, 12, 12, (0x16, 0x1C, 0x22))
    fill_rect(pixels, 4, 4, 11, 5, (0x2A, 0x3A, 0x44))
    return pixels


def monitor_side(base):
    pixels = blank(shade(base, 0.8))
    draw_border(pixels, shade(base, 0.6))
    return pixels


def storage_manual():
    """A book with a copper clasp, so it reads as this mod's book rather than a vanilla one."""
    pixels = transparent()
    fill_rect(pixels, 3, 2, 12, 13, (0x6B, 0x4A, 0x2E))
    fill_rect(pixels, 4, 3, 11, 12, (0xC9, 0xB8, 0x94))
    fill_rect(pixels, 7, 2, 8, 13, shade(COPPER, 0.9))
    fill_rect(pixels, 5, 5, 6, 5, (0x6B, 0x4A, 0x2E))
    fill_rect(pixels, 9, 5, 10, 5, (0x6B, 0x4A, 0x2E))
    fill_rect(pixels, 5, 8, 10, 8, (0x6B, 0x4A, 0x2E))
    return pixels


def node_side(base):
    """Metal-banded panel: a node reads as machinery in a wall of storage, not as more wiring."""
    pixels = blank(shade(base, 0.9))
    draw_border(pixels, shade(IRON, 0.5))
    fill_rect(pixels, 0, 7, SIZE - 1, 8, shade(IRON, 0.75))
    return pixels


def _node_front(base, arrow_colour, pointing_in):
    """A funnel on the face, drawn pointing the way items travel through it."""
    pixels = blank(shade(base, 0.9))
    draw_border(pixels, shade(IRON, 0.5))
    fill_rect(pixels, 3, 3, 12, 12, shade(IRON, 0.85))
    fill_rect(pixels, 4, 4, 11, 11, (0x1E, 0x22, 0x28))
    if pointing_in:
        for i in range(4):
            fill_rect(pixels, 5 + i, 5 + i, 10 - i, 5 + i, arrow_colour)
    else:
        for i in range(4):
            fill_rect(pixels, 5 + i, 10 - i, 10 - i, 10 - i, arrow_colour)
    return pixels


def import_front(base):
    return _node_front(base, (0x7B, 0xC4, 0x6C), True)


def export_front(base):
    return _node_front(base, (0xE0, 0xA0, 0x30), False)


def stock_front(base):
    """Export's funnel with a level mark across it: a Stock Node pushes up to a line and stops."""
    pixels = _node_front(base, (0x6C, 0xA8, 0xC4), False)
    fill_rect(pixels, 5, 6, 10, 6, (0xD8, 0xD8, 0xD8))
    return pixels


def config_card():
    """A punched card with an amethyst chip in the corner."""
    pixels = transparent()
    fill_rect(pixels, 2, 4, 13, 11, (0xC9, 0xB8, 0x94))
    fill_rect(pixels, 2, 4, 13, 4, (0x9A, 0x8B, 0x6B))
    for x in range(4, 12, 2):
        fill_rect(pixels, x, 6, x, 6, (0x6B, 0x5A, 0x3E))
    fill_rect(pixels, 4, 8, 9, 9, (0x6B, 0x5A, 0x3E))
    fill_rect(pixels, 11, 8, 12, 10, AMETHYST)
    return pixels


def tool_link(base):
    """An iron plate with a socket in it: the block a workstation plugs into."""
    iron = (0xC8, 0xC8, 0xD0)
    pixels = blank(base)
    draw_border(pixels, shade(base, 0.72))
    fill_rect(pixels, 2, 2, 13, 13, shade(iron, 0.62))
    fill_rect(pixels, 3, 3, 12, 12, iron)
    # The socket: a dark square with an amethyst pin, so it reads as "something connects here".
    fill_rect(pixels, 5, 5, 10, 10, shade(iron, 0.35))
    fill_rect(pixels, 7, 7, 8, 8, AMETHYST)
    # Four bolts, one per corner, which is what makes it look bolted to the block beside it.
    for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)):
        fill_rect(pixels, x, y, x, y, shade(iron, 0.45))
    return pixels


def resonator(base):
    """Concentric rings on an amethyst face: a radius, drawn as a radius."""
    pixels = blank(base)
    draw_border(pixels, shade(base, 0.72))
    fill_rect(pixels, 2, 2, 13, 13, shade(AMETHYST, 0.55))
    fill_rect(pixels, 4, 4, 11, 11, shade(AMETHYST, 0.8))
    fill_rect(pixels, 6, 6, 9, 9, AMETHYST)
    fill_rect(pixels, 7, 7, 8, 8, shade(AMETHYST, 1.35))
    return pixels


def beacon_uplink(base):
    """A beam leaving the top of the block: the tier that answers anywhere in the dimension."""
    pixels = blank(base)
    draw_border(pixels, shade(base, 0.72))
    fill_rect(pixels, 2, 2, 13, 13, shade(AMETHYST, 0.5))
    fill_rect(pixels, 4, 6, 11, 13, (0x2E, 0x8B, 0x8B))
    fill_rect(pixels, 6, 0, 9, 6, (0xBF, 0xF2, 0xEA))
    fill_rect(pixels, 7, 0, 8, 6, (0xFF, 0xFF, 0xFF))
    fill_rect(pixels, 6, 9, 9, 12, shade(AMETHYST, 1.2))
    return pixels


def echo_anchor(base):
    """A deep-dark eye on black stone: the one block made of something you cannot farm."""
    pixels = blank(shade(base, 0.35))
    draw_border(pixels, (0x10, 0x14, 0x18))
    fill_rect(pixels, 3, 3, 12, 12, (0x1A, 0x22, 0x28))
    fill_rect(pixels, 5, 5, 10, 10, (0x2C, 0x4A, 0x52))
    fill_rect(pixels, 6, 6, 9, 9, (0x63, 0xA8, 0xA0))
    fill_rect(pixels, 7, 7, 8, 8, (0xC8, 0xF0, 0xE4))
    return pixels


def wireless_terminal():
    """The terminal's screen in a handheld frame, with an ender-pearl bead in the corner."""
    pixels = transparent()
    fill_rect(pixels, 3, 2, 12, 14, shade(IRON, 0.55))
    fill_rect(pixels, 4, 3, 11, 11, (0x1E, 0x28, 0x30))
    for y in range(4, 10, 2):
        fill_rect(pixels, 5, y, 10, y, (0x3C, 0x6E, 0x7A))
    fill_rect(pixels, 4, 12, 11, 13, shade(COPPER, 0.9))
    fill_rect(pixels, 10, 0, 12, 2, (0x14, 0x8B, 0x7A))
    fill_rect(pixels, 11, 0, 11, 1, (0x8C, 0xF2, 0xDC))
    return pixels


def backpack_terminal_upgrade():
    """An upgrade card carrying a terminal screen: a leather-brown frame around a lit display."""
    pixels = transparent()
    fill_rect(pixels, 2, 2, 13, 13, (0x6B, 0x4A, 0x2E))
    fill_rect(pixels, 3, 3, 12, 12, (0x9A, 0x6F, 0x45))
    fill_rect(pixels, 4, 4, 11, 11, (0x1E, 0x28, 0x30))
    for y in range(5, 11, 2):
        fill_rect(pixels, 5, y, 10, y, (0x3C, 0x6E, 0x7A))
    fill_rect(pixels, 5, 5, 6, 6, AMETHYST)
    return pixels


BLOCK_SPRITES = {
    "storage_trim": trim,
    "storage_link": link,
    "network_hub": hub,
    "storage_terminal": terminal_side,
    "storage_terminal_front": terminal_front,
    "artisan_bench": bench_side,
    "artisan_bench_front": bench_front,
    "crafting_terminal": terminal_side,
    "crafting_terminal_front": crafting_terminal_front,
    "armory_rack": rack_side,
    "armory_rack_front": rack_front,
    # §4.9 — the dock, with a pack drawn on its front face so a kit room reads as one.
    "backpack_dock": dock_side,
    "backpack_dock_front": dock_front,
    "storage_monitor": monitor_side,
    "storage_monitor_front": monitor_front,
    "import_node": node_side,
    "import_node_front": import_front,
    "export_node": node_side,
    "export_node_front": export_front,
    "stock_node": node_side,
    "stock_node_front": stock_front,
    "salvage_bench": salvage_side,
    "salvage_bench_front": salvage_front,
    # §4.10 — the Tool Link. A plain cube: what it adopted is whichever neighbour has a screen, so a front
    # face would be pointing at one of six answers.
    "tool_link": tool_link,
    # §4.11 — the three wireless blocks. Plain cubes, so one sprite each and no front face.
    "resonator": resonator,
    "beacon_uplink": beacon_uplink,
    "echo_anchor": echo_anchor,
}


def main() -> None:
    root = pathlib.Path(__file__).resolve().parent.parent
    blocks = root / "src/main/resources/assets/vstorage/textures/block"
    items = root / "src/main/resources/assets/vstorage/textures/item"

    written = 0
    for name, sprite in BLOCK_SPRITES.items():
        for variant, colour in VARIANTS.items():
            write_png(blocks / f"{name}_{variant}.png", sprite(colour))
            written += 1

    write_png(items / "storage_chip.png", storage_chip())
    write_png(items / "tuner.png", tuner())
    write_png(items / "storage_manual.png", storage_manual())
    write_png(items / "config_card.png", config_card())
    write_png(items / "wireless_terminal.png", wireless_terminal())
    # §9.1 — the Backpack Terminal Upgrade. Drawn whether or not Sophisticated is installed, because the item
    # is registered either way (see VSItems) and a missing texture would be the visible half of that.
    write_png(items / "backpack_terminal_upgrade.png", backpack_terminal_upgrade())
    written += 6

    # One upgrade sprite per upgrade, accent-coloured by what it does: a book is paper, choosing is lapis,
    # speed is redstone, bulk is wood, machinery is iron.
    upgrades = {
        "sub_recipe_upgrade": (0xC9, 0xB8, 0x94),
        "substitution_upgrade": (0x3A, 0x54, 0xA8),
        "speed_upgrade": (0xAA, 0x2A, 0x1E),
        "bulk_upgrade": (0x8B, 0x6A, 0x3F),
        "workstation_upgrade": (0xB0, 0xB0, 0xB8),
    }
    for name, accent in upgrades.items():
        write_png(items / f"{name}.png", upgrade_card(accent)())
        written += 1

    print(f"wrote {written} placeholder textures under assets/vstorage/textures")


if __name__ == "__main__":
    main()
