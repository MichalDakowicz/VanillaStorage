"""Draw block role marks at 16x16 over the shared base coat.

    python tools/generate_overlays.py

The marks use open silhouettes and a small material palette. Most pixels remain transparent, so
the base coat and any dye remain visible. The six cable roles keep a readable mark in pixels 5..10, and the
five cable forms with a role also get a band of their colour beside each collar (``block/cable/band/*.png``).
"""

from __future__ import annotations

from vs_art import (
    AMBER, AMETHYST, BEACON, DEEPSLATE, EMERALD, GOLD, IRON, LAPIS,
    LEATHER, OAK, OBSIDIAN, REDSTONE, SCREEN, SCULK, SPRUCE, STONE,
    Sprite, disc_mask, rect_mask, shade,
)


def terminal() -> Sprite:
    """Storage Terminal: teal list and a separate search strip."""
    s = Sprite()
    shade(s, rect_mask(2, 2, 13, 13, chamfer=1), IRON, 3, outline=0)
    s.rect(4, 4, 11, 10, SCREEN[1])
    s.hline(4, 11, 4, SCREEN[0])
    for y, color in ((6, GOLD[4]), (8, EMERALD[4]), (10, AMETHYST[5])):
        s.px(5, y, color)
        s.hline(7, 10, y, SCREEN[6])
    s.hline(5, 10, 12, IRON[1])
    s.px(10, 12, BEACON[4])
    return s


def crafting() -> Sprite:
    """Crafting Terminal: warm grid and separate result slot."""
    s = Sprite()
    shade(s, rect_mask(2, 2, 13, 13, chamfer=1), OAK, 3, outline=0)
    s.rect(4, 4, 10, 10, OAK[0])
    for y in (5, 7, 9):
        for x in (5, 7, 9):
            s.px(x, y, AMBER[5] if (x, y) == (7, 7) else AMBER[3])
    s.px(11, 7, GOLD[5])
    s.px(11, 8, GOLD[2])
    s.hline(5, 10, 12, OAK[1])
    return s


def bench() -> Sprite:
    """Artisan Bench: hammer and amethyst workpiece."""
    s = Sprite()
    s.rect(3, 11, 12, 12, IRON[1])
    s.hline(4, 11, 10, IRON[5])
    s.rect(5, 3, 10, 4, IRON[2])
    s.hline(6, 9, 3, IRON[6])
    s.line(8, 5, 6, 9, OAK[2])
    s.px(7, 6, OAK[4])
    s.rect(9, 7, 10, 8, AMETHYST[4])
    s.px(9, 7, AMETHYST[6])
    return s


def salvage() -> Sprite:
    """Salvage Bench: split gear above a collection tray."""
    s = Sprite()
    shade(s, disc_mask(8, 7, 4.7), STONE, 3, outline=0)
    s.line(6, 4, 9, 9, STONE[0])
    s.line(10, 5, 7, 9, STONE[0])
    s.px(5, 4, STONE[6])
    s.px(11, 3, AMBER[5])
    s.px(12, 5, REDSTONE[4])
    s.hline(4, 11, 11, SPRUCE[3])
    s.hline(5, 10, 12, SPRUCE[1])
    s.px(6, 13, GOLD[4])
    s.px(9, 13, IRON[5])
    return s


def rack() -> Sprite:
    """Armory Rack: breastplate and one upright blade."""
    s = Sprite()
    s.hline(4, 11, 4, IRON[4])
    s.px(4, 5, IRON[5])
    s.px(11, 5, IRON[5])
    s.vline(3, 5, 11, IRON[2])
    s.vline(12, 5, 11, IRON[2])
    shade(s, rect_mask(5, 6, 10, 12, chamfer=1), IRON, 3, outline=1)
    s.vline(8, 2, 9, IRON[6])
    s.hline(6, 10, 9, GOLD[3])
    s.vline(8, 10, 13, LEATHER[2])
    return s


def _port(color, inward: bool, stocked: bool = False) -> Sprite:
    """Three IO roles share a small iron socket; colored arrows carry identity."""
    s = Sprite()
    shade(s, rect_mask(3, 3, 12, 12, chamfer=2), IRON, 3, outline=0)
    s.rect(5, 5, 10, 10, IRON[0])
    if stocked:
        s.hline(6, 9, 7, LAPIS[5])
        s.hline(6, 9, 8, LAPIS[3])
        s.px(7, 9, LAPIS[4])
        s.px(8, 9, LAPIS[4])
    else:
        s.rect(7, 7, 8, 8, color[5])
    # Every stroke mirrors across x=7.5 and y=7.5. A single center at pixel 8 made the colored
    # marks lean right and down inside a mathematically centered iron frame.
    outer, inner = (color[3], color[5]) if inward else (color[5], color[3])
    s.hline(7, 8, 4, outer)
    s.hline(7, 8, 5, inner)
    s.hline(7, 8, 10, inner)
    s.hline(7, 8, 11, outer)
    s.vline(4, 7, 8, outer)
    s.vline(5, 7, 8, inner)
    s.vline(10, 7, 8, inner)
    s.vline(11, 7, 8, outer)
    return s


def import_() -> Sprite:
    return _port(EMERALD, True)


def export() -> Sprite:
    return _port(AMBER, False)


def stock() -> Sprite:
    return _port(LAPIS, False, True)


def monitor() -> Sprite:
    """Opaque bezel: dynamic count and item render over quiet glass."""
    s = Sprite(fill=IRON[0])
    shade(s, rect_mask(1, 1, 14, 14), IRON, 3, outline=1)
    s.rect(3, 3, 12, 12, SCREEN[1])
    s.hline(4, 11, 3, SCREEN[3])
    s.vline(3, 4, 11, SCREEN[0])
    s.px(11, 4, SCREEN[6])
    s.px(12, 5, SCREEN[4])
    s.hline(5, 10, 13, IRON[5])
    return s


def link() -> Sprite:
    """Storage Link: paired iron chain eyes with purple junction."""
    s = Sprite()
    shade(s, rect_mask(3, 5, 8, 10, chamfer=2), IRON, 3, outline=0)
    shade(s, rect_mask(7, 5, 12, 10, chamfer=2), IRON, 3, outline=0)
    s.rect(5, 7, 10, 8, AMETHYST[2])
    s.rect(7, 7, 8, 8, AMETHYST[5])
    s.px(7, 7, AMETHYST[6])
    return s


def hub() -> Sprite:
    """Network Hub: compass rose marks unique network center."""
    s = Sprite()
    shade(s, disc_mask(8, 8, 5.5), GOLD, 3, outline=0)
    for x in (7, 8):
        s.px(x, 2, GOLD[5])
        s.px(x, 13, GOLD[5])
    for y in (7, 8):
        s.px(2, y, GOLD[5])
        s.px(13, y, GOLD[5])
    shade(s, disc_mask(8, 8, 2.6), AMETHYST, 4, outline=2)
    s.rect(7, 7, 8, 8, AMETHYST[6])
    return s


def tool_link() -> Sprite:
    """Tool Link: small brass socket and open copper field, no gray back plate."""
    s = Sprite()
    for x, y in ((4, 4), (11, 4), (4, 11), (11, 11)):
        s.px(x, y, GOLD[3])
    s.frame(5, 5, 10, 10, GOLD[1])
    s.hline(6, 9, 5, GOLD[4])
    s.vline(5, 6, 9, GOLD[3])
    s.rect(7, 7, 8, 8, OBSIDIAN[2])
    s.px(7, 7, GOLD[5])
    return s


def resonator() -> Sprite:
    """Resonator: open wave arcs around amethyst center."""
    s = Sprite()
    s.ring(8, 8, 6.0, 5.1, AMETHYST[2])
    s.ring(8, 8, 4.1, 3.1, AMETHYST[4])
    s.rect(7, 7, 8, 8, AMETHYST[6])
    s.px(5, 3, AMETHYST[5])
    s.px(11, 12, AMETHYST[3])
    return s


def uplink() -> Sprite:
    """Beacon Uplink: beam emerging from obsidian cradle."""
    s = Sprite()
    shade(s, rect_mask(3, 9, 12, 12, chamfer=1), OBSIDIAN, 3, outline=0)
    s.vline(7, 3, 9, BEACON[3])
    s.vline(8, 2, 9, BEACON[5])
    s.px(7, 2, BEACON[4])
    s.px(8, 1, BEACON[4])
    s.px(5, 5, BEACON[2])
    s.px(10, 4, BEACON[2])
    s.rect(6, 9, 9, 10, BEACON[3])
    return s


def anchor() -> Sprite:
    """Echo Anchor: sculk eye in a round deepslate setting, with no square corners."""
    s = Sprite()
    shade(s, disc_mask(8, 8, 5.4), DEEPSLATE, 3, outline=0)
    shade(s, disc_mask(8, 8, 4.4), SCULK, 2, outline=0)
    s.hline(5, 10, 7, SCULK[5])
    s.hline(5, 10, 8, SCULK[6])
    s.rect(7, 7, 8, 8, SCULK[0])
    s.px(7, 7, SCULK[7])
    return s


OVERLAYS = {
    "terminal": terminal,
    "crafting": crafting,
    "bench": bench,
    "salvage": salvage,
    "rack": rack,
    "import": import_,
    "export": export,
    "stock": stock,
    "monitor": monitor,
    "link": link,
    "hub": hub,
    "tool_link": tool_link,
    "resonator": resonator,
    "uplink": uplink,
    "anchor": anchor,
}


# §4.16 — the colour band a cable with a role wears on its arm, just inside the collar, where the arm meets a block.
# The role marks above sit on the cable's core, and on an automation cable the core's front is exactly the face its
# own arm to the container covers, so the mark was hidden on every working Import, Export and Stock Cable. The band
# is the user's fix: the pipe's type "on the 2 last pixels on the arm, not the raised edge". One colour per role,
# taken from the mark it stands in for, so a band and its block form's overlay read as the same thing.
CABLE_BANDS = {
    "link": AMETHYST,
    "tool_link": GOLD,
    "import": EMERALD,
    "export": AMBER,
    "stock": LAPIS,
}


def cable_band(material) -> Sprite:
    """A role's band, laid out for position-derived sampling like the collar (generate_base_coat.py).

    A band runs from 12.75 to 14.75 along its arm, so its faces see texels 1.25..3.25 in from the sprite's edge:
    three-quarters of texel 1 against the collar, then texel 2, then a quarter of texel 3. Texel 1 is a step darker —
    the band tucked under the rim — and everything else is the role's colour. Nothing finer is drawn, because the
    band is not on the texel grid and a pattern inside it would come out as slivers.
    """
    s = Sprite(fill=material[3])
    s.frame(1, 1, 14, 14, material[2])
    return s


def main() -> None:
    for role, draw in OVERLAYS.items():
        draw().save(f"block/overlay/{role}.png")
    for role, material in CABLE_BANDS.items():
        cable_band(material).save(f"block/cable/band/{role}.png")
    print(f"wrote {len(OVERLAYS)} overlays and {len(CABLE_BANDS)} cable bands")


if __name__ == "__main__":
    main()
