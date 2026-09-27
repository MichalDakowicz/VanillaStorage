"""Shared palette and pixel helpers for the Vanilla Storage texture generators.

Every texture the mod ships is drawn by a script in this folder rather than by hand or by an image model, so a
change of palette or of frame profile is one edit and a re-run instead of thirty-four files touched in an editor.
The generators are deliberately explicit — a sprite is a list of rectangles and pixels at named coordinates —
because pixel art at 16x16 is decided pixel by pixel, and a procedural shape that "roughly" lands is exactly the
blur that makes generated art look generated. Procedure is used only where it earns its place: the base coat's
brushed field and bevel, which have to be seamless on a torus and identical across five tiles (docs/TEXTURES.md
section 5), and would be impossible to keep consistent by hand.

The palettes are vanilla's material registers — iron, copper, gold, amethyst, oak, deepslate, sculk — rather than
invented colours, because OVERVIEW section 8.5 asks for a vanilla palette and a player reads "this is copper" long
before they read a shape.
"""

from __future__ import annotations

import math
from pathlib import Path
from typing import Iterable, Sequence

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
TEXTURES = ROOT / "src/main/resources/assets/vstorage/textures"

Colour = tuple[int, int, int, int]
Ramp = Sequence[Colour]


def hexa(value: str, alpha: int = 255) -> Colour:
    value = value.lstrip("#")
    return int(value[0:2], 16), int(value[2:4], 16), int(value[4:6], 16), alpha


def ramp(*values: str) -> list[Colour]:
    """A material as dark-to-light steps. Index 0 is the outline shade, the last index the glint."""
    return [hexa(v) for v in values]


CLEAR: Colour = (0, 0, 0, 0)

# Vanilla materials, dark to light. Each was sampled from or pitched against the vanilla texture of the same name
# (iron_block, copper_ingot, gold_ingot, amethyst_shard, oak_planks, ...) so an overlay sits next to a vanilla block
# without looking like it came from a different game.
IRON = ramp("#232429", "#3b3d45", "#5a5d67", "#80838d", "#a9acb5", "#d0d2d8", "#f2f3f5")
COPPER = ramp("#3d1d14", "#6b3322", "#97492f", "#bf6340", "#de835c", "#f2a585", "#ffd2bd")
GOLD = ramp("#4a2e08", "#7d5510", "#b38119", "#dcaa2a", "#f5d04c", "#fff09a")
AMETHYST = ramp("#241640", "#3f2769", "#5e3d96", "#8260c2", "#a886e6", "#cfb3fb", "#f3e9ff")
OAK = ramp("#3a2a16", "#574123", "#745a31", "#957646", "#b4935c", "#cfae74")
SPRUCE = ramp("#2a1c0e", "#3f2b17", "#5a4024", "#735533", "#8c6a43")
LEATHER = ramp("#2e170c", "#4d2a17", "#6e3f22", "#91572f", "#b1733f", "#cf9458")
STONE = ramp("#262628", "#3c3c3f", "#57575b", "#727277", "#8f8f94", "#adadb2", "#cacace")
DEEPSLATE = ramp("#111114", "#1c1c21", "#29292f", "#37373e", "#47474f", "#5a5a63")
SCULK = ramp("#03090c", "#06151a", "#0a2530", "#0d3a47", "#11606b", "#1ea3aa", "#56e3df", "#c4fff6")
SCREEN = ramp("#0a1114", "#101c20", "#17292e", "#1f3a40", "#2e5a61", "#4f8f93", "#8cd3cc", "#d4fff6")
AMBER = ramp("#3a1f06", "#6e3d0c", "#a8621a", "#d88a2b", "#f5b547", "#ffe08a")
REDSTONE = ramp("#2e0402", "#5c0c07", "#8f170e", "#c4271a", "#ec4a32", "#ff8a6e")
LAPIS = ramp("#0b1238", "#15236a", "#22389b", "#3656c6", "#5b7fe6", "#9bb6ff")
EMERALD = ramp("#062612", "#0e4a22", "#177433", "#23a148", "#47cf6b", "#9df5ac")
PAPER = ramp("#5e4d33", "#8a7654", "#b4a07a", "#d4c39c", "#ebe0c0", "#faf4e2")
OBSIDIAN = ramp("#07040c", "#110a1a", "#1d1329", "#2c1f3d", "#402f58", "#5d4880")
BEACON = ramp("#123c40", "#1f6b6e", "#35a3a0", "#6fd6cc", "#b4f5ec", "#effffc")
WOOL_WHITE = ramp("#8f9396", "#b3b7b9", "#d2d5d6", "#e9ebeb", "#fbfcfc")


class Sprite:
    """A 16x16 (or larger) RGBA canvas with the handful of primitives pixel art actually uses.

    Coordinates are inclusive at both ends, like PIL's rectangle, because that is how a pixel artist counts:
    "columns 3 to 12" is ten columns and is written (3, 12).
    """

    def __init__(self, width: int = 16, height: int = 16, fill: Colour = CLEAR):
        self.width = width
        self.height = height
        self.image = Image.new("RGBA", (width, height), fill)
        self._px = self.image.load()

    # -- single pixels ------------------------------------------------------------------------------------------

    def inside(self, x: int, y: int) -> bool:
        return 0 <= x < self.width and 0 <= y < self.height

    def px(self, x: int, y: int, colour: Colour) -> None:
        if self.inside(x, y):
            self._px[x, y] = colour

    def get(self, x: int, y: int) -> Colour:
        return self._px[x, y] if self.inside(x, y) else CLEAR

    def opaque(self, x: int, y: int) -> bool:
        return self.get(x, y)[3] > 0

    def pixels(self, coords: Iterable[tuple[int, int]], colour: Colour) -> None:
        for x, y in coords:
            self.px(x, y, colour)

    # -- shapes -------------------------------------------------------------------------------------------------

    def rect(self, x0: int, y0: int, x1: int, y1: int, colour: Colour) -> None:
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.px(x, y, colour)

    def hline(self, x0: int, x1: int, y: int, colour: Colour) -> None:
        self.rect(x0, y, x1, y, colour)

    def vline(self, x: int, y0: int, y1: int, colour: Colour) -> None:
        self.rect(x, y0, x, y1, colour)

    def frame(self, x0: int, y0: int, x1: int, y1: int, colour: Colour) -> None:
        self.hline(x0, x1, y0, colour)
        self.hline(x0, x1, y1, colour)
        self.vline(x0, y0, y1, colour)
        self.vline(x1, y0, y1, colour)

    def line(self, x0: int, y0: int, x1: int, y1: int, colour: Colour) -> None:
        """Bresenham, so a 45-degree line is one clean pixel stair rather than an anti-aliased smear."""
        dx, dy = abs(x1 - x0), -abs(y1 - y0)
        sx, sy = (1 if x0 < x1 else -1), (1 if y0 < y1 else -1)
        err = dx + dy
        while True:
            self.px(x0, y0, colour)
            if x0 == x1 and y0 == y1:
                return
            e2 = 2 * err
            if e2 >= dy:
                err += dy
                x0 += sx
            if e2 <= dx:
                err += dx
                y0 += sy

    def bevel(self, x0: int, y0: int, x1: int, y1: int, material: Ramp, fill: int = 3,
              outline: int | None = 0, raised: bool = True) -> None:
        """A plate lit from the top-left: the one light direction every texture in the mod agrees on (§8.5).

        ``raised`` puts the highlight on the top/left inner edge; a sunken plate (a socket, a screen well) swaps
        them, which is the whole of the difference between a boss and a hole at this size.
        """
        hi, lo = (fill + 1, fill - 1) if raised else (fill - 1, fill + 1)
        hi = max(0, min(len(material) - 1, hi))
        lo = max(0, min(len(material) - 1, lo))
        self.rect(x0, y0, x1, y1, material[fill])
        inset = 0
        if outline is not None:
            self.frame(x0, y0, x1, y1, material[outline])
            inset = 1
        a0, b0, a1, b1 = x0 + inset, y0 + inset, x1 - inset, y1 - inset
        if a1 > a0 and b1 > b0:
            self.hline(a0, a1, b0, material[hi])
            self.vline(a0, b0, b1, material[hi])
            self.hline(a0, a1, b1, material[lo])
            self.vline(a1, b0, b1, material[lo])
            # The two off-axis corners of a bevel are where the lit edge meets the shaded one. Drawing them in
            # the fill tone is what stops the plate reading as two L-shaped strips glued together.
            self.px(a1, b0, material[fill])
            self.px(a0, b1, material[fill])

    def disc(self, cx: float, cy: float, radius: float, colour: Colour) -> None:
        for y in range(self.height):
            for x in range(self.width):
                if (x + 0.5 - cx) ** 2 + (y + 0.5 - cy) ** 2 <= radius * radius:
                    self.px(x, y, colour)

    def ring(self, cx: float, cy: float, outer: float, inner: float, colour: Colour) -> None:
        for y in range(self.height):
            for x in range(self.width):
                d = math.hypot(x + 0.5 - cx, y + 0.5 - cy)
                if inner < d <= outer:
                    self.px(x, y, colour)

    def diamond(self, cx: int, cy: int, radius: int, colour: Colour) -> None:
        for y in range(cy - radius, cy + radius + 1):
            span = radius - abs(y - cy)
            self.hline(cx - span, cx + span, y, colour)

    def stamp(self, rows: Sequence[str], x0: int, y0: int, key: dict[str, Colour]) -> None:
        """Draw a small hand-authored glyph. ``.`` and space are transparent; every other char is looked up."""
        for dy, row in enumerate(rows):
            for dx, ch in enumerate(row):
                if ch in ". ":
                    continue
                self.px(x0 + dx, y0 + dy, key[ch])

    # -- whole-sprite passes ------------------------------------------------------------------------------------

    def outline(self, colour: Colour | None = None, darken: float = 0.45, diagonal: bool = False) -> None:
        """Give every opaque shape a 1px outline, vanilla-item style.

        With no ``colour`` the outline is the neighbouring pixel darkened ("selective outlining"), which is what
        vanilla does on most items: an iron ingot's outline is dark grey and a gold one's is dark brown, not both
        black. Pure black outlines are what make a sprite look pasted on.
        """
        source = self.image.copy()
        read = source.load()
        for y in range(self.height):
            for x in range(self.width):
                if read[x, y][3]:
                    continue
                neighbours = [(1, 0), (-1, 0), (0, 1), (0, -1)]
                if diagonal:
                    neighbours += [(1, 1), (-1, 1), (1, -1), (-1, -1)]
                for dx, dy in neighbours:
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < self.width and 0 <= ny < self.height and read[nx, ny][3]:
                        if colour is not None:
                            self._px[x, y] = colour
                        else:
                            r, g, b, _ = read[nx, ny]
                            self._px[x, y] = (int(r * darken), int(g * darken), int(b * darken), 255)
                        break

    def save(self, relative: str) -> Path:
        target = TEXTURES / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        self.image.save(target)
        return target


def mix(a: Colour, b: Colour, t: float) -> Colour:
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3)) + (255,)  # type: ignore[return-value]


def opacity(image: Image.Image) -> float:
    """Fraction of pixels that are not fully transparent — TEXTURES.md's check that an overlay leaves frame showing."""
    alpha = image.getchannel("A")
    return sum(1 for a in alpha.getdata() if a > 0) / (image.width * image.height)


# -- masks: shapes as pixel sets, shaded in one pass ---------------------------------------------------------------

Mask = set[tuple[int, int]]


def rect_mask(x0: int, y0: int, x1: int, y1: int, chamfer: int = 0) -> Mask:
    """A rectangle, optionally with its corners cut by ``chamfer`` pixels — a plate that reads as machined."""
    mask = set()
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            dx = min(x - x0, x1 - x)
            dy = min(y - y0, y1 - y)
            if dx + dy >= chamfer:
                mask.add((x, y))
    return mask


def disc_mask(cx: float, cy: float, radius: float) -> Mask:
    return {(x, y) for y in range(16) for x in range(16)
            if (x + 0.5 - cx) ** 2 + (y + 0.5 - cy) ** 2 <= radius * radius}


def shade(sprite: Sprite, mask: Mask, material: Ramp, fill: int, outline: int | None = 0,
          raised: bool = True, rim: int = 1) -> None:
    """Fill a shape and light it from the top-left, whatever its outline — rectangle, disc or gear alike.

    The outer ring (any pixel with a 4-neighbour outside the shape) takes the outline shade. The ring inside it is
    split by which side the outside lies on: a pixel whose outside is up or left faces the light and takes the fill
    one step up; down or right takes it one step down; a pixel with outside on both a lit and a shaded side is a
    turn and keeps the fill. ``raised=False`` swaps the two, which is the difference between a boss and a socket.

    Doing this from the mask rather than from rectangle arithmetic is what lets a gear's teeth and a disc's edge
    get the same lighting as a plate without a per-shape rule.
    """
    top = len(material) - 1

    def at(index: int) -> Colour:
        return material[max(0, min(top, index))]

    def edge(inner: Mask, x: int, y: int) -> tuple[bool, bool]:
        lit = (x - 1, y) not in inner or (x, y - 1) not in inner
        dark = (x + 1, y) not in inner or (x, y + 1) not in inner
        return lit, dark

    body = set(mask)
    if outline is not None:
        ring = {p for p in body if any((p[0] + dx, p[1] + dy) not in body
                                       for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))}
        for p in ring:
            sprite.px(*p, material[outline])
        body -= ring
    for _ in range(rim):
        ring = {p for p in body if any((p[0] + dx, p[1] + dy) not in body
                                       for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))}
        for x, y in ring:
            lit, dark = edge(body, x, y)
            if lit and not dark:
                sprite.px(x, y, at(fill + 1 if raised else fill - 1))
            elif dark and not lit:
                sprite.px(x, y, at(fill - 1 if raised else fill + 1))
            else:
                sprite.px(x, y, at(fill))
        body -= ring
    for p in body:
        sprite.px(*p, at(fill))
