"""Draw the sixteen role overlays: what each block *is*, over a base coat it does not control (OVERVIEW §8.1).

    python tools/generate_overlays.py

Writes ``block/overlay/<role>.png``. docs/TEXTURES.md §2.2 and §5 are the brief, and four of its rules shape every
function below:

* **The overlay is the block's identity.** Four blocks you stand at share a base coat exactly, so they are told
  apart by silhouette and dominant colour at eight blocks, never by a detail: the terminal is an *iron square with a
  cyan screen*, the crafting terminal an *oak square with an amber grid*, the Artisan Bench an *iron cog*, the
  Salvage Bench a *grindstone in a wooden frame*. The table at the bottom of this file is that list.
* **Leave the frame showing.** Most plates stop at pixel 2 or 3 from the edge, so on a lone block the base coat's
  lip is visible all round and in a joined wall there are four to six pixels of field between two devices. That
  is what makes a facade or a dye change *visible* on a decorated block.
* **Every plate carries its own dark outline.** An overlay carries no tint index, so it sits unchanged on a copper
  base, a black-dyed one and an oak-plank facade alike; a one-pixel outline in the plate's own darkest shade is the
  only thing that separates it from all of those at once.
* **The cable forms see only the middle.** A cable's core is pixels 5 to 10 and its faces sample the overlay there
  (TEXTURES.md §2.3, ``vs_cable_faced*.json``), so the link, tool link and the three nodes put their identity in
  that 6x6 — a node's arrow colour, a socket's pins — and decorate outwards from it.
"""

from __future__ import annotations

import math

from vs_art import (AMBER, AMETHYST, BEACON, CLEAR, DEEPSLATE, EMERALD, GOLD, IRON, LAPIS, LEATHER, OAK,
                    OBSIDIAN, REDSTONE, SCREEN, SCULK, SPRUCE, STONE, Sprite, disc_mask, rect_mask, shade)


# -- shared parts -----------------------------------------------------------------------------------------------

def screen(s: Sprite, x0: int, y0: int, x1: int, y1: int) -> None:
    """A dark display set into a plate: sunken, so its shadow falls on the top and left rows of the glass."""
    s.rect(x0, y0, x1, y1, SCREEN[2])
    s.hline(x0, x1, y0, SCREEN[1])
    s.vline(x0, y0, y1, SCREEN[1])
    s.px(x0, y0, SCREEN[0])


def terminal_body(material, fill: int) -> Sprite:
    """The shared housing of both terminals: a chamfered plate, a screen, a row of keys under it.

    The two terminals differ in housing material and in what the screen shows, and in nothing else. Sharing the
    rest is deliberate: they are one family, and a player who knows one should recognise the other as its sibling.
    """
    s = Sprite()
    shade(s, rect_mask(2, 2, 13, 13, chamfer=1), material, fill, outline=0)
    screen(s, 4, 4, 11, 10)
    # Keys under the screen: three dark slots and a status light. A plate with only a screen on it read as a
    # picture frame in the first draft; the keys are what make it a thing you operate.
    for x in (5, 7, 9):
        s.px(x, 12, material[1])
    return s


# -- the four blocks you stand at -------------------------------------------------------------------------------

def terminal() -> Sprite:
    """Storage Terminal (§4.4): an iron housing and a list of items on a cyan screen."""
    s = terminal_body(IRON, 4)
    # Three result rows, each an item swatch and a name. Rows rather than a grid, because a grid is what the
    # crafting terminal shows, and the two have to be told apart from across a room.
    for y, icon, length in ((5, GOLD[4], 4), (7, EMERALD[4], 3), (9, AMETHYST[5], 4)):
        s.px(5, y, icon)
        s.hline(7, 6 + length, y, SCREEN[5])
    s.px(11, 12, EMERALD[4])
    return s


def crafting() -> Sprite:
    """Crafting Terminal (§4.5): an oak housing — it is the crafting table's cousin — and an amber 3x3 grid."""
    s = terminal_body(OAK, 3)
    for gy in (5, 7, 9):
        for gx in (5, 7, 9):
            s.px(gx, gy, AMBER[3])
    s.px(7, 7, AMBER[5])
    # The result slot, one step to the right of the grid, brighter than any cell of it.
    s.px(11, 7, AMBER[5])
    s.px(11, 12, AMBER[4])
    return s


# A twelve-pixel cog, drawn rather than computed. Supersampled polar maths was tried twice and at this size it
# cannot win: eight teeth two pixels wide are either all outline (and read as a spiked sun) or uneven between the
# axis and diagonal teeth. Axis teeth four wide, diagonal teeth two by two, a one-pixel gap between every pair.
_GEAR = [
    "....####....",
    ".##.####.##.",
    ".##########.",
    "..########..",
    "############",
    "############",
    "############",
    "############",
    "..########..",
    ".##########.",
    ".##.####.##.",
    "....####....",
]


def bench() -> Sprite:
    """Artisan Bench (§4.6): an iron cog with a gold hub and the planner's amethyst in it.

    A cog because the bench is the one block that *makes* things on its own, and a cog is the shape that says
    "machine" at any distance without the mod having machines (§1). It is the only toothed silhouette in the set.
    """
    s = Sprite()
    gear = {(2 + x, 2 + y) for y, row in enumerate(_GEAR) for x, ch in enumerate(row) if ch == "#"}
    shade(s, gear, IRON, 4, outline=0)
    shade(s, disc_mask(8, 8, 2.7), GOLD, 3, outline=1)
    s.rect(7, 7, 8, 8, AMETHYST[4])
    s.px(7, 7, AMETHYST[6])
    s.px(8, 8, AMETHYST[2])
    return s


def salvage() -> Sprite:
    """Salvage Bench (§4.14): a grindstone in a wooden frame, throwing sparks.

    It is the grindstone's cousin and should look it — stone wheel, dark wood legs — and the sparks are what say
    something is being taken apart rather than merely stored. Round like the bench's cog, but grey stone in brown
    wood against bright iron, and with no teeth.
    """
    s = Sprite()
    # The axle runs behind the wheel into both legs, so the frame reads as holding the wheel up.
    s.rect(3, 8, 12, 9, SPRUCE[1])
    for x0 in (2, 11):
        shade(s, rect_mask(x0, 5, x0 + 2, 13, chamfer=1), SPRUCE, 3, outline=0)
    shade(s, disc_mask(8, 8.5, 5.0), STONE, 4, outline=1, rim=2)
    # The dressing groove on the stone's face, and the one bright arc a lit wheel shows: what separates "a wheel"
    # from "a grey disc" at this size.
    s.ring(8, 8.5, 3.3, 2.4, STONE[3])
    for x, y in ((5, 5), (6, 4), (4, 6), (7, 4)):
        s.px(x, y, STONE[6])
    shade(s, disc_mask(8, 8.5, 1.6), SPRUCE, 2, outline=0)
    s.px(7, 8, IRON[4])
    for x, y, c in ((12, 4, AMBER[5]), (13, 2, AMBER[4]), (11, 2, REDSTONE[4]), (14, 4, AMBER[3]), (13, 6, AMBER[4])):
        s.px(x, y, c)
    return s


# -- furniture ----------------------------------------------------------------------------------------------------

def rack() -> Sprite:
    """Armory Rack (§4.13): two crossed swords — the one diagonal silhouette in the set, and an armoury's sign.

    The first draft put an oak shield over the crossing, vanilla-heraldry style, and at sixteen pixels the shield
    swallowed both blades: what was left read as a lute. The second outlined the swords with the generic outline
    pass, which on a 45-degree line is a staircase of dark pixels on both sides — the grips turned to chain. So the
    blades carry their own shading across their width, ridge in the middle, and only the lower edge is dark.
    """
    s = Sprite()
    for mirror in (True, False):
        def m(x: int) -> int:
            return 15 - x if mirror else x
        s.px(m(1), 1, IRON[6])
        for i in range(2, 9):
            s.px(m(i + 1), i, IRON[4])
            s.px(m(i), i, IRON[6] if i < 4 else IRON[5])
            s.px(m(i), i + 1, IRON[2])
        s.px(m(1), 2, IRON[1])
        s.px(m(2), 1, IRON[4])
        # The crossguard: perpendicular to the blade and two pixels thick, so it reads as metal and not as a line.
        # Steel guard and a dark leather grip: the rack's base is oak planks (generate_base_coat.wood_base), and
        # the first draft's gold guard and oak grip sat on oak at almost the same brightness and vanished.
        for x, y in ((12, 7), (11, 8), (8, 11), (7, 12)):
            s.px(m(x), y, IRON[2])
        for x, y in ((11, 7), (10, 8), (8, 10), (7, 11)):
            s.px(m(x), y, IRON[4])
        s.px(m(9), 9, IRON[5])
        s.px(m(10), 10, LEATHER[2])
        s.px(m(11), 11, LEATHER[1])
        s.px(m(11), 10, LEATHER[3])
        s.px(m(12), 12, GOLD[4])
        s.px(m(13), 13, GOLD[2])
    return s


def dock() -> Sprite:
    """Backpack Dock (§4.9): a stitched leather backing with two brass hooks.

    The pack itself is rendered in front of this plate (BackpackDockRenderer), so the overlay's job is to be the
    wall the pack hangs against — quiet, leather, obviously a place for a bag — and to not compete with the bag.
    """
    s = Sprite()
    shade(s, rect_mask(3, 3, 12, 13, chamfer=1), LEATHER, 3, outline=0)
    for x in range(5, 11, 2):
        s.px(x, 5, LEATHER[5])
        s.px(x + 1, 11, LEATHER[5])
    for y in range(6, 11, 2):
        s.px(5, y, LEATHER[5])
        s.px(10, y + 1, LEATHER[5])
    for x in (5, 10):
        s.px(x, 2, GOLD[2])
        s.px(x, 3, GOLD[4])
        s.px(x, 4, GOLD[3])
    return s


# -- automation nodes ---------------------------------------------------------------------------------------------

def _node(colour, inward: bool, level: bool = False) -> Sprite:
    """An iron port with a dark mouth; a solid triangle on each side says which way items move.

    **Radially symmetric on purpose.** A node's front is seen from all six directions, including straight down,
    and turned by the blockstate rather than drawn per facing; an arrow pointing "up" on a node facing up would
    point at nothing. Four triangles pointing inward (import) or outward (export, stock) mean the same thing in
    every rotation. Chevrons were tried first and at two pixels deep they read as a dashed ring, not as arrows.

    The mouth's middle carries the colour, which is all a 6x6 cable core shows (``vs_cable_faced.json``).
    """
    s = Sprite()
    shade(s, rect_mask(2, 2, 13, 13, chamfer=2), IRON, 4, outline=0)
    mouth = disc_mask(8, 8, 3.6)
    shade(s, mouth, IRON, 1, outline=0, raised=False)
    if level:
        # A Stock Node pushes up to a line and stops (§4.7): its mouth is filled to a level, like a gauge. The
        # first draft drew the line as a bar across the mouth and, with the centre dot above it, it was a face.
        for x, y in mouth:
            if y >= 8 and s.get(x, y) != IRON[0]:
                s.px(x, y, colour[2] if y > 8 else colour[3])
    s.rect(7, 7, 8, 8, colour[3])
    s.px(7, 7, colour[5])
    wide, narrow = [(6, 3), (7, 3), (8, 3), (9, 3)], [(7, 4), (8, 4)]
    if not inward:
        wide, narrow = [(6, 4), (7, 4), (8, 4), (9, 4)], [(7, 3), (8, 3)]
    for ax, ay in wide + narrow:
        for rx, ry in ((ax, ay), (15 - ay, ax), (15 - ax, 15 - ay), (ay, 15 - ax)):
            s.px(rx, ry, colour[4])
    return s


def import_() -> Sprite:
    """Import Node (§4.7): green, chevrons pointing in."""
    return _node(EMERALD, inward=True)


def export() -> Sprite:
    """Export Node (§4.7): amber, chevrons pointing out."""
    return _node(AMBER, inward=False)


def stock() -> Sprite:
    """Stock Node (§4.7): lapis, pointing out like export, with its mouth filled to a level."""
    return _node(LAPIS, inward=False, level=True)


# -- the monitor --------------------------------------------------------------------------------------------------

def monitor() -> Sprite:
    """Storage Monitor (§4.8): a dark readout, **fully opaque**, with a quiet centre.

    The monitor is the one template whose front face carries the overlay *instead of* the base coat
    (``vs_monitor.json``: the north face is ``#overlay`` alone), so a transparent pixel here is a hole in the
    block. Its outer pixel ring is hidden behind the one-pixel base-coat bars the model puts in front, and the
    count and item are drawn over the middle every frame (StorageMonitorRenderer) — so everything interesting is
    in the bezel, and the glass is two shades and a corner glint.
    """
    s = Sprite(fill=IRON[1])
    shade(s, rect_mask(1, 1, 14, 14), IRON, 3, outline=1)
    s.rect(3, 3, 12, 12, SCREEN[1])
    s.hline(3, 12, 3, SCREEN[0])
    s.vline(3, 3, 12, SCREEN[0])
    s.px(11, 4, SCREEN[3])
    s.px(12, 4, SCREEN[3])
    s.px(12, 5, SCREEN[3])
    return s


# -- the six blocks with no front ---------------------------------------------------------------------------------

def link() -> Sprite:
    """Storage Link (§4.2), and the Link Cable's core: a small iron coupling with an amethyst eye.

    The quietest overlay in the set, because a link is placed against every chest it claims and a wall of them
    should still read as storage. Iron rather than copper: the undyed base coat is copper now, and a copper boss
    on a copper panel is invisible.
    """
    s = Sprite()
    shade(s, rect_mask(4, 4, 11, 11, chamfer=2), IRON, 4, outline=0)
    shade(s, rect_mask(6, 6, 9, 9, chamfer=1), AMETHYST, 3, outline=1)
    s.px(7, 7, AMETHYST[6])
    return s


def hub() -> Sprite:
    """Network Hub (§4.1): gold-rimmed obsidian with an amethyst star — the one block there is one of."""
    s = Sprite()
    shade(s, rect_mask(2, 2, 13, 13, chamfer=3), GOLD, 3, outline=0)
    shade(s, rect_mask(4, 4, 11, 11, chamfer=2), OBSIDIAN, 2, outline=0, raised=False)
    star = rect_mask(7, 4, 8, 11) | rect_mask(4, 7, 11, 8) | rect_mask(6, 6, 9, 9)
    shade(s, star, AMETHYST, 4, outline=None)
    s.rect(7, 7, 8, 8, AMETHYST[6])
    s.px(8, 8, AMETHYST[5])
    return s


def tool_link() -> Sprite:
    """Tool Link (§4.10), and the Tool Cable's core: a socket a workstation plugs into, set straight into the panel.

    No plate behind it. The first draft mounted the socket on a ten-pixel iron plate, and since an overlay is never
    tinted that plate stayed grey on every dye — the user's words were that the background did not catch the
    colour. Now the only untinted parts are the socket itself and four rivets, so a dyed Tool Link is that dye
    across its whole face, like a trim with a socket in it.
    """
    s = Sprite()
    # Rivets where the plate's corners were, each a lit head over a one-pixel shadow: they are what make the socket
    # read as fitted to the block rather than painted on it.
    for x, y in ((4, 4), (11, 4), (4, 11), (11, 11)):
        s.px(x, y, IRON[5])
        s.px(x + 1, y + 1, IRON[1])
    shade(s, rect_mask(5, 5, 10, 10, chamfer=1), IRON, 1, outline=0, raised=False)
    # One brass pin in a collar, like a coaxial plug. Two pins side by side were the first draft, and a dark
    # square with two bright dots in it is a face before it is a socket.
    s.frame(6, 6, 9, 9, IRON[2])
    s.rect(7, 7, 8, 8, GOLD[3])
    s.px(7, 7, GOLD[5])
    return s


def resonator() -> Sprite:
    """Resonator (§4.11): concentric amethyst rings — a radius, drawn as a radius."""
    s = Sprite()
    shade(s, disc_mask(8, 8, 6.3), AMETHYST, 2, outline=0)
    s.ring(8, 8, 5.0, 4.0, AMETHYST[4])
    s.ring(8, 8, 3.0, 2.2, AMETHYST[3])
    s.rect(7, 7, 8, 8, AMETHYST[5])
    s.px(7, 7, AMETHYST[6])
    return s


def uplink() -> Sprite:
    """Beacon Uplink (§4.11): an obsidian plate holding a beacon crystal, its beam shown as four rays.

    The beam is drawn as a cross rather than as one vertical shaft because the overlay is on all six faces: a shaft
    running "up" the top face would run towards the horizon.
    """
    s = Sprite()
    shade(s, rect_mask(2, 2, 13, 13, chamfer=1), OBSIDIAN, 3, outline=0)
    for i in range(3, 13):
        if i in (7, 8):
            continue
        s.px(i, 7, BEACON[2])
        s.px(i, 8, BEACON[1])
        s.px(7, i, BEACON[2])
        s.px(8, i, BEACON[1])
    s.diamond(8, 8, 3, BEACON[0])
    s.diamond(8, 8, 2, BEACON[3])
    s.rect(7, 7, 8, 8, BEACON[5])
    s.px(7, 7, (255, 255, 255, 255))
    for x, y in ((6, 7), (7, 6)):
        s.px(x, y, BEACON[4])
    return s


def anchor() -> Sprite:
    """Echo Anchor (§4.11): a sculk eye set in reinforced deepslate.

    The one block made of something you cannot farm, so it borrows the Deep Dark's two colours outright.
    """
    s = Sprite()
    shade(s, rect_mask(2, 2, 13, 13, chamfer=1), DEEPSLATE, 3, outline=0)
    for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)):
        s.px(x, y, IRON[3])
    eye = set()
    for y in range(4, 12):
        half = [1, 3, 4, 5, 5, 4, 3, 1][y - 4]
        for x in range(8 - half, 8 + half):
            eye.add((x, y))
    shade(s, eye, SCULK, 2, outline=0)
    s.disc(8, 8, 2.1, SCULK[5])
    s.rect(7, 7, 8, 8, SCULK[7])
    s.px(8, 8, SCULK[6])
    for x, y in ((4, 11), (11, 4), (5, 12), (12, 10)):
        s.px(x, y, SCULK[4])
    return s


# Role -> (drawing, what it must be told apart from at a distance). The second column is the design brief in one
# line, kept next to the code so the next person redrawing one knows what it is competing with.
OVERLAYS = {
    "terminal": (terminal, "iron square, cyan list  vs  crafting's oak and amber grid"),
    "crafting": (crafting, "oak square, amber grid  vs  terminal's iron and cyan list"),
    "bench": (bench, "iron cog: the only toothed silhouette"),
    "salvage": (salvage, "stone wheel in brown legs, sparks  vs  bench's iron cog"),
    "rack": (rack, "crossed swords and shield: the only diagonal silhouette"),
    "dock": (dock, "leather, hooks; must not compete with the rendered pack"),
    "import": (import_, "green, inward chevrons"),
    "export": (export, "amber, outward chevrons"),
    "stock": (stock, "lapis, outward chevrons, level bar"),
    "monitor": (monitor, "opaque, quiet centre"),
    "link": (link, "small and quiet: there are many"),
    "hub": (hub, "gold and a star: there is one"),
    "tool_link": (tool_link, "socket with pins"),
    "resonator": (resonator, "round amethyst rings"),
    "uplink": (uplink, "obsidian, beacon crystal and rays"),
    "anchor": (anchor, "deepslate and a sculk eye"),
}


def main() -> None:
    for role, (draw, _) in OVERLAYS.items():
        draw().save(f"block/overlay/{role}.png")
    print(f"wrote {len(OVERLAYS)} overlays")


if __name__ == "__main__":
    main()
