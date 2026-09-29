"""Write the Backpack Dock's model and two of its sprites from the user's Blockbench file (OVERVIEW §4.9).

    python tools/generate_dock.py

Reads ``models/tinted_backpack_dock.bbmodel``, writes ``models/block/vs_dock.json`` and ``block/dock/{rim,
connector}.png``, then prints the collision boxes ``DockGeometry`` holds. **``block/dock/leather.png`` is hand-drawn**
and this script never writes it: the user draws the lining themselves, and a generator that overwrote it on every run
would throw their work away. What it writes instead is ``docs/dock-leather-map.png``, the leather sprite with every
face that samples it outlined, read off the model it has just written so it cannot drift from it. ``DockGeometryTest`` reads the written model back and fails the build if
the two ever disagree, which is the exact bug this script was written to end: the block's shape was left over from the
old bracket — a full sixteen-pixel plate on the side the new model is open — so the outline stood a block's depth off
the model, the wrong size, and the model's real back wall could be walked through.

**Turned half a turn.** The Blockbench model has its back wall at the model's north (``z = 0.5..2.5``) and its low
front ledge at the south. Every oriented block in the mod has its front on the model's north, because that is the
face the blockstate's rotation aims at the player who placed it and the face the inventory icon shows (VSModels): as
drawn, a placed dock turned its back wall to the player and hid the pack behind it, and its icon was the back of a
wall. Rotating the geometry here, rather than dispatching the blockstate differently, keeps the dock on the same
convention as everything else and keeps the Blockbench file as the user drew it.

**The materials are the recipe's** (docs/BALANCE-SHEET.md, "Backpack Dock"): copper for the frame, leather for the
lining, iron for the centre. Every face samples its texture at its own position, as the cables do, so the sprites
are laid out for position rather than carrying UVs:

* **copper** — the walls' outer faces and the floor plate's edges: the borderless base-coat field, tinted, so it is
  the same copper as every other block (the dock takes the undyed tint and no dye, VSColors);
* **the rim** — the top of every wall: the base coat's lit lip, both pixels of it, so the whole rim reads as one
  light edge that turns down into the lining's border;
* **leather** — the whole inside of the tray: the floor and the inner face of every wall;
* **the lining's border** — a two-pixel copper frame on each wall's inner face, along every edge of it that meets
  air: the top, the step in the side walls, and the side walls' front edge. So the leather reads as a lining set
  into the walls rather than as the walls themselves, and each wall top's border turns the corner and carries on
  down the inside. Drawn on a see-through skin just proud of the leather (``lining_*.png``), so the leather stays
  one hand-drawn sprite with nothing painted over it;
* **iron** — ``HOPPING_PART``, the raised square in the middle of the floor, drawn as a hopper's head: the connector
  the pack sits on, untinted, in vanilla's own hopper palette.

Faces that can never be seen — a wall piece's underside sitting on the floor — are left out.
"""

from __future__ import annotations

import json
from pathlib import Path

from generate_base_coat import BASE
from generate_cable_models import render
from vs_art import Sprite, hexa

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "models/tinted_backpack_dock.bbmodel"
OUTPUT = ROOT / "src/main/resources/assets/vstorage/models/block/vs_dock.json"

CONNECTOR = "HOPPING_PART"

TEXTURES = {
    "lining_back": "vstorage:block/dock/lining_back",
    "rim_ledge": "vstorage:block/dock/rim_ledge",
    "lining_side": "vstorage:block/dock/lining_side",
    "particle": "#base",
    "copper": "vstorage:block/base/interior",
    "rim": "vstorage:block/dock/rim",
    "leather": "vstorage:block/dock/leather",
    "iron": "vstorage:block/dock/connector",
}

# Half a turn about the vertical axis: every face swaps with its opposite, except up and down.
TURNED = {"north": "south", "south": "north", "east": "west", "west": "east", "up": "up", "down": "down"}

# The dock is built on half pixels — every wall is inset 0.5 from the block edge — so a face sampled at its own
# position straddles two texels at each of its pixel boundaries. For the copper field that is invisible, but a
# hand-drawn leather pixel, or a one-pixel line of the lining's border, would come out as two half-pixel smears, so
# every top face, every leather face and every lining skin is sampled half a texel over along its horizontal axis:
# the west wall's top at 0.5..2.5 reads texels 0 and 1 exactly. Heights are whole pixels already.
TOP_SHIFT = 0.5

# Which way each inner face of the tray points, after the turn: the walls are the outermost 2.5 pixels, so a wall's
# inner face is the one facing the middle of the block.
INWARD = {"north": lambda lo, hi: lo[2] >= 13.5, "south": lambda lo, hi: hi[2] <= 2.5,
          "east": lambda lo, hi: hi[0] <= 2.5, "west": lambda lo, hi: lo[0] >= 13.5}


def side_uv(side: str, lo: list[float], hi: list[float]) -> list[float]:
    """Vanilla's own UV for a side face (what a face with no ``uv`` gets), shifted half a texel along u."""
    x0, y0, z0 = lo
    x1, y1, z1 = hi
    u0, u1 = {"north": (16 - x1, 16 - x0), "south": (x0, x1), "west": (z0, z1), "east": (16 - z1, 16 - z0)}[side]
    return [u0 - TOP_SHIFT, 16 - y1, u1 - TOP_SHIFT, 16 - y0]


def face(texture: str, tint: bool, cullface: str | None = None, uv: list[float] | None = None) -> dict:
    out: dict = {}
    if uv is not None:
        out["uv"] = uv
    out["texture"] = texture
    if cullface:
        out["cullface"] = cullface
    if tint:
        out["tintindex"] = 0
    return out


def turned_box(element: dict) -> tuple[list[float], list[float]]:
    (x0, y0, z0), (x1, y1, z1) = element["from"], element["to"]
    return [16 - x1, y0, 16 - z1], [16 - x0, y1, 16 - z0]


def element_faces(name: str, lo: list[float], hi: list[float], source_faces: dict) -> dict:
    faces = {}
    on_floor = lo[1] == 0
    for source_name in source_faces:
        side = TURNED[source_name]
        if name == CONNECTOR:
            faces[side] = face("#iron", tint=False, cullface="down" if side == "down" else None)
        elif side == "down":
            if on_floor:
                faces[side] = face("#copper", tint=True, cullface="down")
            # A wall piece's underside sits on the floor plate and is never seen.
        elif side == "up":
            shifted = [lo[0] - TOP_SHIFT, lo[2] - TOP_SHIFT, hi[0] - TOP_SHIFT, hi[2] - TOP_SHIFT]
            if on_floor:
                faces[side] = face("#leather", tint=False, uv=shifted)
            elif hi[1] - lo[1] <= 1:
                # The front ledge: the one wall with no lining border under its inner edge, because it is one pixel
                # tall. So its top carries the groove itself — lip on the outer pixel, groove on the inner — as every
                # top did before the lining had a border of its own.
                faces[side] = face("#rim_ledge", tint=True, uv=shifted)
            else:
                faces[side] = face("#rim", tint=True, uv=shifted)
        elif side == "south" and not on_floor and INWARD[side](lo, hi):
            # The front ledge is one pixel tall, so the whole of its inner face is the top edge of its lining: the
            # lip, taken from the rim's outer row. A skin would have to share the back wall's sprite — both are
            # sampled by x, and the ledge's one row is the back wall's bottom row — and put a lip along the foot of
            # the back wall too.
            faces[side] = face("#rim", tint=True, uv=[lo[0] - TOP_SHIFT, 0, hi[0] - TOP_SHIFT, 1])
        elif not on_floor and INWARD[side](lo, hi):
            # The inside of the tray is leather, walls and all. They were copper for one round, from a misreading of
            # a request about the wall tops; the user wanted the lining on the walls.
            faces[side] = face("#leather", tint=False, uv=side_uv(side, lo, hi))
        else:
            faces[side] = face("#copper", tint=True)
    return faces


# How far the lining's border skin stands off the leather: the role overlays' inflation (VSModels), which is what
# keeps a cutout quad from z-fighting the solid face under it.
SKIN = 0.03


def lining_skin(lo: list[float], hi: list[float], side: str) -> dict:
    """A see-through plane just in front of one wall's leather face, carrying that wall's border (§4.9).

    A plane rather than a box, because it only has to hold one face; zero-thickness elements are what vanilla's own
    cross models are made of. The back wall has a sprite of its own, sampled like the leather; the two side walls
    share the side sprite, sampled by z from the front whichever side they are on, which is why the east face's UV
    runs backwards. The front ledge has no skin — see ``element_faces``.
    """
    lo, hi = list(lo), list(hi)
    if side == "north":
        lo[2] = hi[2] = lo[2] - SKIN
        texture, uv = "#lining_back", side_uv(side, lo, hi)
    elif side == "west":
        lo[0] = hi[0] = lo[0] - SKIN
        texture, uv = "#lining_side", side_uv(side, lo, hi)
    else:
        lo[0] = hi[0] = hi[0] + SKIN
        texture = "#lining_side"
        uv = [hi[2] - TOP_SHIFT, 16 - hi[1], lo[2] - TOP_SHIFT, 16 - lo[1]]
    return {"from": lo, "to": hi, "faces": {side: face(texture, tint=True, uv=uv)}}


def build() -> tuple[dict, list[tuple[list[float], list[float]]]]:
    source = json.loads(SOURCE.read_text(encoding="utf-8"))
    elements = []
    skins = []
    boxes = []
    for element in source["elements"]:
        lo, hi = turned_box(element)
        faces = element_faces(element.get("name", ""), lo, hi, element["faces"])
        # Keep the house order: down, up, north, south, west, east.
        ordered = {side: faces[side] for side in ("down", "up", "north", "south", "west", "east") if side in faces}
        elements.append({"from": lo, "to": hi, "faces": ordered})
        boxes.append((lo, hi))
        for side, spec in ordered.items():
            if spec["texture"] == "#leather" and side != "up":
                skins.append(lining_skin(lo, hi, side))
    # The skins go last and carry no volume, so DockGeometryTest can tell them from the boxes the shape is made of.
    return {"parent": "block/block", "textures": TEXTURES, "elements": elements + skins}, boxes


def java_boxes(boxes: list[tuple[list[float], list[float]]]) -> str:
    def number(value: float) -> str:
        return str(int(value)) if float(value).is_integer() else repr(float(value))
    return "\n".join(
        "            {" + ", ".join(number(v) for v in lo + hi) + "}," for lo, hi in boxes)


# ---------------------------------------------------------------------------------------------------------------
# The sprites.
# ---------------------------------------------------------------------------------------------------------------

# Vanilla's hopper, read off hopper_top/outside/inside.png: the iron the user asked the connector to look like. Taken
# as colours rather than as the textures themselves, because the connector's top is four pixels square and a hopper's
# own sprite only makes sense at sixteen.
HOPPER = [hexa("#27272b"), hexa("#2d2d32"), hexa("#343438"), hexa("#3f3e42"), hexa("#494848"), hexa("#4f4f4f"),
          hexa("#595858"), hexa("#676161")]


def rim() -> Sprite:
    """The top of every wall piece: the base coat's lit lip, all of it, tinted to copper like the rest of the frame.

    Every wall is two pixels thick with an edge on both sides of its top, and by the base coat's own rule (a pixel's
    depth is its distance to the nearest edge) both pixels are the lip. The groove is one pixel *below* the inner edge,
    on the lining's border (``lining_*``), so the lit edge runs round the rim and turns down into the lining, and the
    groove sits under it — the way a base-coat block's frame turns a corner.

    *Twice changed.* The groove was first on the floor beside each wall, then on the inner pixel of the top; once the
    lining got a border of its own, the second put two dark rows either side of the inner edge — the top's groove and
    the lining's — and each wall read as one thick dark band, with a lone dark pixel notched into every front post's
    top. The user's verdict was to fix the tops, and a top that is all lip is what fixes both.
    """
    return Sprite(fill=BASE[10])


# ---------------------------------------------------------------------------------------------------------------
# The lining's border: the same rule as the base coat's frame (generate_base_coat.py) — a pixel's depth into the band
# is its Chebyshev distance to the nearest outside pixel, so straight edges get an even band and inside corners mitre
# — applied to the silhouette of each wall's inner face, in the sprite's own texel coordinates.
#
# Both silhouettes are in the coordinates the faces sample at: u along the wall from the dock's open front (side
# walls) or from the left as you look in (back wall), after the half-texel shift; v down from the top of the block.
# ---------------------------------------------------------------------------------------------------------------

def _lining(inside, outside) -> Sprite:
    """Lip on the outermost pixel of the band, groove on the next, clear everywhere else."""
    s = Sprite()
    for v in range(16):
        for u in range(16):
            if not inside(u, v):
                continue
            depth = min(
                (max(abs(du), abs(dv)) for du in range(-2, 3) for dv in range(-2, 3) if outside(u + du, v + dv)),
                default=None)
            if depth == 1:
                s.px(u, v, BASE[10])
            elif depth == 2:
                s.px(u, v, BASE[1])
    return s


def rim_ledge() -> Sprite:
    """The front ledge's top: the lip, and the groove on its inner pixel.

    The ledge's top is sampled half a texel over like every top, so its two pixels are rows 0 (the outer, towards the
    player) and 1 (the inner, towards the tray).
    """
    s = Sprite(fill=BASE[10])
    s.hline(0, 15, 1, BASE[1])
    return s


def lining_side() -> Sprite:
    """The side walls' inner faces: a front post, the wall, and the raised back part.

    The post is u 0..2 up to v 9 (y 7), the wall u 2..13 up to v 7 (y 9), the raised part from u 9.5 up to v 5
    (y 11). The raised part starts half a pixel off the grid — the model's one whole-pixel edge among half-pixel
    ones — so its first texel is only half seen. Below v 15 is the floor and past u 13 the back wall, and neither is
    an edge: the band runs along the top, round the step and down the front, where the wall meets air.
    """
    def inside(u, v):
        if not (0 <= u < 13 and v < 15):
            return False
        return (u < 2 and v >= 9) or (2 <= u < 9 and v >= 7) or (u >= 9 and v >= 5)

    def outside(u, v):
        return u < 13 and v < 15 and not inside(u, v)

    return _lining(inside, outside)


def lining_back() -> Sprite:
    """The back wall's inner face.

    The back wall is u 2..13 from v 3 (y 13) down. Its top is an edge, and so are its two sides above v 5 (y 11),
    where it stands clear of the side walls, so the band turns down them for two pixels at each corner.
    """
    def inside(u, v):
        return 2 <= u < 13 and 3 <= v < 15

    def outside(u, v):
        return v < 3 or ((u < 2 or u >= 13) and v < 5)

    return _lining(inside, outside)


def connector() -> Sprite:
    """The hopper head in the middle of the floor: the iron the pack sits on and the network reaches through.

    Its top is four pixels square at 6..10 and sees texels 6..9: a one-pixel rim, lit on the top and left and in
    shadow on the bottom and right, round a two-pixel mouth that is darkest where the rim shades it — a hopper's top
    seen from far enough away that the funnel is one pixel deep. Its sides are 0.15 of a pixel above the leather and
    see the bottom rows, which are the hopper's dark lower band.
    """
    s = Sprite(fill=HOPPER[4])
    for y in (14, 15):
        s.hline(0, 15, y, HOPPER[2] if y == 15 else HOPPER[3])
    s.hline(6, 9, 6, HOPPER[6])
    s.vline(6, 6, 9, HOPPER[6])
    s.px(6, 6, HOPPER[7])
    s.hline(7, 9, 9, HOPPER[3])
    s.vline(9, 7, 9, HOPPER[3])
    s.px(7, 7, HOPPER[0])
    s.px(8, 7, HOPPER[0])
    s.px(7, 8, HOPPER[0])
    s.px(8, 8, HOPPER[1])
    return s


# The inside of the tray, where a leather face is seen: between the side walls along x, and from the open front to the
# back wall along z — except the floor, whose front strip is under the ledge.
INSIDE_X = (2.5, 13.5)
INSIDE_Z = (0.5, 13.5)
FLOOR_Z = (2.5, 13.5)

# One panel per part of the tray, named as a player sees the dock: standing at its open side, looking in. In model
# space that player is at -Z looking towards +Z, so the wall at +X is on their left.
# Each panel: its title, the face direction whose leather it shows, the outline colour, and the border that covers
# part of it (None, or a lining sprite and whether it lands mirrored on the leather). The right wall samples the
# leather from the back (u = 15.5 - z) but its border from the front (u = z - 0.5), so on the leather sprite its
# border is the side sprite mirrored.
MAP_PANELS = [
    ("Floor - from above, open side at the top", "up", (214, 178, 64), None),
    ("Back wall - inside", "north", (70, 150, 220), ("lining_back", False)),
    ("Left wall - inside (open side at the left)", "west", (90, 200, 120), ("lining_side", False)),
    ("Right wall - inside (open side at the right)", "east", (220, 90, 90), ("lining_side", True)),
]


def _seen(lo: list[float], hi: list[float], floor: bool) -> tuple[list[float], list[float]] | None:
    """The part of a box that is inside the tray along x and z, or None if it is buried in a wall."""
    za, zb = FLOOR_Z if floor else INSIDE_Z
    x0, x1 = max(lo[0], INSIDE_X[0]), min(hi[0], INSIDE_X[1])
    z0, z1 = max(lo[2], za), min(hi[2], zb)
    if x0 > x1 or z0 > z1:
        return None
    return [x0, lo[1], z0], [x1, hi[1], z1]


def leather_map(model: dict) -> None:
    """Draw where every leather face samples the sprite, one panel per part (``docs/dock-leather-map.png``).

    Read off the model just written, so it cannot drift from it. Only the part of each face a player can see is
    outlined — a wall's inner face runs on under the next wall, and the floor plate runs under all of them.
    """
    from PIL import Image, ImageDraw

    scale = 16
    sprite = Image.open(ROOT / "src/main/resources/assets/vstorage/textures/block/dock/leather.png").convert("RGBA")
    panel_size = 16 * scale
    title_height = 18
    sheet = Image.new("RGBA", (len(MAP_PANELS) * (panel_size + 12) + 12, panel_size + title_height + 40),
                      (24, 24, 24, 255))
    draw = ImageDraw.Draw(sheet)
    for index, (title, side, colour, lining) in enumerate(MAP_PANELS):
        left = 12 + index * (panel_size + 12)
        top = title_height + 6
        image = sprite.resize((panel_size, panel_size), Image.Resampling.NEAREST)
        image.alpha_composite(Image.new("RGBA", image.size, (0, 0, 0, 110)))
        sheet.paste(image, (left, top))
        for i in range(17):
            draw.line((left + i * scale, top, left + i * scale, top + panel_size), fill=(0, 0, 0, 255))
            draw.line((left, top + i * scale, left + panel_size, top + i * scale), fill=(0, 0, 0, 255))
        draw.text((left, 4), title, fill="white")
        if lining is not None:
            name, mirrored = lining
            border = Image.open(ROOT / f"src/main/resources/assets/vstorage/textures/block/dock/{name}.png")
            border = border.convert("RGBA")
            if mirrored:
                # u = 15.5 - z on the leather against u = z - 0.5 on the border: texel i lands on texel 14 - i, a
                # flip about 7 rather than about 7.5.
                flipped = Image.new("RGBA", border.size)
                for y in range(16):
                    for x in range(15):
                        flipped.putpixel((14 - x, y), border.getpixel((x, y)))
                border = flipped
            # Copper, as it is drawn in game, and a little see-through so the leather under it still shows.
            tinted = Image.new("RGBA", border.size)
            for y in range(16):
                for x in range(16):
                    r, g, b, a = border.getpixel((x, y))
                    if a:
                        tinted.putpixel((x, y), (r, g * 0x9A // 255, b * 0x72 // 255, 200))
            sheet.alpha_composite(tinted.resize((panel_size, panel_size), Image.Resampling.NEAREST), (left, top))
        for element in model["elements"]:
            for face_side, spec in element["faces"].items():
                if spec["texture"] != "#leather" or face_side != side:
                    continue
                seen = _seen(element["from"], element["to"], side == "up")
                if seen is None:
                    continue
                lo, hi = seen
                if side == "up":
                    uv = [lo[0] - TOP_SHIFT, lo[2] - TOP_SHIFT, hi[0] - TOP_SHIFT, hi[2] - TOP_SHIFT]
                else:
                    uv = side_uv(side, lo, hi)
                u0, v0, u1, v1 = uv
                if u0 >= u1 or v0 >= v1:
                    continue
                draw.rectangle((left + u0 * scale, top + v0 * scale, left + u1 * scale - 1, top + v1 * scale - 1),
                               outline=colour + (255,), width=3)
    draw.text((12, top + panel_size + 8),
              "block/dock/leather.png, 16x16. Every face samples it the way a full block's face would: on the walls "
              "the top of the sprite is the top of the wall.", fill="white")
    draw.text((12, top + panel_size + 22),
              "Copper shows the lining's border drawn over the leather there. Parts overlap on the sprite, so one "
              "pixel can show on the floor and on a wall at once.", fill="white")
    sheet.save(ROOT / "docs/dock-leather-map.png")


def main() -> None:
    rim().save("block/dock/rim.png")
    rim_ledge().save("block/dock/rim_ledge.png")
    lining_side().save("block/dock/lining_side.png")
    lining_back().save("block/dock/lining_back.png")
    connector().save("block/dock/connector.png")
    model, boxes = build()
    OUTPUT.write_text(render(model), encoding="utf-8", newline="\n")
    leather_map(model)
    print(f"wrote {OUTPUT.relative_to(ROOT)} ({len(boxes)} elements); DockGeometry.BOXES:")
    print(java_boxes(boxes))


if __name__ == "__main__":
    main()
