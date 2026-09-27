"""Render a preview sheet of every texture, the base coat joined into walls, and a few dyes over it.

    python tools/generate_texture_preview.py [output.png]

Writes ``docs/texture-preview.png`` by default. Nothing here ships; it exists because there is no client on the
machine that generates the art, and "does a wall of these join without a seam" is a question about the picture of a
wall, not about any one tile.

**The walls are assembled exactly the way the game assembles them.** ``quadrant_tile`` is a line-for-line port of
``vstorage.cosmetic.BaseCoatTile`` — same bit layout, same table — and each block face is drawn as four 8x8
quadrants picked by it, from the five PNGs on disk. So a seam, notch or spur that shows here is one the game will
draw, and one that does not show here is not in the tile set. If BaseCoatTile's table ever changes, this port has
to change with it; the table is short enough to compare by eye.
"""

from __future__ import annotations

import sys
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile

from PIL import Image, ImageDraw, ImageFont

from vs_art import OAK, ROOT, TEXTURES, opacity

# -- BaseCoatTile, ported ---------------------------------------------------------------------------------------

ISOLATED, INTERIOR, COLUMN, ROW, CORNER = range(5)
U_NEG, U_POS, V_NEG, V_POS = 1, 2, 4, 8
UNEG_VNEG, UPOS_VNEG, UNEG_VPOS, UPOS_VPOS = 16, 32, 64, 128
QUADRANT_TILE = [ISOLATED, ROW, COLUMN, CORNER, ISOLATED, ROW, COLUMN, INTERIOR]
TILE_FILE = ["base", "base/interior", "base/column", "base/row", "base/corner"]
BUILDING_TILE_FILE = ["base_building_framed", "base_building/interior", "base_building/column",
                      "base_building/row", "base_building/corner"]


def quadrant_tile(ring: int, pos_u: bool, pos_v: bool) -> int:
    along_u = bool(ring & (U_POS if pos_u else U_NEG))
    along_v = bool(ring & (V_POS if pos_v else V_NEG))
    diagonal_bit = (UPOS_VPOS if pos_v else UPOS_VNEG) if pos_u else (UNEG_VPOS if pos_v else UNEG_VNEG)
    diagonal = bool(ring & diagonal_bit)
    return QUADRANT_TILE[int(along_u) | int(along_v) << 1 | int(diagonal) << 2]


def ring_of(grid: dict[tuple[int, int], str], x: int, y: int) -> int:
    """The eight join bits of a face in a flat wall. Joined means: occupied, and the same dye."""
    me = grid[(x, y)]

    def joined(dx: int, dy: int) -> bool:
        return grid.get((x + dx, y + dy)) == me

    ring = 0
    for bit, (dx, dy) in ((U_NEG, (-1, 0)), (U_POS, (1, 0)), (V_NEG, (0, -1)), (V_POS, (0, 1)),
                          (UNEG_VNEG, (-1, -1)), (UPOS_VNEG, (1, -1)), (UNEG_VPOS, (-1, 1)),
                          (UPOS_VPOS, (1, 1))):
        if joined(dx, dy):
            ring |= bit
    return ring


# -- tinting ----------------------------------------------------------------------------------------------------

# What TrimColor.tint() multiplies by: vanilla DyeColor.getTextureDiffuseColor() for a dye, and the copper of an
# undyed block (TrimColor.UNDYED_TINT) otherwise. Keep "undyed" equal to that constant or this sheet lies.
DYES = {
    "undyed": 0xFF9A72, "white": 0xF9FFFE, "orange": 0xF9801D, "magenta": 0xC74EBD, "light_blue": 0x3AB3DA,
    "yellow": 0xFED83D, "lime": 0x80C71F, "pink": 0xF38BAA, "gray": 0x474F52, "light_gray": 0x9D9D97,
    "cyan": 0x169C9C, "purple": 0x8932B8, "blue": 0x3C44AA, "brown": 0x835432, "green": 0x5E7C16,
    "red": 0xB02E26, "black": 0x1D1D21,
}


def tint(image: Image.Image, rgb: int) -> Image.Image:
    r, g, b = (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255
    out = image.copy()
    px = out.load()
    for y in range(out.height):
        for x in range(out.width):
            pr, pg, pb, pa = px[x, y]
            px[x, y] = (pr * r // 255, pg * g // 255, pb * b // 255, pa)
    return out


def load(relative: str) -> Image.Image:
    return Image.open(TEXTURES / relative).convert("RGBA")


def vanilla_oak() -> Image.Image:
    """Preview the rack using Minecraft's actual oak planks when the dev jar exists."""
    for jar in (ROOT / "build/moddev/artifacts").glob("minecraft-patched-*-merged.jar"):
        with ZipFile(jar) as archive:
            data = archive.read("assets/minecraft/textures/block/oak_planks.png")
        return Image.open(BytesIO(data)).convert("RGBA")
    return Image.new("RGBA", (16, 16), OAK[3])


# -- composition ------------------------------------------------------------------------------------------------

def wall(layout: list[str], dyes: dict[str, int], overlays: dict[str, str] | None = None,
         tile_files: list[str] = TILE_FILE) -> Image.Image:
    """A flat wall of block faces at 1 texel = 1 pixel.

    ``layout`` is rows of characters; ``.`` is empty, a lower-case letter is a plain block whose dye group is that
    letter (blocks join only within a group, as they join only with the same dye in game), and a character listed
    in ``overlays`` is a block of group ``a`` carrying that overlay, drawn untinted on top as the model does.
    """
    tiles = [load(f"block/{name}.png") for name in tile_files]
    grid: dict[tuple[int, int], str] = {}
    marks: dict[tuple[int, int], str] = {}
    for y, row in enumerate(layout):
        for x, ch in enumerate(row):
            if ch == ".":
                continue
            if overlays and ch in overlays:
                grid[(x, y)] = "a"
                marks[(x, y)] = overlays[ch]
            else:
                grid[(x, y)] = ch
    width = max(len(r) for r in layout) * 16
    height = len(layout) * 16
    out = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    for (x, y), group in grid.items():
        ring = ring_of(grid, x, y)
        face = Image.new("RGBA", (16, 16))
        for q in range(4):
            pos_u, pos_v = bool(q & 1), bool(q & 2)
            tile = tiles[quadrant_tile(ring, pos_u, pos_v)]
            box = (8 if pos_u else 0, 8 if pos_v else 0, 16 if pos_u else 8, 16 if pos_v else 8)
            face.paste(tile.crop(box), box[:2])
        face = tint(face, dyes.get(group, 0xFFFFFF))
        if marks.get((x, y)) == "rack":
            face = vanilla_oak()
            face.alpha_composite(load("block/rack_frame.png"))
        if (x, y) in marks:
            face.alpha_composite(load(f"block/overlay/{marks[(x, y)]}.png"))
        out.paste(face, (x * 16, y * 16))
    return out


def scaled(image: Image.Image, factor: int) -> Image.Image:
    return image.resize((image.width * factor, image.height * factor), Image.Resampling.NEAREST)


def checker(width: int, height: int, cell: int = 4) -> Image.Image:
    image = Image.new("RGBA", (width, height), (78, 78, 84, 255))
    draw = ImageDraw.Draw(image)
    for y in range(0, height, cell):
        for x in range(0, width, cell):
            if (x // cell + y // cell) % 2:
                draw.rectangle((x, y, x + cell - 1, y + cell - 1), fill=(64, 64, 70, 255))
    return image


# -- the sheet --------------------------------------------------------------------------------------------------

WALL = [
    "aaaa.b.c",
    "aaaa.b..",
    "aa.aaaa.",
    "aaaaa...",
]

OVERLAY_ROLES = ["terminal", "crafting", "bench", "salvage", "rack", "import", "export", "stock",
                 "monitor", "link", "hub", "tool_link", "resonator", "uplink", "anchor"]

ITEMS = ["storage_chip", "storage_manual", "tuner", "paint_brush", "config_card", "wireless_terminal",
         "wireless_crafting_terminal", "backpack_terminal_upgrade", "sub_recipe_upgrade", "substitution_upgrade",
         "speed_upgrade", "bulk_upgrade", "workstation_upgrade"]


def main() -> None:
    target = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "docs/texture-preview.png"
    font = ImageFont.load_default()
    sections: list[tuple[str, Image.Image]] = []

    strip = Image.new("RGBA", (80, 16))
    for i, name in enumerate(TILE_FILE):
        strip.paste(load(f"block/{name}.png"), (i * 16, 0))
    sections.append(("base coat as drawn, before any tint: lone / interior / column / row / corner", scaled(strip, 8)))

    building = Image.new("RGBA", (80, 32))
    building.paste(load("block/base_building_framed.png"), (0, 0))
    building.paste(wall(["aa", "aa"], {"a": 0xFFFFFF}, tile_files=BUILDING_TILE_FILE), (16, 0))
    interior = load("block/base_building.png")
    for y in range(2):
        for x in range(2):
            building.paste(interior, (48 + x * 16, y * 16))
    sections.append(("building forms: bordered lone block / 2x2 joined full blocks / slab-stair field", scaled(building, 6)))

    joined = wall(WALL, {"a": DYES["undyed"], "b": DYES["undyed"], "c": DYES["undyed"]})
    dyed = wall(WALL, {"a": DYES["light_blue"], "b": DYES["red"], "c": DYES["lime"]})
    pair = Image.new("RGBA", (joined.width * 2 + 16, joined.height))
    pair.paste(joined, (0, 0))
    pair.paste(dyed, (joined.width + 16, 0))
    sections.append(("joined wall, undyed and dyed (b and c are separate dye groups)", scaled(pair, 4)))

    swatch_names = [n for n in DYES if n != "undyed"]
    swatches = Image.new("RGBA", (len(swatch_names) * 34, 32))
    for i, name in enumerate(swatch_names):
        swatches.paste(wall(["aa", "aa"], {"a": DYES[name]}), (i * 34, 0))
    sections.append(("all sixteen dyes over a 2x2 joined patch", scaled(swatches, 3)))

    overlay_sheet = Image.new("RGBA", (len(OVERLAY_ROLES) * 18, 16 * 3 + 4))
    for i, role in enumerate(OVERLAY_ROLES):
        plain = checker(16, 16, 2)
        plain.alpha_composite(load(f"block/overlay/{role}.png"))
        overlay_sheet.paste(plain, (i * 18, 0))
        overlay_sheet.paste(wall(["A"], {"a": DYES["undyed"]}, {"A": role}), (i * 18, 17))
        overlay_sheet.paste(wall(["A"], {"a": DYES["blue"]}, {"A": role}), (i * 18, 34))
    # Plain hyphens in titles: PIL's default bitmap font has no em dash and draws a box instead.
    sections.append(("overlays: alone / on the undyed base / on a blue base  -  "
                     + ", ".join(f"{r} {opacity(load(f'block/overlay/{r}.png')):.0%}" for r in OVERLAY_ROLES),
                     scaled(overlay_sheet, 5)))

    terminals = wall(
        ["ATCBa", "aaaaa", "SaMaa", "aIEOa"],
        {"a": DYES["undyed"]},
        {"A": "terminal", "T": "crafting", "C": "bench", "B": "salvage", "S": "stock", "M": "monitor",
         "I": "import", "E": "export", "O": "hub"})
    sections.append(("a storage wall, joined, with overlays", scaled(terminals, 4)))

    item_sheet = Image.new("RGBA", (len(ITEMS) * 18, 16))
    for i, name in enumerate(ITEMS):
        cell = checker(16, 16, 2)
        cell.alpha_composite(load(f"item/{name}.png"))
        item_sheet.paste(cell, (i * 18, 0))
    sections.append(("items: " + ", ".join(ITEMS), scaled(item_sheet, 6)))

    pad = 12
    width = max(img.width for _, img in sections) + pad * 2
    height = sum(img.height + 22 for _, img in sections) + pad
    sheet = Image.new("RGBA", (width, height), (32, 32, 36, 255))
    draw = ImageDraw.Draw(sheet)
    y = pad
    for title, img in sections:
        draw.text((pad, y), title, fill=(220, 220, 225), font=font)
        y += 14
        sheet.alpha_composite(img, (pad, y))
        y += img.height + 8
    target.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(target)
    print(f"wrote {target}")


if __name__ == "__main__":
    main()
