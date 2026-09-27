"""Draw the thirteen item sprites (docs/TEXTURES.md §3).

    python tools/generate_items.py

Writes ``item/<name>.png``. Flat 16x16 sprites with alpha, no tint, in vanilla's item register: a readable
silhouette first, a dark outline taken from each shape's own darkest shade (never flat black, which is what makes
a sprite look pasted on), and the tool-like items laid on the diagonal from bottom-left to top-right the way every
vanilla tool is.

**Families share a silhouette on purpose.** The five crafting upgrades are one card with a different glyph in its
window, so a player learns "this shape goes in the Artisan Bench" once. The two wireless terminals are one handset
whose screen repeats the block they talk to — cyan list for the Storage Terminal, oak body and amber grid for the
Crafting Terminal — which is the one pair TEXTURES.md singled out as having to be told apart in a hotbar.
"""

from __future__ import annotations

from vs_art import (AMBER, AMETHYST, COPPER, EMERALD, GOLD, IRON, LAPIS, LEATHER, OAK, PAPER, REDSTONE, SCREEN,
                    STONE, WOOL_WHITE, Sprite, disc_mask, ramp, rect_mask, shade)

# The ender pearl's teal, for the one part of a wireless terminal that says "wireless". Vanilla has no dye this
# colour, which is the point: it can only be the pearl.
PEARL = ramp("#0b3a33", "#16614f", "#248d74", "#3fb897", "#8ae8cc")


def chip() -> Sprite:
    """Storage Chip: an amethyst die on a dark carrier with gold legs, like a chip and not like a gem."""
    s = Sprite()
    for y in (6, 8, 10):
        s.px(3, y, GOLD[3])
        s.px(12, y, GOLD[2])
    shade(s, rect_mask(4, 4, 11, 12), IRON, 2, outline=0)
    shade(s, rect_mask(6, 6, 9, 10), AMETHYST, 3, outline=1)
    s.px(6, 6, AMETHYST[6])
    s.px(5, 5, GOLD[4])
    return s


def manual() -> Sprite:
    """Storage Manual: a copper-bound book with the link's amethyst eye on the cover.

    Copper rather than vanilla's leather brown so it is *this mod's* book at a glance, and the eye because the
    Storage Link is the first block the manual teaches.
    """
    s = Sprite()
    # Page edges show along the right and bottom, as on vanilla's book.
    s.rect(5, 3, 12, 13, PAPER[4])
    for y in range(4, 13, 2):
        s.hline(6, 12, y, PAPER[3])
    shade(s, rect_mask(3, 2, 11, 12), COPPER, 3, outline=0)
    s.vline(4, 3, 11, COPPER[2])
    for y in (4, 10):
        s.px(4, y, GOLD[4])
    shade(s, rect_mask(6, 5, 9, 8, chamfer=1), IRON, 4, outline=0)
    s.rect(7, 6, 8, 7, AMETHYST[4])
    s.px(7, 6, AMETHYST[6])
    s.px(10, 3, COPPER[5])
    s.outline(darken=0.4)
    return s


def tuner() -> Sprite:
    """Tuner — the cable wrench since round 4 (§4.16): an open-end iron wrench with an amethyst tuning gem."""
    s = Sprite()
    for i in range(0, 7):
        x, y = 3 + i, 12 - i
        s.px(x, y, IRON[4])
        s.px(x + 1, y, IRON[3])
        s.px(x, y + 1, IRON[2])
    s.rect(2, 12, 3, 13, LEATHER[3])
    s.px(2, 12, LEATHER[4])
    s.px(3, 13, LEATHER[2])
    head = disc_mask(11.5, 4.5, 3.4)
    head -= disc_mask(12.5, 3.5, 1.6)
    head -= {(13, 1), (14, 2), (14, 1), (13, 2), (12, 2), (13, 3)}
    shade(s, head, IRON, 4, outline=None)
    s.px(7, 8, AMETHYST[4])
    s.px(8, 7, AMETHYST[5])
    s.px(7, 7, AMETHYST[6])
    s.outline(darken=0.35)
    return s


def paint_brush() -> Sprite:
    """Paint Brush (§8.3): oak handle, iron ferrule, bristles dipped in three dyes — it paints any colour."""
    s = Sprite()
    for i in range(0, 6):
        x, y = 2 + i, 13 - i
        s.px(x, y, OAK[4])
        s.px(x + 1, y, OAK[3])
        s.px(x, y - 1, OAK[4] if i else OAK[3])
    s.px(2, 13, OAK[2])
    s.rect(8, 6, 9, 7, IRON[4])
    s.px(8, 6, IRON[5])
    s.px(10, 7, IRON[3])
    s.px(8, 5, IRON[3])
    for x, y in ((10, 5), (11, 4), (10, 4), (11, 5), (9, 5), (10, 6)):
        s.px(x, y, WOOL_WHITE[3])
    s.px(12, 3, REDSTONE[4])
    s.px(11, 3, AMBER[4])
    s.px(12, 4, LAPIS[4])
    s.px(13, 2, REDSTONE[3])
    s.px(12, 2, AMBER[3])
    s.px(13, 3, LAPIS[3])
    s.outline(darken=0.4)
    return s


def config_card() -> Sprite:
    """Config Card (§4.12): a punched paper card with a lapis band and an amethyst memory chip."""
    s = Sprite()
    card = rect_mask(2, 4, 13, 12) - {(2, 4), (3, 4), (2, 5)}
    shade(s, card, PAPER, 4, outline=0)
    s.hline(4, 12, 5, LAPIS[3])
    s.px(4, 5, LAPIS[4])
    for x in (4, 6, 8):
        s.px(x, 8, PAPER[1])
    for x in (5, 7):
        s.px(x, 10, PAPER[1])
    shade(s, rect_mask(9, 7, 12, 10), AMETHYST, 3, outline=1)
    s.px(10, 8, AMETHYST[6])
    return s


def _handset(body, fill: int) -> Sprite:
    """The wireless terminal's handset, shared by both so they read as one family (see module docstring)."""
    s = Sprite()
    # The antenna first, so the body's outline closes over its foot. The pearl sits *on* the antenna: the first
    # draft floated it a pixel off the body, and at hotbar size a detached pixel reads as dirt, not as a part.
    s.vline(10, 1, 2, IRON[2])
    s.rect(10, 0, 11, 1, PEARL[3])
    s.px(10, 0, PEARL[4])
    s.px(11, 1, PEARL[1])
    shade(s, rect_mask(4, 3, 11, 15, chamfer=1), body, fill, outline=0)
    s.rect(5, 5, 10, 10, SCREEN[2])
    s.hline(5, 10, 5, SCREEN[1])
    s.vline(5, 5, 10, SCREEN[1])
    for x in (6, 9):
        s.rect(x, 12, x, 13, body[1])
    s.px(8, 13, body[1])
    return s


def wireless_terminal() -> Sprite:
    """Wireless Terminal (§4.12): an iron handset, the Storage Terminal's cyan list on its screen."""
    s = _handset(IRON, 4)
    for y, icon in ((6, GOLD[4]), (8, EMERALD[4])):
        s.px(6, y, icon)
        s.hline(8, 9, y, SCREEN[5])
    s.px(6, 10, AMETHYST[5])
    s.px(8, 10, SCREEN[5])
    return s


def wireless_crafting_terminal() -> Sprite:
    """Wireless Crafting Terminal: the same handset in oak, with the Crafting Terminal's amber grid.

    Oak body *and* amber screen, two differences where one would do, because this pair shares a hotbar and was
    a byte-for-byte copy of each other until this sprite existed (TEXTURES.md "knowingly wrong").
    """
    s = _handset(OAK, 3)
    for gy in (6, 8, 10):
        for gx in (6, 8):
            s.px(gx, gy, AMBER[3])
    s.px(10, 8, AMBER[5])
    s.px(8, 8, AMBER[5])
    return s


def backpack_terminal_upgrade() -> Sprite:
    """Backpack Terminal Upgrade (§9.1): a leather pouch — it goes in a backpack — carrying a terminal screen."""
    s = Sprite()
    shade(s, rect_mask(2, 4, 13, 14, chamfer=2), LEATHER, 3, outline=0)
    shade(s, rect_mask(2, 2, 13, 7, chamfer=2), LEATHER, 2, outline=0)
    s.rect(7, 6, 8, 8, GOLD[3])
    s.px(7, 6, GOLD[5])
    s.rect(5, 9, 10, 12, SCREEN[2])
    s.hline(5, 10, 9, SCREEN[1])
    s.hline(6, 9, 10, SCREEN[5])
    s.hline(6, 8, 11, SCREEN[5])
    return s


# -- the five crafting upgrades ---------------------------------------------------------------------------------

# Glyphs for the upgrade card's 6x6 window. One idea per glyph, drawn in the colour vanilla already uses for it:
# amber for crafting, lapis for choice, redstone for speed, oak for crates, stone and fire for a furnace.
_GLYPHS = {
    # A recipe tree: one result over two ingredients — the tree the Sub-recipe Upgrade lets the planner walk. A
    # third level was drawn first and at six pixels it stopped being a tree and became a scribble.
    "sub_recipe_upgrade": ([
        "..AA..",
        "..AA..",
        ".l..l.",
        "l....l",
        "BB..BB",
        "BB..BB",
    ], {"A": AMBER[5], "B": AMBER[3], "l": PAPER[3]}),
    # Two arrows passing each other: one path swapped for another.
    "substitution_upgrade": ([
        "...h..",
        "hhhhh.",
        "...h..",
        "..L...",
        ".LLLLL",
        "..L...",
    ], {"h": LAPIS[5], "L": LAPIS[4]}),
    # Fast-forward.
    "speed_upgrade": ([
        "R..R..",
        "rR.rR.",
        ".rR.rR",
        ".rR.rR",
        "rR.rR.",
        "R..R..",
    ], {"R": REDSTONE[5], "r": REDSTONE[3]}),
    # A chest with a gold latch: more held per job. Three stacked crates were the first draft and six pixels made
    # them one brown blob.
    "bulk_upgrade": ([
        ".oooo.",
        "OooooO",
        "OGGGGO",
        "OoooqO",
        "OooooO",
        ".OOOO.",
    ], {"o": OAK[4], "O": OAK[2], "G": GOLD[4], "q": OAK[3]}),
    # A furnace: the workstation the Workstation Upgrade most often reaches for (§4.10).
    "workstation_upgrade": ([
        "SSSSSS",
        "Sssss.",
        "S....s",
        "SfFFfs",
        "Sffffs",
        "ssssss",
    ], {"S": STONE[5], "s": STONE[3], ".": None, "f": AMBER[3], "F": AMBER[5]}),
}


def upgrade(name: str) -> Sprite:
    """A crafting upgrade: an iron card with gold contacts and a dark window holding the upgrade's glyph."""
    s = Sprite()
    shade(s, rect_mask(3, 2, 12, 12, chamfer=1), IRON, 3, outline=0)
    for x in range(4, 12):
        s.px(x, 13, GOLD[3] if x % 2 == 0 else GOLD[1])
    s.hline(4, 11, 13, GOLD[3])
    for x in range(5, 11, 2):
        s.px(x, 13, GOLD[1])
    s.hline(4, 11, 14, GOLD[0])
    shade(s, rect_mask(4, 3, 11, 10), IRON, 1, outline=0, raised=False)
    rows, key = _GLYPHS[name]
    for dy, row in enumerate(rows):
        for dx, ch in enumerate(row):
            colour = key.get(ch)
            if colour is not None:
                s.px(5 + dx, 4 + dy, colour)
    return s


ITEMS = {
    "storage_chip": chip,
    "storage_manual": manual,
    "tuner": tuner,
    "paint_brush": paint_brush,
    "config_card": config_card,
    "wireless_terminal": wireless_terminal,
    "wireless_crafting_terminal": wireless_crafting_terminal,
    "backpack_terminal_upgrade": backpack_terminal_upgrade,
    **{name: (lambda n=name: upgrade(n)) for name in _GLYPHS},
}


def main() -> None:
    for name, draw in ITEMS.items():
        draw().save(f"item/{name}.png")
    print(f"wrote {len(ITEMS)} items")


if __name__ == "__main__":
    main()
