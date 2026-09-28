"""Draw the base coat: the five tiles of OVERVIEW §8.6, as one set.

    python tools/generate_base_coat.py

Writes ``block/base.png`` and ``block/base/{interior,column,row,corner}.png``, and — from the same field and palette —
the copper building tiles, the rack rim and the cable's two parts (``block/cable/{port,collar}.png``, §4.16).

**The five tiles are cut from one picture, not drawn five times.** docs/TEXTURES.md §5 is blunt about the risk: the
tiles only read as one surface if the frame's inner profile is identical in all of them, and the inside corner is
the pixel that betrays a set drawn separately — a notch or a spur at every inside corner in a base. So nothing
here draws "a tile". It lays out a small arrangement of blocks — one alone, a run of three, a column of three, a
three-by-three, a plus — renders the frame of that *whole region* from one rule, and crops the middle block out.
A quadrant of any tile is then, by construction, the same pixels the neighbouring quadrant's tile expects to meet.

**The frame rule is a Chebyshev distance to the outside of the region**, measured from each pixel centre to the
nearest outside pixel square. For a region made of axis-aligned blocks that distance *is* the straight skeleton:
straight runs get a uniform band, outside corners come out square, and inside corners get a mitre from the notch
into the band — the same mitre a joiner cuts. Which axis the nearest outside lies along gives the band's
direction, and the direction against a top-left light gives its shade. The alternative was per-edge rules with
four corner cases per tile, which is the set of special cases the old PowerShell deriver could not be taught.

**The field is a function on the torus**, so it tiles with period 16 in both axes and a wall of interiors has no
seam at all. The reference the user chose (docs/TEXTURES.md names it) is a 45-degree brushed field, and its one
flaw — the user's word was the *strike* — is a single dark diagonal band per block. At period 16 that band is the
first harmonic, and a wall of those repeats a dark stripe every block, which the eye reads as a grid. Here the
first harmonic is kept tiny and the brushing is carried by per-lane streak noise instead, so the field reads as a
material rather than as a pattern.

**Near-grey on purpose, although undyed blocks are copper** (§8.5): every look, undyed included, is a multiply
over this texture at render time — a dye's colour, or ``TrimColor.UNDYED_TINT`` — and a multiply only darkens, so
copper drawn in here would turn every dye muddy. The faint warm cast is the "hint of the material's hue"
TEXTURES.md asks for; it is what White dye shows, as pale steel.
"""

from __future__ import annotations

import math
import random

from vs_art import OAK, SPRUCE, Sprite, hexa

N = 16

# ---------------------------------------------------------------------------------------------------------------
# Palette. One ramp, dark to light, with a faint warm cast (red channel a few steps above blue). Twelve steps carry a
# two-pixel bevel, a groove and a five-tone brushed field without any tone doing two jobs.
# ---------------------------------------------------------------------------------------------------------------
BASE = [
    hexa("#625e59"),  # 0  darkest: the shadowed corner of a groove
    hexa("#75716b"),  # 1  groove in shadow
    hexa("#88847e"),  # 2  lip in shadow, outer row
    hexa("#9a968f"),  # 3  lip in shadow, inner row
    hexa("#a4a09a"),  # 4  field, lowest
    hexa("#b0aca6"),  # 5  field
    hexa("#bdb9b3"),  # 6  field, mid
    hexa("#c8c4be"),  # 7  field
    hexa("#d3cfc9"),  # 8  field, highest
    hexa("#dcd9d3"),  # 9  lip lit, inner row; the lit groove
    hexa("#e8e6e1"),  # 10 lip lit, outer row
    hexa("#f3f1ed"),  # 11 glint: the corner of a lip that faces the light square-on
]

# The light comes from the top-left, as it does on every vanilla block. v grows downward in texture space, so
# "towards the light" is (-1, -1). BaseCoatTile's javadoc has the warning about getting this backwards.
LIGHT = (-1 / math.sqrt(2), -1 / math.sqrt(2))

# Frame profile, outermost pixel first: a one-pixel raised lip, then a one-pixel groove facing the other way, so
# the field reads as a panel set *into* the frame. Two pixels in all, at the user's request: the first cut had a
# two-pixel lip (three in all, like the reference) and on a sixteen-pixel face that is a heavy picture frame round
# a ten-pixel panel. Two leaves a twelve-pixel field, which is exactly the 2..13 plate most overlays sit on, and is
# still far inside the eight-pixel quadrant — no band reaches the middle of a face, which is the condition for
# §8.6's quadrant split being exact. The lip-shading below still names an "inner row"; with LIP = 1 it is unused,
# and kept so a wider lip is one constant away.
LIP = 1
GROOVE = 1
BAND = LIP + GROOVE


# ---------------------------------------------------------------------------------------------------------------
# The brushed field.
# ---------------------------------------------------------------------------------------------------------------

def _periodic_noise(seed: int, cycles: int) -> list[float]:
    """Smooth noise on a 16-pixel loop: a few random harmonics, so it has no seam where it wraps."""
    rng = random.Random(seed)
    terms = [(k, rng.uniform(0.4, 1.0) / k, rng.uniform(0, 2 * math.pi)) for k in range(1, cycles + 1)]
    values = [sum(a * math.cos(2 * math.pi * k * i / N + p) for k, a, p in terms) for i in range(N)]
    peak = max(abs(v) for v in values) or 1.0
    return [v / peak for v in values]


def _field_values(seed: int = 26) -> list[list[float]]:
    """Brushed-metal height, -1..1, for every pixel of the torus.

    Strokes run along the "/" diagonal: a stroke is the set of pixels with the same (x + y) mod 16, which on a
    16x16 torus is a closed loop of sixteen pixels — so anything defined per stroke and periodic along it tiles
    with no seam, across a block edge or a quadrant edge alike. Four contributions:

    * **Across the strokes, a gentle sheen** made mostly of the second and third harmonics. The first harmonic —
      one light band and one dark band per block, the reference's "strike" — is held to a fifth of the second.
      It is the one component a wall repeats at exactly the block pitch, so it is the one that turns a wall
      into a grid; the higher harmonics repeat two or three times per block and read as texture instead.
    * **Along each stroke, its own slow brightness curve** (one cycle per loop), so a stroke fades in and out
      along its length instead of being a ruled line.
    * **A per-stroke offset, softened with its neighbours**, so strokes come in soft bundles of two or three.
      Without the softening every stroke disagrees with both neighbours and the field turns to pinstripe; with
      too much it collapses back into bands. 0.6 of each neighbour was chosen by eye from six candidates.
    * A trace of per-pixel grain, so no quantised patch is perfectly flat.
    """
    rng = random.Random(seed)
    sheen_terms = [(1, 0.10), (2, 0.50), (3, 0.30)]
    sheen_phase = {k: rng.uniform(0, 2 * math.pi) for k, _ in sheen_terms}
    strokes = [_periodic_noise(seed * 101 + s, 1) for s in range(N)]
    stroke_gain = [rng.uniform(0.3, 1.0) for _ in range(N)]
    raw_offset = [rng.uniform(-1, 1) for _ in range(N)]
    offset = [raw_offset[(s - 1) % N] * 0.6 + raw_offset[s] + raw_offset[(s + 1) % N] * 0.6 for s in range(N)]
    grain = [[rng.uniform(-1, 1) for _ in range(N)] for _ in range(N)]

    values = [[0.0] * N for _ in range(N)]
    for y in range(N):
        for x in range(N):
            s = (x + y) % N
            sheen = sum(a * math.cos(2 * math.pi * k * s / N + sheen_phase[k]) for k, a in sheen_terms)
            streak = stroke_gain[s] * strokes[s][x] + 0.5 * offset[s]
            values[y][x] = 0.65 * sheen + 0.8 * streak + 0.04 * grain[y][x]
    peak = max(abs(v) for row in values for v in row)
    return [[v / peak for v in row] for row in values]


FIELD = _field_values()

# Five field tones inside ~47 levels of luminance: enough to read as brushed at arm's length, too little to read as
# stripes from across a room. The reference spans seven tones and ~70 levels, which is where its strike comes from.
FIELD_TONES = [4, 5, 6, 7, 8]
FIELD_CUTS = [-0.5, -0.1, 0.3, 0.65]


def field_tone(x: int, y: int) -> int:
    v = FIELD[y % N][x % N]
    return FIELD_TONES[sum(1 for cut in FIELD_CUTS if v >= cut)]


# ---------------------------------------------------------------------------------------------------------------
# The frame.
# ---------------------------------------------------------------------------------------------------------------

def _band(inside, px: int, py: int) -> tuple[int, tuple[float, float]] | None:
    """Depth into the frame band and the band's outward normal, or None for field.

    ``inside(x, y)`` says whether a pixel belongs to the region. Depth is the Chebyshev distance from this pixel's
    centre to the nearest outside pixel *square*, minus a half, so the outermost ring is depth 0.

    The normal comes from which axis that nearest square lies along. A square straight above gives (0, -1); one
    straight to the right gives (1, 0). When the nearest squares include both an x-axis and a y-axis one — an
    outside corner — the normal is their sum, the diagonal of the corner. When the only nearest square is
    diagonal — the notch of an inside corner — the normal is that diagonal. The second rule is the one that makes
    inside corners mitre instead of rounding: see the module docstring.
    """
    best = None
    axis_normals: set[tuple[int, int]] = set()
    diagonal_normals: set[tuple[int, int]] = set()
    for dy in range(-BAND, BAND + 1):
        for dx in range(-BAND, BAND + 1):
            if inside(px + dx, py + dy):
                continue
            gx = max(0.0, abs(dx) - 0.5)
            gy = max(0.0, abs(dy) - 0.5)
            dist = max(gx, gy)
            if best is None or dist < best - 1e-9:
                best = dist
                axis_normals.clear()
                diagonal_normals.clear()
            if abs(dist - best) > 1e-9:
                continue
            sx = (dx > 0) - (dx < 0)
            sy = (dy > 0) - (dy < 0)
            if gx > gy:
                axis_normals.add((sx, 0))
            elif gy > gx:
                axis_normals.add((0, sy))
            else:
                diagonal_normals.add((sx, sy))
    if best is None:
        return None
    depth = int(round(best - 0.5))
    if depth >= BAND:
        return None
    normals = axis_normals or diagonal_normals
    nx = sum(n[0] for n in normals)
    ny = sum(n[1] for n in normals)
    length = math.hypot(nx, ny) or 1.0
    return depth, (nx / length, ny / length)


def _frame_tone(depth: int, normal: tuple[float, float], x: int, y: int) -> int:
    facing = normal[0] * LIGHT[0] + normal[1] * LIGHT[1]  # +1 faces the light square-on, -1 faces away
    if depth < LIP:
        # The lip is raised, so its outward face catches the light on the top and left edges. The outer row is a
        # step further from the middle tone than the inner one, so the lip reads rounded rather than as a flat
        # stripe — and so the seam between two unjoined blocks is always a light row against a dark one.
        outer = depth == 0
        if facing > 0.9:
            return 11 if outer else 10
        if facing > 0.3:
            return 10 if outer else 9
        if facing > -0.3:
            # A mitre: the pixel where a lit edge turns into a shaded one. The field's middle tone, so the turn
            # reads as a crease in one piece of metal and not as a joint between two.
            return 7 if outer else 8
        if facing > -0.9:
            return 2 if outer else 3
        return 1 if outer else 2
    # The groove faces inward, so it is lit where the lip is shaded and shaded where the lip is lit.
    if facing > 0.9:
        return 0
    if facing > 0.3:
        return 1
    if facing > -0.3:
        return 5
    return 9


def render_region(blocks: set[tuple[int, int]], crop: tuple[int, int]) -> Sprite:
    """Render one 16x16 block of a region of blocks, framed as a whole."""
    def inside(px: int, py: int) -> bool:
        return (px // N, py // N) in blocks

    bx, by = crop
    sprite = Sprite()
    for y in range(N):
        for x in range(N):
            gx, gy = bx * N + x, by * N + y
            band = _band(inside, gx, gy)
            if band is None:
                tone = field_tone(x, y)
            else:
                depth, normal = band
                tone = _frame_tone(depth, normal, x, y)
            sprite.px(x, y, BASE[tone])
    return sprite


# The arrangement each tile is cut from, as (blocks, which block to crop). The crop is always the block at (1, 1)
# except the lone block; its neighbours are what make the frame open or close on each side.
_LAYOUTS = {
    "base": ({(0, 0)}, (0, 0)),
    "base/interior": ({(x, y) for x in range(3) for y in range(3)}, (1, 1)),
    "base/row": ({(0, 1), (1, 1), (2, 1)}, (1, 1)),
    "base/column": ({(1, 0), (1, 1), (1, 2)}, (1, 1)),
    # A plus: all four edges joined, no diagonal joined — every quadrant is an inside corner (BaseCoatTile index 3).
    "base/corner": ({(1, 0), (0, 1), (1, 1), (2, 1), (1, 2)}, (1, 1)),
}


def tiles() -> dict[str, Sprite]:
    return {name: render_region(blocks, crop) for name, (blocks, crop) in _LAYOUTS.items()}


def rack_frame() -> Sprite:
    """Thin spruce lip over vanilla oak planks, leaving every interior wood pixel untouched."""
    s = Sprite()
    s.frame(0, 0, 15, 15, SPRUCE[1])
    s.frame(1, 1, 14, 14, SPRUCE[3])
    s.hline(1, 14, 1, OAK[4])
    s.vline(1, 1, 14, OAK[4])
    s.hline(1, 14, 14, SPRUCE[2])
    s.vline(14, 1, 14, SPRUCE[2])
    return s


# ---------------------------------------------------------------------------------------------------------------
# §4.16 — the two parts of a cable that are not the plain field.
#
# A cable's arms and core faces are the borderless field (base/interior) with no UVs of their own, so every face
# samples the texture at its own position in the block. That is what makes a run seamless: an arm ending at x=16 and
# the next block's arm starting at x=0 meet at u=0 and u=16, which on a torus are the same column. The two sprites
# below are laid out for the same position-derived sampling, so they have no UVs in the templates either — which is
# also what lets the three automation cables take uvlock without any face coming out turned.
# ---------------------------------------------------------------------------------------------------------------

# A hole's own tones, below the ramp's darkest. The ramp stops at a groove in shadow, and a mouth drawn with it reads
# as a dent rather than as an opening; these stay near-grey with the ramp's warm cast, because the dye is a multiply
# over them like everything else (§8.5) and a mouth has to stay the darkest thing on the block whatever the dye.
MOUTH = [hexa("#2b2825"), hexa("#35322e"), hexa("#423e3a"), hexa("#514d48")]


def cable_port(interior: Sprite) -> Sprite:
    """The dark mouth on a cable's open end (§4.16, ``CableLook#ports``).

    A core face spans 5..11, so it samples texels 5..10: a one-pixel rim round a four-pixel mouth. The rim is the
    field, shaded like the base coat's own groove — dark on the top and left, lit on the bottom and right — so the
    mouth reads as a recess into the same material. Inside, the top and left walls are in shadow and the bottom and
    right ones catch the light, which is what a hole lit from the top-left shows. Everything outside 5..10 is the
    plain field, so the sprite is a sensible picture on its own (a resource pack editing it sees a whole face).
    """
    s = Sprite()
    for y in range(N):
        for x in range(N):
            s.px(x, y, interior.get(x, y))
    s.hline(5, 9, 5, BASE[3])
    s.vline(5, 5, 9, BASE[3])
    s.px(5, 5, BASE[2])
    s.hline(6, 10, 10, BASE[9])
    s.vline(10, 6, 10, BASE[9])
    s.px(10, 10, BASE[10])
    for y in range(6, 10):
        for x in range(6, 10):
            if x == 6 or y == 6:
                tone = 0
            elif x == 9 and y == 9:
                tone = 3
            elif x == 9 or y == 9:
                tone = 2
            else:
                tone = 1
            s.px(x, y, MOUTH[tone])
    return s


def cable_collar() -> Sprite:
    """The raised rim where a cable's arm meets a block that is not a cable (§4.16).

    The collar is the user's ``pipe_arm`` flange: 1.25 deep, 7 across. Its four sides sample the outermost 1.25
    texels of the sprite, with texel 0 (or 15) at the block boundary and a quarter of texel 1 (or 14) at the step down
    to the arm. So the outer ring is the base coat's lit lip and the next ring is its groove, which is exactly the
    profile the neighbouring block's border has at that spot — the collar reads as that border standing proud of
    the arm. The same colour on all four sides rather than the base coat's lit-top-left, dark-bottom-right: on a rim
    six pixels across, a light side and a dark side read as a rim that is crooked, and the game's own face shading
    already separates the sides. The middle (4.5..11.5) is the collar's back and front faces; the back only ever
    shows a half-pixel ring round the arm, and the front is pressed against the neighbour, so both are the lip.
    """
    s = Sprite(fill=BASE[10])
    s.frame(1, 1, 14, 14, BASE[2])
    return s


def copper_baked(tile: Sprite) -> Sprite:
    """Bake the undyed copper tint into a decorative tile without network state."""
    building = Sprite()
    for y in range(16):
        for x in range(16):
            red, green, blue, alpha = tile.get(x, y)
            building.px(x, y, (red, green * 154 // 255, blue * 114 // 255, alpha))
    return building


def main() -> None:
    base_tiles = tiles()
    for name, sprite in base_tiles.items():
        sprite.save(f"block/{name}.png")
    # Full blocks show the familiar base-coat border. Slab and stair surfaces share its seamless center field.
    copper_baked(base_tiles["base/interior"]).save("block/base_building.png")
    copper_baked(base_tiles["base"]).save("block/base_building_framed.png")
    for name in ("interior", "column", "row", "corner"):
        copper_baked(base_tiles[f"base/{name}"]).save(f"block/base_building/{name}.png")
    rack_frame().save("block/rack_frame.png")
    cable_port(base_tiles["base/interior"]).save("block/cable/port.png")
    cable_collar().save("block/cable/collar.png")
    print("wrote 5 base-coat tiles, 6 building materials, rack frame and 2 cable parts")


if __name__ == "__main__":
    main()
